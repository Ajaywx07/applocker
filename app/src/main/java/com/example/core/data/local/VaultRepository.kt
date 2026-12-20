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
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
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

    suspend fun ensureDecoySamplesIfEmpty() = withContext(Dispatchers.IO) {
        ensureDefaultFolders(VaultMode.DECOY)
        val dao = databaseSwitcher.getDatabase(VaultMode.DECOY).vaultDao()
        if (dao.countAllMedia() > 0) return@withContext
        val keyVersion = securityPreferences.state.value.keyVersion
        val samples = listOf(
            Triple(R.drawable.img_decoy_alpine_1797768370009, "Alpine_Morning.jpg", "General"),
            Triple(R.drawable.img_decoy_coffee_1797768369646, "Desk_Notes.jpg", "Documents")
        )
        samples.forEach { (resId, title, album) ->
            val bitmap = BitmapFactory.decodeResource(context.resources, resId) ?: return@forEach
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, baos)
            bitmap.recycle()
            val plain = baos.toByteArray()
            val size = plain.size.toLong()
            val file = cryptoVaultManager.encryptAndStore(
                namespace = VaultMode.DECOY.namespace,
                plainBytes = plain,
                keyVersion = keyVersion
            )
            dao.insertMedia(
                VaultMediaEntity(
                    title = title,
                    album = album,
                    encryptedFilePath = file.absolutePath,
                    namespace = VaultMode.DECOY.namespace,
                    mimeType = "image/jpeg",
                    isVideo = false,
                    sizeBytes = size,
                    keyVersion = keyVersion,
                    isBundledSample = true
                )
            )
        }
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
        if (dao.countPairedDevices() > 0) return@withContext
        val localState = securityPreferences.state.value
        val thisDeviceId = localState.deviceId.ifBlank { "dev_local_primary" }
        dao.upsertPairedDevice(
            PairedDeviceEntity(
                deviceId = thisDeviceId,
                deviceName = "This Device",
                modelName = "${localState.deviceDisplayName} (Android ${Build.VERSION.RELEASE})",
                isOnline = true,
                consentGranted = true,
                keyVersion = localState.keyVersion
            )
        )
        // Seed opt-in companion gallery thumbnails scoped strictly to each device namespace
        val now = System.currentTimeMillis()
        dao.insertCompanionMedia(
            CompanionMediaEntity(
                deviceId = thisDeviceId,
                title = "IMG_2026_1042.jpg",
                folderName = "Camera",
                sizeBytes = 312_400L,
                isLockedInVault = false,
                isHiddenFromGallery = false,
                sampleResKey = "alpine",
                updatedAtMs = now
            )
        )
        dao.insertCompanionMedia(
            CompanionMediaEntity(
                deviceId = thisDeviceId,
                title = "Passport_Scan.jpg",
                folderName = "Documents",
                sizeBytes = 248_900L,
                isLockedInVault = false,
                isHiddenFromGallery = false,
                sampleResKey = "coffee",
                updatedAtMs = now - 5000
            )
        )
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
                    isOnline = true,
                    consentGranted = true,
                    keyVersion = 1
                )
                val dao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
                dao.upsertPairedDevice(device)
                // Seed opt-in gallery preview items belonging strictly to this new device namespace
                val now = System.currentTimeMillis()
                dao.insertCompanionMedia(
                    CompanionMediaEntity(
                        deviceId = id,
                        title = "${cleanName.replace(" ", "_")}_01.jpg",
                        folderName = "Camera",
                        sizeBytes = 420_100L,
                        isLockedInVault = false,
                        sampleResKey = "alpine",
                        updatedAtMs = now
                    )
                )
                dao.insertCompanionMedia(
                    CompanionMediaEntity(
                        deviceId = id,
                        title = "${cleanName.replace(" ", "_")}_02.jpg",
                        folderName = "Documents",
                        sizeBytes = 195_300L,
                        isLockedInVault = false,
                        sampleResKey = "coffee",
                        updatedAtMs = now - 2000
                    )
                )
                device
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

    // --- WorkManager Auto-Sync, Persistent Master Backup & Relay Helpers ---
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
            val backupFile = cryptoVaultManager.createEncryptedBackupCopy(
                sourceFilePath = media.encryptedFilePath,
                sourceNamespace = media.namespace,
                backupNamespace = masterBackupNamespace(deviceId),
                keyVersion = keyVersion
            )
            val thumbBytes = cryptoVaultManager.createBoundedThumbnailJpeg(
                filePath = media.encryptedFilePath,
                expectedNamespace = media.namespace,
                isVideo = media.isVideo,
                maxDimensionPx = 256,
                maxBytes = 65_536
            )
            val thumbFilePath = if (thumbBytes != null) {
                cryptoVaultManager.encryptAndStore(
                    namespace = masterThumbNamespace(deviceId),
                    plainBytes = thumbBytes.copyOf(),
                    keyVersion = keyVersion
                ).absolutePath
            } else {
                ""
            }

            val now = System.currentTimeMillis()
            val companionDao = databaseSwitcher.calcHistoryDatabase.calcHistoryDao()
            val existing = companionDao.findCompanionBySyncId(deviceId, media.remoteSyncId)
            if (existing != null) {
                companionDao.refreshSyncedCompanionMedia(
                    id = existing.id,
                    title = media.title,
                    folderName = media.album,
                    mimeType = media.mimeType,
                    isVideo = media.isVideo,
                    sizeBytes = media.sizeBytes,
                    encryptedBackupPath = backupFile.absolutePath,
                    thumbnailPreviewPath = thumbFilePath,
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
                        syncState = "SYNCED",
                        encryptedBackupPath = backupFile.absolutePath,
                        thumbnailPreviewPath = thumbFilePath
                    )
                )
            }

            primaryDao.updateSyncStatus(media.id, "SYNCED", now)
            primaryDao.insertAuditLog(
                AuditLogEntity(
                    eventType = "AUTO_SYNC",
                    summary = "Backed up encrypted '${media.title}' to Master Vault & staged thumbnail"
                )
            )

            // Push metadata + bounded thumbnail preview through WebSocket Relay
            vaultRelayClient?.publishMetadataFrame(
                commandType = RelayCommandType.PUSH_ENCRYPTED_COPY_METADATA,
                deviceId = deviceId,
                remoteSyncId = media.remoteSyncId,
                title = media.title,
                isVideo = media.isVideo,
                thumbnailBytes = thumbBytes,
                deletedLocally = false
            )

            // Opportunistic Firestore push when signed in
            runCatching {
                if (Firebase.auth.currentUser != null) {
                    val thumbB64 = thumbBytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) }.orEmpty()
                    FirestoreMasterVaultRepository(context).lockRemoteItemIntoDeviceNamespace(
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
                }
            }
            Unit
        }
    }

    private suspend fun handleLocalDeletionOrRestore(
        remoteSyncId: String,
        deleted: Boolean,
        eventTimeMs: Long = System.currentTimeMillis()
    ) {
        if (!deleted) return
        // Apply immediately in local central repository and enqueue WorkManager job for remote/relay sync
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
                vaultRelayClient?.publishMetadataFrame(
                    commandType = RelayCommandType.MARK_DELETED_LOCALLY,
                    deviceId = deviceId,
                    remoteSyncId = remoteSyncId,
                    title = existing.title,
                    isVideo = existing.isVideo,
                    thumbnailBytes = null,
                    deletedLocally = true
                )
                runCatching {
                    if (Firebase.auth.currentUser != null) {
                        FirestoreMasterVaultRepository(context).markItemDeletedLocally(
                            deviceId = deviceId,
                            remoteSyncId = remoteSyncId,
                            deletedAtMs = deletedAtMs
                        )
                    }
                }
            } else {
                // Cascade delete explicitly opted-in by Master settings
                if (existing.encryptedBackupPath.isNotBlank()) {
                    cryptoVaultManager.secureDelete(existing.encryptedBackupPath)
                }
                if (existing.thumbnailPreviewPath.isNotBlank()) {
                    cryptoVaultManager.secureDelete(existing.thumbnailPreviewPath)
                }
                companionDao.deleteCompanionMedia(existing.id, deviceId)
            }
            Unit
        }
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
