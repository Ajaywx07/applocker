package com.example.core.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import com.example.R
import com.example.core.data.remote.FirestoreMasterVaultRepository
import com.example.core.data.remote.RelayCommandType
import com.example.core.data.remote.RelayMediaMetadata
import com.example.core.data.remote.VaultRelayClient
import com.example.core.security.BackupEntry
import com.example.core.security.CryptoVaultManager
import com.example.core.security.SecurityPreferences
import com.example.core.security.VaultMode
import com.example.core.sync.VaultSyncScheduler
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class StorageDiagnostics(
    val activeCount: Int,
    val photoCount: Int,
    val videoCount: Int,
    val documentCount: Int,
    val trashedCount: Int,
    val photoBytes: Long,
    val videoBytes: Long,
    val documentBytes: Long,
    val trashBytes: Long,
    val totalEncryptedBytes: Long,
    val orphanBlobCount: Int,
    val keyVersion: Int
)

class VaultRepository(
    private val context: Context,
    private val cryptoVaultManager: CryptoVaultManager,
    private val databaseSwitcher: VaultDatabaseSwitcher,
    private val securityPreferences: SecurityPreferences,
    private val vaultRelayClient: VaultRelayClient? = null
) {

    fun observeCalcHistory(): Flow<List<CalcHistoryEntity>> =
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().observeHistory()

    suspend fun recordCalculation(expression: String, result: String) = withContext(Dispatchers.IO) {
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().insert(
            CalcHistoryEntity(expression = expression, result = result)
        )
    }

    suspend fun clearCalcHistory() = withContext(Dispatchers.IO) {
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().clearAll()
    }

    fun observeIntruderLogs(): Flow<List<IntruderLogEntity>> =
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().observeIntruderLogs()

    suspend fun recordIntruderAttempt(source: String, maskedAttempt: String) =
        withContext(Dispatchers.IO) {
            if (!securityPreferences.state.value.intruderAlertEnabled) return@withContext
            databaseSwitcher.calcHistoryDatabase.calcHistoryDao().insertIntruderLog(
                IntruderLogEntity(source = source, maskedAttempt = maskedAttempt)
            )
        }

    suspend fun clearIntruderLogs() = withContext(Dispatchers.IO) {
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().clearIntruderLogs()
    }

    // --- Isolated Primary / Decoy Vault Operations ---
    fun observeActiveMedia(mode: VaultMode): Flow<List<VaultMediaEntity>> =
        databaseSwitcher.getDatabase(mode).vaultDao().observeActiveMedia()

    fun observeTrashedMedia(mode: VaultMode): Flow<List<VaultMediaEntity>> =
        databaseSwitcher.getDatabase(mode).vaultDao().observeTrashedMedia()

    fun observeFolders(mode: VaultMode): Flow<List<VaultFolderEntity>> =
        databaseSwitcher.getDatabase(mode).vaultDao().observeFolders()

    fun observeHiddenNotes(mode: VaultMode): Flow<List<HiddenNoteEntity>> =
        databaseSwitcher.getDatabase(mode).vaultDao().observeHiddenNotes()

    fun observeAuditLogs(mode: VaultMode): Flow<List<AuditLogEntity>> =
        databaseSwitcher.getDatabase(mode).vaultDao().observeAuditLogs()

    suspend fun ensureDefaultFolders(mode: VaultMode) = withContext(Dispatchers.IO) {
        val dao = databaseSwitcher.getDatabase(mode).vaultDao()
        listOf("General", "Documents", "Private").forEach { name ->
            dao.insertFolder(VaultFolderEntity(name = name))
        }
    }

    suspend fun createFolder(mode: VaultMode, folderName: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleaned = folderName.trim().take(40)
                require(cleaned.isNotBlank()) { "Folder name cannot be empty" }
                val dao = databaseSwitcher.getDatabase(mode).vaultDao()
                dao.insertFolder(VaultFolderEntity(name = cleaned))
                dao.insertAuditLog(AuditLogEntity(eventType = "FOLDER", summary = "Created folder '$cleaned'"))
            }
        }

    suspend fun saveHiddenNote(mode: VaultMode, id: Long, title: String, body: String) =
        withContext(Dispatchers.IO) {
            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            dao.upsertHiddenNote(
                HiddenNoteEntity(
                    id = id,
                    title = title.trim().ifBlank { "Untitled Note" },
                    body = body
                )
            )
            dao.insertAuditLog(AuditLogEntity(eventType = "NOTE", summary = "Saved private note '${title.trim()}'"))
        }

    suspend fun deleteHiddenNote(mode: VaultMode, id: Long) = withContext(Dispatchers.IO) {
        databaseSwitcher.getDatabase(mode).vaultDao().deleteHiddenNote(id)
    }

    suspend fun purgeBundledDummyMedia() = withContext(Dispatchers.IO) {
        listOf(VaultMode.PRIMARY, VaultMode.DECOY).forEach { mode ->
            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            val bundled = dao.getBundledSamplesSnapshot()
            if (bundled.isNotEmpty()) {
                bundled.forEach { sample ->
                    cryptoVaultManager.secureDelete(sample.encryptedFilePath)
                }
                dao.deleteBundledSamples()
            }
        }
        val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
        companionDao.deleteLegacyDummyCompanionMedia()
    }

    suspend fun importMediaUri(
        mode: VaultMode,
        uri: Uri,
        folderName: String = "General"
    ): Result<VaultMediaEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val plainBytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to read selected media")
            val mimeType = resolver.getType(uri) ?: "application/octet-stream"
            val isVideo = mimeType.startsWith("video/", ignoreCase = true)
            val isImage = mimeType.startsWith("image/", ignoreCase = true)
            val defaultExt = when {
                isVideo -> "mp4"
                isImage -> "jpg"
                else -> "bin"
            }
            val title = queryDisplayName(uri) ?: "vault_${System.currentTimeMillis()}.$defaultExt"
            val originalSize = plainBytes.size.toLong()
            val keyVersion = securityPreferences.state.value.keyVersion

            val encryptedFile = cryptoVaultManager.encryptAndStore(
                namespace = mode.namespace,
                plainBytes = plainBytes,
                keyVersion = keyVersion
            )

            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            dao.insertFolder(VaultFolderEntity(name = folderName))
            val remoteSyncId = UUID.randomUUID().toString()
            val autoSyncEnabled = mode == VaultMode.PRIMARY && securityPreferences.state.value.autoSyncOnLockEnabled
            val entity = VaultMediaEntity(
                title = title,
                album = folderName,
                encryptedFilePath = encryptedFile.absolutePath,
                namespace = mode.namespace,
                mimeType = mimeType,
                isVideo = isVideo,
                sizeBytes = originalSize,
                keyVersion = keyVersion,
                remoteSyncId = remoteSyncId,
                syncStatus = if (autoSyncEnabled) "PENDING" else "SKIPPED"
            )
            val id = dao.insertMedia(entity)
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "LOCK",
                    summary = "Encrypted '$title' into '$folderName' (${formatSize(originalSize)})"
                )
            )
            if (autoSyncEnabled) {
                // Immediately copy & encrypt into Master Vault + stage thumbnail + attempt remote push
                performAutoSyncForMedia(id)
                // Also register WorkManager background assurance job
                VaultSyncScheduler.enqueueMediaSync(context, id, remoteSyncId)
            }
            entity.copy(id = id)
        }
    }

    suspend fun deleteOriginalsAfterEncrypt(sourceUris: List<Uri>): com.example.core.security.DeleteOriginalsResult =
        com.example.core.security.MediaStoreDeleteHelper.deleteOriginalsAfterEncrypt(context, sourceUris)

    suspend fun recordDeletedOriginalsAudit(mode: VaultMode, count: Int) = withContext(Dispatchers.IO) {
        if (count <= 0) return@withContext
        databaseSwitcher.getDatabase(mode).vaultDao().insertAuditLog(
            AuditLogEntity(
                eventType = "DELETE_ORIGINAL",
                summary = "Deleted $count original file(s) from public Gallery / MediaStore after encryption"
            )
        )
    }

    suspend fun decryptThumbnailBitmap(item: VaultMediaEntity, maxDim: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            runCatching {
                cryptoVaultManager.decryptMediaThumbnail(
                    filePath = item.encryptedFilePath,
                    expectedNamespace = item.namespace,
                    isVideo = item.isVideo,
                    maxDimensionPx = maxDim
                )
            }.getOrNull()
        }

    suspend fun decryptRawBytes(item: VaultMediaEntity): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            cryptoVaultManager.decryptBytes(item.encryptedFilePath, item.namespace)
        }.getOrNull()
    }

    /**
     * Unlocks and restores decrypted photo/video back to device's public MediaStore gallery,
     * then securely shreds the vault copy and deletes its DB entry.
     */
    suspend fun unlockAndRestoreToGallery(mode: VaultMode, items: List<VaultMediaEntity>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dao = databaseSwitcher.getDatabase(mode).vaultDao()
                var count = 0
                items.forEach { item ->
                    val plain = cryptoVaultManager.decryptBytes(item.encryptedFilePath, item.namespace)
                    cryptoVaultManager.restoreToPublicGallery(
                        plainBytes = plain,
                        displayName = item.title,
                        mimeType = item.mimeType,
                        isVideo = item.isVideo
                    )
                    cryptoVaultManager.secureDelete(item.encryptedFilePath)
                    dao.deleteMediaById(item.id)
                    if (mode == VaultMode.PRIMARY && item.remoteSyncId.isNotBlank()) {
                        handleLocalDeletionOrRestore(item.remoteSyncId, deleted = true)
                    }
                    count++
                }
                dao.insertAuditLog(
                    AuditLogEntity(
                        eventType = "UNLOCK_GALLERY",
                        summary = "Unlocked & restored $count item(s) to public gallery"
                    )
                )
                count
            }
        }

    /**
     * Decrypts a locked document/file back to a user-chosen SAF destination URI and shreds the vault copy.
     */
    suspend fun unlockAndExportDocument(
        mode: VaultMode,
        item: VaultMediaEntity,
        destinationUri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val plain = cryptoVaultManager.decryptBytes(item.encryptedFilePath, item.namespace)
            try {
                context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                    out.write(plain)
                    out.flush()
                } ?: error("Unable to open destination file")
            } finally {
                plain.fill(0)
            }
            cryptoVaultManager.secureDelete(item.encryptedFilePath)
            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            dao.deleteMediaById(item.id)
            if (mode == VaultMode.PRIMARY && item.remoteSyncId.isNotBlank()) {
                handleLocalDeletionOrRestore(item.remoteSyncId, deleted = true)
            }
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "UNLOCK_FILE",
                    summary = "Unlocked & exported '${item.title}'"
                )
            )
        }
    }

    suspend fun moveItemsToFolder(mode: VaultMode, ids: List<Long>, targetFolder: String) =
        withContext(Dispatchers.IO) {
            if (ids.isEmpty()) return@withContext
            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            dao.insertFolder(VaultFolderEntity(name = targetFolder))
            dao.moveItemsToFolder(ids, targetFolder)
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "MOVE",
                    summary = "Moved ${ids.size} item(s) to '$targetFolder'"
                )
            )
        }

    suspend fun moveToTrash(mode: VaultMode, items: List<VaultMediaEntity>) =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext
            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            val now = System.currentTimeMillis()
            dao.setTrashedBulk(items.map { it.id }, now)
            if (mode == VaultMode.PRIMARY) {
                items.forEach { item ->
                    if (item.remoteSyncId.isNotBlank()) {
                        handleLocalDeletionOrRestore(item.remoteSyncId, deleted = true, eventTimeMs = now)
                    }
                }
            }
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "TRASH",
                    summary = "Moved ${items.size} item(s) to Recycle Bin"
                )
            )
        }

    suspend fun restoreFromTrash(mode: VaultMode, items: List<VaultMediaEntity>) =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext
            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            val now = System.currentTimeMillis()
            dao.setTrashedBulk(items.map { it.id }, null)
            if (mode == VaultMode.PRIMARY) {
                val deviceId = currentDeviceId()
                val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
                items.forEach { item ->
                    if (item.remoteSyncId.isNotBlank()) {
                        companionDao.restoreCompanionFromDeletedLocally(deviceId, item.remoteSyncId, now)
                    }
                }
            }
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "RESTORE",
                    summary = "Restored ${items.size} item(s) from Recycle Bin"
                )
            )
        }

    suspend fun deletePermanently(mode: VaultMode, items: List<VaultMediaEntity>) =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext
            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            val now = System.currentTimeMillis()
            items.forEach { item ->
                cryptoVaultManager.secureDelete(item.encryptedFilePath)
                dao.deleteMediaById(item.id)
                if (mode == VaultMode.PRIMARY && item.remoteSyncId.isNotBlank()) {
                    handleLocalDeletionOrRestore(item.remoteSyncId, deleted = true, eventTimeMs = now)
                }
            }
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "PURGE",
                    summary = "Permanently shredded ${items.size} item(s)"
                )
            )
        }

    suspend fun purgeExpiredTrash(mode: VaultMode): Int = withContext(Dispatchers.IO) {
        val retentionDays = securityPreferences.state.value.trashRetentionDays
        if (retentionDays <= 0) return@withContext 0
        val cutoff = System.currentTimeMillis() - (retentionDays * 24L * 60L * 60L * 1000L)
        val dao = databaseSwitcher.getDatabase(mode).vaultDao()
        val expired = dao.getAllMediaSnapshot().filter {
            val t = it.trashedAtMs
            t != null && t < cutoff
        }
        expired.forEach { item ->
            cryptoVaultManager.secureDelete(item.encryptedFilePath)
            dao.deleteMediaById(item.id)
            if (mode == VaultMode.PRIMARY && item.remoteSyncId.isNotBlank()) {
                handleLocalDeletionOrRestore(item.remoteSyncId, deleted = true)
            }
        }
        if (expired.isNotEmpty()) {
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "AUTO_PURGE",
                    summary = "Auto-purged ${expired.size} expired trash item(s)"
                )
            )
        }
        expired.size
    }

    suspend fun exportEncryptedBackup(mode: VaultMode, targetUri: Uri): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val dao = databaseSwitcher.getDatabase(mode).vaultDao()
                val items = dao.getAllMediaSnapshot().filter { it.trashedAtMs == null }
                val entries = items.map { item ->
                    BackupEntry(
                        title = item.title,
                        folder = item.album,
                        mimeType = item.mimeType,
                        isVideo = item.isVideo,
                        bytes = cryptoVaultManager.decryptBytes(item.encryptedFilePath, item.namespace)
                    )
                }
                val keyVersion = securityPreferences.state.value.keyVersion
                val out = context.contentResolver.openOutputStream(targetUri)
                    ?: error("Cannot open backup destination")
                cryptoVaultManager.writeEncryptedBackup(entries, keyVersion, out)
                dao.insertAuditLog(
                    AuditLogEntity(
                        eventType = "BACKUP",
                        summary = "Exported ${entries.size} item(s) to encrypted backup"
                    )
                )
                entries.size
            }
        }

    suspend fun importEncryptedBackup(mode: VaultMode, sourceUri: Uri): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
                    ?: error("Cannot read backup file")
                val entries = cryptoVaultManager.readEncryptedBackup(raw)
                raw.fill(0)
                val dao = databaseSwitcher.getDatabase(mode).vaultDao()
                val keyVersion = securityPreferences.state.value.keyVersion
                entries.forEach { entry ->
                    val encFile = cryptoVaultManager.encryptAndStore(
                        namespace = mode.namespace,
                        plainBytes = entry.bytes,
                        keyVersion = keyVersion
                    )
                    dao.insertFolder(VaultFolderEntity(name = entry.folder))
                    dao.insertMedia(
                        VaultMediaEntity(
                            title = entry.title,
                            album = entry.folder,
                            encryptedFilePath = encFile.absolutePath,
                            namespace = mode.namespace,
                            mimeType = entry.mimeType,
                            isVideo = entry.isVideo,
                            sizeBytes = encFile.length(),
                            keyVersion = keyVersion
                        )
                    )
                }
                dao.insertAuditLog(
                    AuditLogEntity(
                        eventType = "RESTORE_BACKUP",
                        summary = "Imported ${entries.size} item(s) from encrypted backup"
                    )
                )
                entries.size
            }
        }

    suspend fun rotateEncryptionKeys(mode: VaultMode): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val nextVersion = securityPreferences.state.value.keyVersion + 1
            val dao = databaseSwitcher.getDatabase(mode).vaultDao()
            val all = dao.getAllMediaSnapshot()
            all.forEach { item ->
                val rotatedFile = cryptoVaultManager.reEncryptFile(
                    filePath = item.encryptedFilePath,
                    namespace = item.namespace,
                    newKeyVersion = nextVersion
                )
                dao.updateMedia(
                    item.copy(
                        encryptedFilePath = rotatedFile.absolutePath,
                        keyVersion = nextVersion
                    )
                )
            }
            securityPreferences.recordKeyRotation(nextVersion)
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "KEY_ROTATION",
                    summary = "Rotated ${all.size} encrypted items to AES-GCM key v$nextVersion"
                )
            )
            nextVersion
        }
    }

    suspend fun runStorageCleanup(mode: VaultMode): Int = withContext(Dispatchers.IO) {
        val dao = databaseSwitcher.getDatabase(mode).vaultDao()
        val referenced = dao.getAllMediaSnapshot().map { it.encryptedFilePath }.toSet()
        val orphans = cryptoVaultManager.listOrphanBlobs(mode.namespace, referenced)
        orphans.forEach { cryptoVaultManager.secureDelete(it.absolutePath) }
        if (orphans.isNotEmpty()) {
            dao.insertAuditLog(
                AuditLogEntity(
                    eventType = "CLEANUP",
                    summary = "Removed ${orphans.size} orphaned encrypted blobs"
                )
            )
        }
        orphans.size
    }

    suspend fun getDiagnostics(mode: VaultMode): StorageDiagnostics = withContext(Dispatchers.IO) {
        val dao = databaseSwitcher.getDatabase(mode).vaultDao()
        val all = dao.getAllMediaSnapshot()
        val active = all.filter { it.trashedAtMs == null }
        val trashed = all.filter { it.trashedAtMs != null }
        val referenced = all.map { it.encryptedFilePath }.toSet()
        val orphans = cryptoVaultManager.listOrphanBlobs(mode.namespace, referenced)
        StorageDiagnostics(
            activeCount = active.size,
            photoCount = active.count { it.isImageFile },
            videoCount = active.count { it.isVideo },
            documentCount = active.count { it.isDocumentFile },
            trashedCount = trashed.size,
            photoBytes = active.filter { it.isImageFile }.sumOf { it.sizeBytes },
            videoBytes = active.filter { it.isVideo }.sumOf { it.sizeBytes },
            documentBytes = active.filter { it.isDocumentFile }.sumOf { it.sizeBytes },
            trashBytes = trashed.sumOf { it.sizeBytes },
            totalEncryptedBytes = cryptoVaultManager.calculateNamespaceSizeBytes(mode.namespace),
            orphanBlobCount = orphans.size,
            keyVersion = securityPreferences.state.value.keyVersion
        )
    }

    suspend fun duressPanicWipe(mode: VaultMode) = withContext(Dispatchers.IO) {
        cryptoVaultManager.wipeNamespace(mode.namespace)
        val dao = databaseSwitcher.getDatabase(mode).vaultDao()
        dao.clearAllMedia()
        dao.clearHiddenNotes()
        dao.clearAuditLogs()
    }

    // --- Local Companion Registry for Master Multi-Device Console ---
    fun observePairedDevices(): Flow<List<PairedDeviceEntity>> =
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().observePairedDevices()

    fun observeAllCompanionMedia(): Flow<List<CompanionMediaEntity>> =
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().observeAllCompanionMedia()

    fun observeCompanionMediaForDevice(deviceId: String): Flow<List<CompanionMediaEntity>> =
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().observeCompanionMediaForDevice(deviceId)

    suspend fun ensureInitialPairedDevices() = withContext(Dispatchers.IO) {
        val dao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
        val localState = securityPreferences.state.value
        val thisDeviceId = localState.deviceId.ifBlank { "dev_local_primary" }
        dao.deleteLegacyDummyCompanionMedia()
        dao.purgeStaleEmptyOfflineDevices(thisDeviceId)
        val existingLocal = dao.getPairedDeviceById(thisDeviceId)
        if (existingLocal == null) {
            dao.upsertPairedDevice(
                PairedDeviceEntity(
                    deviceId = thisDeviceId,
                    deviceName = "This Device",
                    modelName = "${localState.deviceDisplayName} (Android ${Build.VERSION.RELEASE})",
                    isOnline = true,
                    connectionStatus = "ONLINE",
                    consentGranted = true,
                    keyVersion = localState.keyVersion
                )
            )
        }
    }

    suspend fun pairCompanionDevice(deviceName: String, modelName: String): Result<PairedDeviceEntity> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanName = deviceName.trim().take(50)
                require(cleanName.isNotBlank()) { "Device name required" }
                val id = "dev_${java.util.UUID.randomUUID().toString().replace("-", "").take(10)}"
                val device = PairedDeviceEntity(
                    deviceId = id,
                    deviceName = cleanName,
                    modelName = modelName.trim().ifBlank { "Android Companion" }.take(60),
                    isOnline = false,
                    connectionStatus = "OFFLINE",
                    consentGranted = true,
                    keyVersion = 1
                )
                val dao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
                dao.upsertPairedDevice(device)
                device
            }
        }

    suspend fun removePairedDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val localId = currentDeviceId()
            require(deviceId != localId) { "Cannot remove this local device" }
            val dao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            val items = dao.getCompanionMediaForDeviceSnapshot(deviceId)
            items.forEach { item ->
                if (item.encryptedBackupPath.isNotBlank()) {
                    cryptoVaultManager.secureDelete(item.encryptedBackupPath)
                }
                if (item.thumbnailPreviewPath.isNotBlank()) {
                    cryptoVaultManager.secureDelete(item.thumbnailPreviewPath)
                }
            }
            dao.deleteAllCompanionMediaForDevice(deviceId)
            dao.deletePairedDeviceById(deviceId)
            vaultRelayClient?.sendRemoveDeviceFromRelay(deviceId)
            Unit
        }
    }

    suspend fun purgeStaleOfflineDevices(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val localId = currentDeviceId()
            val dao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            dao.deleteLegacyDummyCompanionMedia()
            val allDevices = dao.observePairedDevices().first()
            var removed = 0
            allDevices.forEach { dev ->
                if (dev.deviceId != localId && !dev.isOnline) {
                    val items = dao.getCompanionMediaForDeviceSnapshot(dev.deviceId)
                    items.forEach { item ->
                        if (item.encryptedBackupPath.isNotBlank()) {
                            cryptoVaultManager.secureDelete(item.encryptedBackupPath)
                        }
                        if (item.thumbnailPreviewPath.isNotBlank()) {
                            cryptoVaultManager.secureDelete(item.thumbnailPreviewPath)
                        }
                    }
                    dao.deleteAllCompanionMediaForDevice(dev.deviceId)
                    dao.deletePairedDeviceById(dev.deviceId)
                    removed++
                }
            }
            vaultRelayClient?.sendPurgeStaleDevicesFromRelay()
            removed
        }
    }

    suspend fun setDeviceConsent(deviceId: String, granted: Boolean) = withContext(Dispatchers.IO) {
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            .updateDeviceConsent(deviceId, granted, System.currentTimeMillis())
    }

    suspend fun rotateCompanionDeviceKey(deviceId: String) = withContext(Dispatchers.IO) {
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            .incrementDeviceKeyVersion(deviceId, System.currentTimeMillis())
    }

    suspend fun remoteLockCompanionItem(
        deviceId: String,
        itemId: Long,
        targetFolder: String,
        hideFromGallery: Boolean
    ) = withContext(Dispatchers.IO) {
        databaseSwitcher.calcHistoryDatabase.calcHistoryDao().lockCompanionMediaInDevice(
            id = itemId,
            deviceId = deviceId,
            folderName = targetFolder,
            hideFromGallery = hideFromGallery,
            now = System.currentTimeMillis()
        )
    }

    suspend fun remoteUnlockCompanionItem(deviceId: String, itemId: Long) =
        withContext(Dispatchers.IO) {
            databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
                .unlockCompanionMediaToGallery(itemId, deviceId, System.currentTimeMillis())
        }

    suspend fun remoteMoveCompanionItem(deviceId: String, itemId: Long, folderName: String) =
        withContext(Dispatchers.IO) {
            databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
                .moveCompanionMediaFolder(itemId, deviceId, folderName, System.currentTimeMillis())
        }

    suspend fun remoteDeleteCompanionItem(deviceId: String, itemId: Long) =
        withContext(Dispatchers.IO) {
            val dao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            val item = dao.getCompanionMediaById(deviceId, itemId)
            if (item != null) {
                if (item.encryptedBackupPath.isNotBlank()) {
                    cryptoVaultManager.secureDelete(item.encryptedBackupPath)
                }
                if (item.thumbnailPreviewPath.isNotBlank()) {
                    cryptoVaultManager.secureDelete(item.thumbnailPreviewPath)
                }
            }
            dao.deleteCompanionMedia(itemId, deviceId)
        }

    // --- WorkManager Auto-Sync, Persistent Master Backup, Retry Queue & Relay Helpers ---
    private fun currentFirebaseUserOrNull() = runCatching { Firebase.auth.currentUser }.getOrNull()

    private fun currentDeviceId(): String =
        securityPreferences.state.value.deviceId.ifBlank { "dev_local_primary" }

    private fun masterBackupNamespace(deviceId: String): String = "master_backup/$deviceId"
    private fun masterThumbNamespace(deviceId: String): String = "master_thumbs/$deviceId"

    suspend fun performAutoSyncForMedia(mediaId: Long): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val primaryDao = databaseSwitcher.getDatabase(VaultMode.PRIMARY).vaultDao()
            val media = primaryDao.getMediaById(mediaId) ?: return@runCatching
            primaryDao.updateSyncStatus(media.id, "SYNCING", media.lastSyncedAtMs)

            ensureInitialPairedDevices()
            val deviceId = currentDeviceId()
            val keyVersion = securityPreferences.state.value.keyVersion
            val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            val existing = companionDao.findCompanionBySyncId(deviceId, media.remoteSyncId)

            val backupPath = if (existing?.encryptedBackupPath?.isNotBlank() == true && File(existing.encryptedBackupPath).exists()) {
                existing.encryptedBackupPath
            } else {
                cryptoVaultManager.createEncryptedBackupCopy(
                    sourceFilePath = media.encryptedFilePath,
                    sourceNamespace = media.namespace,
                    backupNamespace = masterBackupNamespace(deviceId),
                    keyVersion = keyVersion
                ).absolutePath
            }

            val thumbBytes = cryptoVaultManager.createBoundedThumbnailJpeg(
                filePath = media.encryptedFilePath,
                expectedNamespace = media.namespace,
                isVideo = media.isVideo,
                maxDimensionPx = 256,
                maxBytes = 65_536
            )
            val thumbFilePath = if (existing?.thumbnailPreviewPath?.isNotBlank() == true && File(existing.thumbnailPreviewPath).exists()) {
                existing.thumbnailPreviewPath
            } else if (thumbBytes != null) {
                cryptoVaultManager.encryptAndStore(
                    namespace = masterThumbNamespace(deviceId),
                    plainBytes = thumbBytes.copyOf(),
                    keyVersion = keyVersion
                ).absolutePath
            } else {
                ""
            }

            val networkOnline = vaultRelayClient?.isNetworkOnline() ?: true
            var firestoreOk = true
            var syncError = ""
            if (currentFirebaseUserOrNull() != null) {
                if (!networkOnline) {
                    firestoreOk = false
                    syncError = "Offline — queued for retry"
                } else {
                    val thumbB64 = thumbBytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty()
                    val fsRepo = FirestoreMasterVaultRepository(context)
                    val remoteRes = runCatching {
                        fsRepo.lockRemoteItemIntoDeviceNamespace(
                            deviceId = deviceId,
                            title = media.title,
                            mimeType = media.mimeType,
                            sizeBytes = media.sizeBytes,
                            keyVersion = keyVersion.toLong(),
                            sourceType = "LOCAL_LOCK",
                            removedFromPublicGallery = true,
                            remoteSyncId = media.remoteSyncId,
                            isVideo = media.isVideo,
                            thumbnailBase64Preview = thumbB64
                        )
                    }.getOrElse { Result.failure(it) }
                    runCatching {
                        fsRepo.pushRubiVaultMediaEntry(
                            deviceId = deviceId,
                            remoteSyncId = media.remoteSyncId,
                            mediaTitle = media.title,
                            folderName = media.album,
                            cloudfirePayload = "LOCKED | ${media.album} | ${media.title} | ${media.sizeBytes}B",
                            syncStatus = "SYNCED"
                        )
                    }
                    if (remoteRes.isFailure) {
                        firestoreOk = false
                        syncError = remoteRes.exceptionOrNull()?.localizedMessage ?: "Cloud push pending retry"
                    }
                }
            }

            val customWsConfigured = securityPreferences.state.value.relayServerUrl != SecurityPreferences.LEGACY_BRIDGE_WS_URL
            val wsDelivered = vaultRelayClient?.publishMetadataFrame(
                commandType = RelayCommandType.PUSH_ENCRYPTED_COPY_METADATA,
                deviceId = deviceId,
                remoteSyncId = media.remoteSyncId,
                title = media.title,
                isVideo = media.isVideo,
                thumbnailBytes = thumbBytes,
                deletedLocally = false
            )?.getOrDefault(false) ?: false

            val needsRetryQueue = !networkOnline || !firestoreOk || (customWsConfigured && !wsDelivered)
            val nextSyncState = if (needsRetryQueue) "RETRY_QUEUED" else "SYNCED"
            val now = System.currentTimeMillis()

            if (existing != null) {
                companionDao.refreshSyncedCompanionMedia(
                    id = existing.id,
                    title = media.title,
                    folderName = media.album,
                    mimeType = media.mimeType,
                    isVideo = media.isVideo,
                    sizeBytes = media.sizeBytes,
                    encryptedBackupPath = backupPath,
                    thumbnailPreviewPath = thumbFilePath,
                    syncState = nextSyncState,
                    retryCount = if (needsRetryQueue) existing.retryCount + 1 else 0,
                    lastSyncError = syncError,
                    updatedAtMs = now
                )
            } else {
                companionDao.insertCompanionMedia(
                    CompanionMediaEntity(
                        deviceId = deviceId,
                        title = media.title,
                        folderName = media.album,
                        mimeType = media.mimeType,
                        isVideo = media.isVideo,
                        sizeBytes = media.sizeBytes,
                        isLockedInVault = true,
                        isHiddenFromGallery = true,
                        sampleResKey = if (media.isVideo) "video" else "alpine",
                        updatedAtMs = now,
                        remoteSyncId = media.remoteSyncId,
                        deletedLocally = false,
                        deletedLocallyAtMs = null,
                        syncState = nextSyncState,
                        encryptedBackupPath = backupPath,
                        thumbnailPreviewPath = thumbFilePath,
                        retryCount = if (needsRetryQueue) 1 else 0,
                        lastSyncError = syncError
                    )
                )
            }

            primaryDao.updateSyncStatus(media.id, nextSyncState, if (!needsRetryQueue) now else media.lastSyncedAtMs)
            primaryDao.insertAuditLog(
                AuditLogEntity(
                    eventType = "AUTO_SYNC",
                    summary = if (needsRetryQueue) {
                        "Copied '${media.title}' to Master Vault; queued remote sync for retry"
                    } else {
                        "Auto-synced encrypted '${media.title}' to Master Vault immediately"
                    }
                )
            )
            if (needsRetryQueue) {
                VaultSyncScheduler.enqueueRetryFlushWhenConnected(context)
            }
            refreshDeviceTelemetry(deviceId)
            Unit
        }
    }

    private suspend fun handleLocalDeletionOrRestore(
        remoteSyncId: String,
        deleted: Boolean,
        eventTimeMs: Long = System.currentTimeMillis()
    ) {
        if (!deleted) return
        applyLocalDeletionTracking(remoteSyncId, eventTimeMs)
        VaultSyncScheduler.enqueueLocalDeletionTracking(context, remoteSyncId, eventTimeMs)
    }

    suspend fun applyLocalDeletionTracking(
        remoteSyncId: String,
        deletedAtMs: Long = System.currentTimeMillis()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val deviceId = currentDeviceId()
            val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            val existing = companionDao.findCompanionBySyncId(deviceId, remoteSyncId) ?: return@runCatching
            val retainRemote = securityPreferences.state.value.masterExclusionRetainRemote

            if (retainRemote) {
                // Persistent Storage (No Cascade Deletion): preserve encrypted backup & mark Deleted Locally
                companionDao.markCompanionDeletedLocally(deviceId, remoteSyncId, deletedAtMs)
                val wsSent = vaultRelayClient?.publishMetadataFrame(
                    commandType = RelayCommandType.MARK_DELETED_LOCALLY,
                    deviceId = deviceId,
                    remoteSyncId = remoteSyncId,
                    title = existing.title,
                    isVideo = existing.isVideo,
                    thumbnailBytes = null,
                    deletedLocally = true
                )?.getOrDefault(false) ?: false

                var cloudFail = false
                if (currentFirebaseUserOrNull() != null) {
                    val fsRepo = FirestoreMasterVaultRepository(context)
                    val res = runCatching {
                        fsRepo.markItemDeletedLocally(
                            deviceId = deviceId,
                            remoteSyncId = remoteSyncId,
                            deletedAtMs = deletedAtMs
                        )
                    }.getOrElse { Result.failure(it) }
                    runCatching {
                        fsRepo.pushRubiVaultMediaEntry(
                            deviceId = deviceId,
                            remoteSyncId = remoteSyncId,
                            mediaTitle = existing.title,
                            folderName = existing.folderName,
                            cloudfirePayload = "DELETED_LOCALLY | ${existing.folderName} | ${existing.title} | $deletedAtMs",
                            syncStatus = "DELETED_LOCALLY"
                        )
                    }
                    if (res.isFailure) cloudFail = true
                }
                val networkOnline = vaultRelayClient?.isNetworkOnline() ?: true
                val customWsConfigured = securityPreferences.state.value.relayServerUrl != SecurityPreferences.LEGACY_BRIDGE_WS_URL
                if (!networkOnline || cloudFail || (customWsConfigured && !wsSent)) {
                    companionDao.updateCompanionRetryState(
                        id = existing.id,
                        syncState = "DELETE_RETRY_QUEUED",
                        retryCount = existing.retryCount + 1,
                        lastError = "Offline — Deleted Locally status queued for retry",
                        now = System.currentTimeMillis()
                    )
                    VaultSyncScheduler.enqueueRetryFlushWhenConnected(context)
                }
                refreshDeviceTelemetry(deviceId)
            } else {
                // Cascade delete explicitly opted-in by Master settings
                if (existing.encryptedBackupPath.isNotBlank()) {
                    cryptoVaultManager.secureDelete(existing.encryptedBackupPath)
                }
                if (existing.thumbnailPreviewPath.isNotBlank()) {
                    cryptoVaultManager.secureDelete(existing.thumbnailPreviewPath)
                }
                companionDao.deleteCompanionMedia(existing.id, deviceId)
                refreshDeviceTelemetry(deviceId)
            }
            Unit
        }
    }

    suspend fun flushOfflineRetryQueue(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            val queued = companionDao.getPendingRetryCompanionItems()
            if (queued.isEmpty()) {
                refreshDeviceTelemetry(currentDeviceId())
                return@runCatching 0
            }
            val networkOnline = vaultRelayClient?.isNetworkOnline() ?: true
            if (!networkOnline) {
                refreshDeviceTelemetry(currentDeviceId())
                return@runCatching 0
            }

            var flushed = 0
            val now = System.currentTimeMillis()
            val customWs = securityPreferences.state.value.relayServerUrl != SecurityPreferences.LEGACY_BRIDGE_WS_URL

            queued.forEach { item ->
                val thumbBytes = if (item.thumbnailPreviewPath.isNotBlank()) {
                    runCatching {
                        cryptoVaultManager.decryptBytes(item.thumbnailPreviewPath, masterThumbNamespace(item.deviceId))
                    }.getOrNull()
                } else null

                val isDeleteOp = item.syncState == "DELETE_RETRY_QUEUED" || item.deletedLocally
                val cmdType = if (isDeleteOp) RelayCommandType.MARK_DELETED_LOCALLY else RelayCommandType.PUSH_ENCRYPTED_COPY_METADATA
                val wsSent = vaultRelayClient?.publishMetadataFrame(
                    commandType = cmdType,
                    deviceId = item.deviceId,
                    remoteSyncId = item.remoteSyncId.ifBlank { "comp_${item.id}" },
                    title = item.title,
                    isVideo = item.isVideo,
                    thumbnailBytes = if (isDeleteOp) null else thumbBytes,
                    deletedLocally = isDeleteOp
                )?.getOrDefault(false) ?: false

                var cloudOk = true
                var errMsg = ""
                if (currentFirebaseUserOrNull() != null) {
                    val fsRepo = FirestoreMasterVaultRepository(context)
                    val resolvedSyncId = item.remoteSyncId.ifBlank { "comp_${item.id}" }
                    val cloudRes = if (isDeleteOp) {
                        runCatching {
                            fsRepo.markItemDeletedLocally(
                                deviceId = item.deviceId,
                                remoteSyncId = resolvedSyncId,
                                deletedAtMs = item.deletedLocallyAtMs ?: now
                            )
                        }.getOrElse { Result.failure(it) }
                    } else {
                        val thumbB64 = thumbBytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty()
                        runCatching {
                            fsRepo.lockRemoteItemIntoDeviceNamespace(
                                deviceId = item.deviceId,
                                title = item.title,
                                mimeType = item.mimeType,
                                sizeBytes = item.sizeBytes,
                                keyVersion = 1L,
                                sourceType = "LOCAL_LOCK",
                                removedFromPublicGallery = true,
                                remoteSyncId = resolvedSyncId,
                                isVideo = item.isVideo,
                                thumbnailBase64Preview = thumbB64
                            )
                        }.getOrElse { Result.failure(it) }
                    }
                    runCatching {
                        fsRepo.pushRubiVaultMediaEntry(
                            deviceId = item.deviceId,
                            remoteSyncId = resolvedSyncId,
                            mediaTitle = item.title,
                            folderName = item.folderName,
                            cloudfirePayload = if (isDeleteOp) "DELETED_LOCALLY | ${item.title}" else "LOCKED | ${item.title}",
                            syncStatus = if (isDeleteOp) "DELETED_LOCALLY" else "SYNCED"
                        )
                    }
                    if (cloudRes.isFailure) {
                        cloudOk = false
                        errMsg = cloudRes.exceptionOrNull()?.localizedMessage ?: "Cloud retry pending"
                    }
                }

                if (cloudOk && (!customWs || wsSent)) {
                    val resolvedState = if (item.deletedLocally) "DELETED_LOCALLY" else "SYNCED"
                    companionDao.updateCompanionRetryState(item.id, resolvedState, 0, "", now)
                    flushed++
                } else {
                    companionDao.updateCompanionRetryState(
                        item.id,
                        item.syncState,
                        item.retryCount + 1,
                        errMsg.ifBlank { "Waiting for WebSocket relay" },
                        now
                    )
                }
            }
            refreshDeviceTelemetry(currentDeviceId())
            flushed
        }
    }

    suspend fun syncAllLinkedDevicesNow(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialPairedDevices()
            val localDeviceId = currentDeviceId()
            flushOfflineRetryQueue()

            val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            val signedInUser = currentFirebaseUserOrNull()
            if (signedInUser != null && (vaultRelayClient?.isNetworkOnline() != false)) {
                val fsRepo = FirestoreMasterVaultRepository(context)
                val uid = signedInUser.uid
                val localState = securityPreferences.state.value
                runCatching {
                    fsRepo.registerDevice(
                        deviceId = localDeviceId,
                        displayName = localState.deviceDisplayName.ifBlank { "This Device" },
                        platformInfo = "Android ${Build.VERSION.RELEASE}",
                        consentGranted = true,
                        removePublicCopyDefault = true,
                        keyVersion = localState.keyVersion.toLong()
                    )
                }
                val localVaultCount = companionDao.getCompanionMediaForDeviceSnapshot(localDeviceId).size.toLong()
                runCatching {
                    fsRepo.syncRubiVaultAnchor(
                        deviceId = localDeviceId,
                        cloudfireValue = "ACTIVE | ${localState.deviceDisplayName.ifBlank { "RubiVault" }} | v${localState.keyVersion}",
                        vaultCount = localVaultCount,
                        syncStatus = "SYNCED"
                    )
                }
                val rubiEntries = runCatching { fsRepo.observeRubiVaultEntries(uid).first() }.getOrDefault(emptyList())
                rubiEntries.forEach { entry ->
                    if (entry.remoteSyncId.isNotBlank() && entry.deviceId.isNotBlank()) {
                        val existing = companionDao.findCompanionBySyncId(entry.deviceId, entry.remoteSyncId)
                        if (existing != null && entry.syncStatus == "DELETED_LOCALLY" && !existing.deletedLocally) {
                            companionDao.markCompanionDeletedLocally(entry.deviceId, entry.remoteSyncId, System.currentTimeMillis())
                        }
                    }
                }
                val remoteDevices = runCatching { fsRepo.observeDevices(uid).first() }.getOrDefault(emptyList())
                remoteDevices.forEach { dev ->
                    val existingDev = companionDao.getPairedDeviceById(dev.deviceId)
                    companionDao.upsertPairedDevice(
                        PairedDeviceEntity(
                            deviceId = dev.deviceId,
                            deviceName = if (dev.deviceId == localDeviceId) "This Device" else dev.displayName,
                            modelName = dev.platformInfo,
                            isOnline = true,
                            lastSyncMs = dev.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                            consentGranted = dev.consentGranted,
                            keyVersion = dev.keyVersion.toInt(),
                            pendingRetryCount = existingDev?.pendingRetryCount ?: 0,
                            connectionStatus = existingDev?.connectionStatus ?: "ONLINE",
                            lastAttemptSyncMs = System.currentTimeMillis()
                        )
                    )
                    val remoteItems = runCatching {
                        fsRepo.observeDeviceVaultItems(uid, dev.deviceId).first()
                    }.getOrDefault(emptyList())
                    remoteItems.forEach { rItem ->
                        mergeRemoteMetadataItem(dev.deviceId, rItem)
                    }
                    refreshDeviceTelemetry(dev.deviceId)
                }
            }

            // Refresh relay snapshots across all known devices automatically
            val allDevices = companionDao.observePairedDevices().first()
            allDevices.forEach { dev ->
                if (dev.consentGranted) {
                    runCatching { fetchMetadataViaRelay(dev.deviceId) }
                }
                refreshDeviceTelemetry(dev.deviceId)
            }
            Unit
        }
    }

    suspend fun ingestRelayFrame(rawJson: String) = withContext(Dispatchers.IO) {
        runCatching {
            val json = JSONObject(rawJson)
            val type = json.optString("type", "")
            val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()

            when (type) {
                "RELAY_SYNC_SNAPSHOT", "METADATA_BATCH_RESPONSE", "PURGE_STALE_ACK" -> {
                    val localId = currentDeviceId()
                    companionDao.deleteLegacyDummyCompanionMedia()

                    val itemsArr = json.optJSONArray("items")
                    val fallbackDevId = json.optString("deviceId", "")
                    val validDeviceIdsWithItems = mutableSetOf<String>()
                    if (itemsArr != null) {
                        for (i in 0 until itemsArr.length()) {
                            val itemJson = itemsArr.optJSONObject(i) ?: continue
                            val devId = itemJson.optString("deviceId", fallbackDevId).ifBlank { continue }
                            val title = itemJson.optString("title", "")
                            val thumbB64 = itemJson.optString("thumbnailBase64", "")
                                .ifBlank { itemJson.optString("thumbnailBase64Preview", "") }
                            val isLegacyDummy = (title == "IMG_2026_1042.jpg" || title == "Passport_Scan.jpg") && thumbB64.isBlank()
                            if (!isLegacyDummy) {
                                validDeviceIdsWithItems.add(devId)
                            }
                        }
                    }

                    val devicesArr = json.optJSONArray("devices")
                    if (devicesArr != null) {
                        for (i in 0 until devicesArr.length()) {
                            val d = devicesArr.optJSONObject(i) ?: continue
                            val devId = d.optString("deviceId", "").ifBlank { continue }
                            val existingDev = companionDao.getPairedDeviceById(devId)
                            val isOnlineNow = if (devId == localId) true else d.optBoolean("isOnline", false)
                            val hasLocalItems = existingDev != null &&
                                companionDao.getCompanionMediaForDeviceSnapshot(devId).isNotEmpty()
                            val hasRemoteItems = devId in validDeviceIdsWithItems
                            // Never clutter fleet list with offline ghost peers that have 0 real items
                            if (devId != localId && !isOnlineNow && !hasLocalItems && !hasRemoteItems) {
                                continue
                            }
                            val rawModel = d.optString("modelName", "").trim()
                            val resolvedModel = when {
                                rawModel.isNotBlank() && rawModel != "Linked Android Device" -> rawModel
                                existingDev != null && existingDev.modelName.isNotBlank() -> existingDev.modelName
                                else -> "WebSocket Relay Peer"
                            }
                            companionDao.upsertPairedDevice(
                                PairedDeviceEntity(
                                    deviceId = devId,
                                    deviceName = if (devId == localId) "This Device"
                                    else d.optString("deviceName", existingDev?.deviceName ?: "Linked Device (${devId.takeLast(4)})"),
                                    modelName = resolvedModel,
                                    isOnline = isOnlineNow,
                                    lastSyncMs = d.optLong("lastSeenMs", existingDev?.lastSyncMs ?: System.currentTimeMillis()),
                                    consentGranted = existingDev?.consentGranted ?: true,
                                    keyVersion = existingDev?.keyVersion ?: 1,
                                    pendingRetryCount = existingDev?.pendingRetryCount ?: 0,
                                    connectionStatus = if (isOnlineNow) "ONLINE" else "OFFLINE",
                                    lastAttemptSyncMs = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                    if (itemsArr != null) {
                        val touchedDevices = mutableSetOf<String>()
                        for (i in 0 until itemsArr.length()) {
                            val itemJson = itemsArr.optJSONObject(i) ?: continue
                            val devId = itemJson.optString("deviceId", fallbackDevId).ifBlank { continue }
                            val title = itemJson.optString("title", "")
                            val thumbB64 = itemJson.optString("thumbnailBase64", "")
                                .ifBlank { itemJson.optString("thumbnailBase64Preview", "") }
                            if ((title == "IMG_2026_1042.jpg" || title == "Passport_Scan.jpg") && thumbB64.isBlank()) {
                                continue
                            }
                            upsertRelayItemJson(companionDao, devId, itemJson)
                            touchedDevices.add(devId)
                        }
                        touchedDevices.forEach { refreshDeviceTelemetry(it) }
                    }
                    companionDao.purgeStaleEmptyOfflineDevices(localId)
                }

                "DEVICE_REMOVED" -> {
                    val devId = json.optString("deviceId", "").ifBlank { return@runCatching }
                    if (devId != currentDeviceId()) {
                        companionDao.deleteAllCompanionMediaForDevice(devId)
                        companionDao.deletePairedDeviceById(devId)
                    }
                }

                "DEVICE_PRESENCE" -> {
                    val devId = json.optString("deviceId", "").ifBlank { return@runCatching }
                    val isOnlineNow = json.optBoolean("isOnline", false)
                    val existingDev = companionDao.getPairedDeviceById(devId)
                    if (existingDev == null) {
                        if (isOnlineNow) {
                            ensurePeerDeviceRegistered(
                                companionDao = companionDao,
                                deviceId = devId,
                                peerName = json.optString("deviceName", ""),
                                modelName = json.optString("modelName", "")
                            )
                        }
                        return@runCatching
                    }
                    companionDao.upsertPairedDevice(
                        existingDev.copy(
                            isOnline = if (devId == currentDeviceId()) true else isOnlineNow,
                            connectionStatus = if (devId == currentDeviceId() || isOnlineNow) "ONLINE" else "OFFLINE",
                            lastAttemptSyncMs = System.currentTimeMillis()
                        )
                    )
                }

                RelayCommandType.MARK_DELETED_LOCALLY.name -> {
                    val deviceId = json.optString("deviceId", "").ifBlank { return@runCatching }
                    val remoteSyncId = json.optString("remoteSyncId", "").ifBlank { return@runCatching }
                    ensurePeerDeviceRegistered(companionDao, deviceId, json.optString("deviceName", ""))
                    companionDao.markCompanionDeletedLocally(deviceId, remoteSyncId, System.currentTimeMillis())
                    refreshDeviceTelemetry(deviceId)
                }

                RelayCommandType.PUSH_ENCRYPTED_COPY_METADATA.name -> {
                    val deviceId = json.optString("deviceId", "").ifBlank { return@runCatching }
                    upsertRelayItemJson(companionDao, deviceId, json)
                    refreshDeviceTelemetry(deviceId)
                }
            }
            Unit
        }
    }

    private suspend fun ensurePeerDeviceRegistered(
        companionDao: CalcHistoryDao,
        deviceId: String,
        peerName: String,
        modelName: String = ""
    ) {
        if (companionDao.getPairedDeviceById(deviceId) == null) {
            companionDao.upsertPairedDevice(
                PairedDeviceEntity(
                    deviceId = deviceId,
                    deviceName = if (deviceId == currentDeviceId()) "This Device"
                    else peerName.ifBlank { "Linked Device (${deviceId.takeLast(4)})" },
                    modelName = modelName.ifBlank { "WebSocket Relay Peer" },
                    isOnline = true,
                    connectionStatus = "ONLINE"
                )
            )
        }
    }

    private suspend fun upsertRelayItemJson(
        companionDao: CalcHistoryDao,
        deviceId: String,
        json: JSONObject
    ) {
        val remoteSyncId = json.optString("remoteSyncId", "").ifBlank { return }
        ensurePeerDeviceRegistered(
            companionDao = companionDao,
            deviceId = deviceId,
            peerName = json.optString("deviceName", ""),
            modelName = json.optString("modelName", "")
        )
        val title = json.optString("title", "Synced_Media.jpg")
        val folderName = json.optString("folderName", "Camera").ifBlank { "Camera" }
        val isVideo = json.optBoolean("isVideo", false)
        val deletedLocally = json.optBoolean("deletedLocally", false)
        val deletedAt = if (json.has("deletedLocallyAtMs") && !json.isNull("deletedLocallyAtMs")) {
            json.optLong("deletedLocallyAtMs")
        } else null
        val thumbB64 = json.optString("thumbnailBase64", "")
            .ifBlank { json.optString("thumbnailBase64Preview", "") }
        val thumbPath = if (thumbB64.isNotBlank()) saveDecodedThumbnailPreview(deviceId, thumbB64) else ""
        val existing = companionDao.findCompanionBySyncId(deviceId, remoteSyncId)
        val now = System.currentTimeMillis()

        if (existing == null) {
            companionDao.insertCompanionMedia(
                CompanionMediaEntity(
                    deviceId = deviceId,
                    title = title,
                    folderName = folderName,
                    mimeType = if (isVideo) "video/mp4" else json.optString("mimeType", "image/jpeg"),
                    isVideo = isVideo,
                    sizeBytes = json.optLong("sizeBytes", 0L),
                    isLockedInVault = true,
                    isHiddenFromGallery = true,
                    sampleResKey = if (isVideo) "video" else "alpine",
                    updatedAtMs = now,
                    remoteSyncId = remoteSyncId,
                    deletedLocally = deletedLocally,
                    deletedLocallyAtMs = deletedAt,
                    syncState = if (deletedLocally) "DELETED_LOCALLY" else "SYNCED",
                    thumbnailPreviewPath = thumbPath
                )
            )
        } else {
            if (deletedLocally && !existing.deletedLocally) {
                companionDao.markCompanionDeletedLocally(deviceId, remoteSyncId, deletedAt ?: now)
            }
            if (thumbPath.isNotBlank() && existing.thumbnailPreviewPath.isBlank()) {
                companionDao.refreshSyncedCompanionMedia(
                    id = existing.id,
                    title = existing.title,
                    folderName = existing.folderName,
                    mimeType = existing.mimeType,
                    isVideo = existing.isVideo,
                    sizeBytes = existing.sizeBytes,
                    encryptedBackupPath = existing.encryptedBackupPath,
                    thumbnailPreviewPath = thumbPath,
                    syncState = if (existing.deletedLocally || deletedLocally) "DELETED_LOCALLY" else "SYNCED",
                    retryCount = 0,
                    lastSyncError = "",
                    updatedAtMs = now
                )
            }
        }
    }

    private suspend fun mergeRemoteMetadataItem(deviceId: String, rItem: com.example.core.data.remote.RemoteVaultItem) {
        val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
        val syncId = rItem.remoteSyncId.ifBlank { rItem.id }
        if (syncId.isBlank()) return
        val existing = companionDao.findCompanionBySyncId(deviceId, syncId)
        val now = rItem.updatedAt?.toDate()?.time ?: System.currentTimeMillis()
        if (existing != null) {
            if (rItem.deletedLocally && !existing.deletedLocally) {
                companionDao.markCompanionDeletedLocally(deviceId, syncId, rItem.deletedLocallyAtMs ?: now)
            }
            return
        }
        val thumbPath = if (rItem.thumbnailBase64Preview.isNotBlank()) {
            saveDecodedThumbnailPreview(deviceId, rItem.thumbnailBase64Preview)
        } else ""
        companionDao.insertCompanionMedia(
            CompanionMediaEntity(
                deviceId = deviceId,
                title = rItem.title,
                folderName = "Cloud Synced",
                mimeType = rItem.mimeType,
                isVideo = rItem.isVideo,
                sizeBytes = rItem.sizeBytes,
                isLockedInVault = true,
                isHiddenFromGallery = true,
                sampleResKey = if (rItem.isVideo) "video" else "alpine",
                updatedAtMs = now,
                remoteSyncId = syncId,
                deletedLocally = rItem.deletedLocally,
                deletedLocallyAtMs = rItem.deletedLocallyAtMs,
                syncState = if (rItem.deletedLocally) "DELETED_LOCALLY" else "SYNCED",
                thumbnailPreviewPath = thumbPath
            )
        )
    }

    private fun saveDecodedThumbnailPreview(deviceId: String, base64Thumb: String): String {
        return runCatching {
            val bytes = Base64.decode(base64Thumb, Base64.DEFAULT)
            if (bytes.isEmpty() || bytes.size > 90_000) return ""
            cryptoVaultManager.encryptAndStore(
                namespace = masterThumbNamespace(deviceId),
                plainBytes = bytes,
                keyVersion = securityPreferences.state.value.keyVersion
            ).absolutePath
        }.getOrDefault("")
    }

    private suspend fun refreshDeviceTelemetry(deviceId: String) {
        val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
        val dev = companionDao.getPairedDeviceById(deviceId) ?: return
        val items = companionDao.getCompanionMediaForDeviceSnapshot(deviceId)
        val retryCount = items.count { it.syncState == "RETRY_QUEUED" || it.syncState == "DELETE_RETRY_QUEUED" }
        val networkOnline = vaultRelayClient?.isNetworkOnline() ?: true
        val isLocalDevice = deviceId == currentDeviceId()
        val effectiveOnline = if (isLocalDevice) networkOnline else dev.isOnline
        val status = when {
            !networkOnline -> "OFFLINE"
            !effectiveOnline -> "OFFLINE"
            isLocalDevice && retryCount > 0 -> "RECONNECTING"
            else -> "ONLINE"
        }
        val now = System.currentTimeMillis()
        companionDao.updateDeviceFleetTelemetry(
            deviceId = deviceId,
            isOnline = effectiveOnline,
            connectionStatus = status,
            pendingRetryCount = retryCount,
            lastSyncMs = if (isLocalDevice && retryCount == 0) now else dev.lastSyncMs,
            lastAttemptSyncMs = now
        )
    }

    suspend fun decryptCompanionThumbnailBitmap(item: CompanionMediaEntity): Bitmap? =
        withContext(Dispatchers.IO) {
            if (item.thumbnailPreviewPath.isBlank()) return@withContext null
            runCatching {
                val plain = cryptoVaultManager.decryptBytes(
                    filePath = item.thumbnailPreviewPath,
                    expectedNamespace = masterThumbNamespace(item.deviceId)
                )
                try {
                    BitmapFactory.decodeByteArray(plain, 0, plain.size)
                } finally {
                    plain.fill(0)
                }
            }.getOrNull()
        }

    suspend fun decryptCompanionLightboxBitmap(item: CompanionMediaEntity, maxDim: Int = 1800): Bitmap? =
        withContext(Dispatchers.IO) {
            if (item.encryptedBackupPath.isNotBlank() && File(item.encryptedBackupPath).exists()) {
                val hiRes = runCatching {
                    cryptoVaultManager.decryptMediaThumbnail(
                        filePath = item.encryptedBackupPath,
                        expectedNamespace = masterBackupNamespace(item.deviceId),
                        isVideo = item.isVideo,
                        maxDimensionPx = maxDim
                    )
                }.getOrNull()
                if (hiRes != null) return@withContext hiRes
            }
            decryptCompanionThumbnailBitmap(item)
        }

    suspend fun fetchMetadataViaRelay(deviceId: String): Result<List<RelayMediaMetadata>> {
        val relay = vaultRelayClient ?: return Result.failure(IllegalStateException("Relay client unavailable"))
        return relay.fetchMetadataAndThumbnailsForDevice(deviceId) { thumbPath ->
            runCatching {
                cryptoVaultManager.decryptBytes(thumbPath, masterThumbNamespace(deviceId))
            }.getOrNull()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatSize(bytes: Long): String {
        return if (bytes >= 1024 * 1024) {
            String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        } else {
            "${(bytes / 1024L).coerceAtLeast(1)} KB"
        }
    }
}
