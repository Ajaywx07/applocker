package com.example.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_media WHERE trashedAtMs IS NULL ORDER BY addedAtMs DESC")
    fun observeActiveMedia(): Flow<List<VaultMediaEntity>>

    @Query("SELECT * FROM vault_media WHERE trashedAtMs IS NOT NULL ORDER BY trashedAtMs DESC")
    fun observeTrashedMedia(): Flow<List<VaultMediaEntity>>

    @Query("SELECT * FROM vault_media")
    suspend fun getAllMediaSnapshot(): List<VaultMediaEntity>

    @Query("SELECT * FROM vault_media WHERE id = :id LIMIT 1")
    suspend fun getMediaById(id: Long): VaultMediaEntity?

    @Query("SELECT * FROM vault_media WHERE remoteSyncId = :remoteSyncId LIMIT 1")
    suspend fun findMediaBySyncId(remoteSyncId: String): VaultMediaEntity?

    @Query("SELECT COUNT(*) FROM vault_media")
    suspend fun countAllMedia(): Int

    @Query("UPDATE vault_media SET syncStatus = :status, lastSyncedAtMs = :syncedAtMs WHERE id = :id")
    suspend fun updateSyncStatus(id: Long, status: String, syncedAtMs: Long?)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMedia(item: VaultMediaEntity): Long

    @Update
    suspend fun updateMedia(item: VaultMediaEntity)

    @Query("UPDATE vault_media SET album = :newFolder WHERE id IN (:ids)")
    suspend fun moveItemsToFolder(ids: List<Long>, newFolder: String)

    @Query("UPDATE vault_media SET trashedAtMs = :trashedAt WHERE id IN (:ids)")
    suspend fun setTrashedBulk(ids: List<Long>, trashedAt: Long?)

    @Query("SELECT * FROM vault_media WHERE isBundledSample = 1")
    suspend fun getBundledSamplesSnapshot(): List<VaultMediaEntity>

    @Query("DELETE FROM vault_media WHERE isBundledSample = 1")
    suspend fun deleteBundledSamples()

    @Query("DELETE FROM vault_media WHERE id = :id")
    suspend fun deleteMediaById(id: Long)

    @Query("DELETE FROM vault_media")
    suspend fun clearAllMedia()

    @Query("SELECT * FROM vault_folders ORDER BY name ASC")
    fun observeFolders(): Flow<List<VaultFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFolder(folder: VaultFolderEntity)

    @Query("DELETE FROM vault_folders WHERE name = :name")
    suspend fun deleteFolder(name: String)

    @Query("SELECT * FROM hidden_notes ORDER BY updatedAtMs DESC")
    fun observeHiddenNotes(): Flow<List<HiddenNoteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHiddenNote(note: HiddenNoteEntity)

    @Query("DELETE FROM hidden_notes WHERE id = :id")
    suspend fun deleteHiddenNote(id: Long)

    @Query("DELETE FROM hidden_notes")
    suspend fun clearHiddenNotes()

    @Query("SELECT * FROM audit_logs ORDER BY timestampMs DESC LIMIT 120")
    fun observeAuditLogs(): Flow<List<AuditLogEntity>>

    @Insert
    suspend fun insertAuditLog(log: AuditLogEntity)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAuditLogs()
}

@Dao
interface CalcHistoryDao {
    @Query("SELECT * FROM calc_history ORDER BY timestampMs DESC LIMIT 100")
    fun observeHistory(): Flow<List<CalcHistoryEntity>>

    @Insert
    suspend fun insert(entry: CalcHistoryEntity)

    @Query("DELETE FROM calc_history")
    suspend fun clearAll()

    @Query("SELECT * FROM intruder_logs ORDER BY timestampMs DESC LIMIT 50")
    fun observeIntruderLogs(): Flow<List<IntruderLogEntity>>

    @Insert
    suspend fun insertIntruderLog(log: IntruderLogEntity)

    @Query("DELETE FROM intruder_logs")
    suspend fun clearIntruderLogs()

    // Local Multi-Device Companion Registry (per-device isolated namespaces)
    @Query("SELECT * FROM paired_devices ORDER BY lastSyncMs DESC")
    fun observePairedDevices(): Flow<List<PairedDeviceEntity>>

    @Query("SELECT COUNT(*) FROM paired_devices")
    suspend fun countPairedDevices(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPairedDevice(device: PairedDeviceEntity)

    @Query("UPDATE paired_devices SET consentGranted = :granted, lastSyncMs = :syncMs WHERE deviceId = :deviceId")
    suspend fun updateDeviceConsent(deviceId: String, granted: Boolean, syncMs: Long)

    @Query("UPDATE paired_devices SET keyVersion = keyVersion + 1, lastSyncMs = :syncMs WHERE deviceId = :deviceId")
    suspend fun incrementDeviceKeyVersion(deviceId: String, syncMs: Long)

    @Query("SELECT * FROM companion_media WHERE deviceId = :deviceId ORDER BY updatedAtMs DESC")
    fun observeCompanionMediaForDevice(deviceId: String): Flow<List<CompanionMediaEntity>>

    @Query("SELECT * FROM companion_media WHERE deviceId = :deviceId ORDER BY updatedAtMs DESC")
    suspend fun getCompanionMediaForDeviceSnapshot(deviceId: String): List<CompanionMediaEntity>

    @Query("SELECT * FROM companion_media ORDER BY updatedAtMs DESC")
    fun observeAllCompanionMedia(): Flow<List<CompanionMediaEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCompanionMedia(item: CompanionMediaEntity): Long

    @Query(
        "UPDATE companion_media SET isLockedInVault = 1, isHiddenFromGallery = :hideFromGallery, " +
            "folderName = :folderName, updatedAtMs = :now WHERE id = :id AND deviceId = :deviceId"
    )
    suspend fun lockCompanionMediaInDevice(
        id: Long,
        deviceId: String,
        folderName: String,
        hideFromGallery: Boolean,
        now: Long
    )

    @Query(
        "UPDATE companion_media SET isLockedInVault = 0, isHiddenFromGallery = 0, " +
            "updatedAtMs = :now WHERE id = :id AND deviceId = :deviceId"
    )
    suspend fun unlockCompanionMediaToGallery(id: Long, deviceId: String, now: Long)

    @Query("UPDATE companion_media SET folderName = :folderName, updatedAtMs = :now WHERE id = :id AND deviceId = :deviceId")
    suspend fun moveCompanionMediaFolder(id: Long, deviceId: String, folderName: String, now: Long)

    @Query("SELECT * FROM companion_media WHERE deviceId = :deviceId AND id = :id LIMIT 1")
    suspend fun getCompanionMediaById(deviceId: String, id: Long): CompanionMediaEntity?

    @Query("SELECT * FROM companion_media WHERE deviceId = :deviceId AND remoteSyncId = :remoteSyncId LIMIT 1")
    suspend fun findCompanionBySyncId(deviceId: String, remoteSyncId: String): CompanionMediaEntity?

    @Query(
        "UPDATE companion_media SET encryptedBackupPath = :encryptedBackupPath, updatedAtMs = :now " +
            "WHERE deviceId = :deviceId AND remoteSyncId = :remoteSyncId"
    )
    suspend fun updateCompanionBackupPath(
        deviceId: String,
        remoteSyncId: String,
        encryptedBackupPath: String,
        now: Long
    )

    @Query(
        "UPDATE companion_media SET deletedLocally = 1, deletedLocallyAtMs = :deletedAtMs, " +
            "syncState = 'DELETED_LOCALLY', isHiddenFromGallery = 1, updatedAtMs = :deletedAtMs " +
            "WHERE deviceId = :deviceId AND remoteSyncId = :remoteSyncId"
    )
    suspend fun markCompanionDeletedLocally(deviceId: String, remoteSyncId: String, deletedAtMs: Long)

    @Query(
        "UPDATE companion_media SET deletedLocally = 0, deletedLocallyAtMs = NULL, " +
            "syncState = 'SYNCED', updatedAtMs = :now " +
            "WHERE deviceId = :deviceId AND remoteSyncId = :remoteSyncId"
    )
    suspend fun restoreCompanionFromDeletedLocally(deviceId: String, remoteSyncId: String, now: Long)

    @Query(
        "UPDATE companion_media SET title = :title, folderName = :folderName, mimeType = :mimeType, " +
            "isVideo = :isVideo, sizeBytes = :sizeBytes, isLockedInVault = 1, isHiddenFromGallery = 1, " +
            "deletedLocally = 0, deletedLocallyAtMs = NULL, syncState = :syncState, " +
            "encryptedBackupPath = :encryptedBackupPath, thumbnailPreviewPath = :thumbnailPreviewPath, " +
            "retryCount = :retryCount, lastSyncError = :lastSyncError, " +
            "updatedAtMs = :updatedAtMs WHERE id = :id"
    )
    suspend fun refreshSyncedCompanionMedia(
        id: Long,
        title: String,
        folderName: String,
        mimeType: String,
        isVideo: Boolean,
        sizeBytes: Long,
        encryptedBackupPath: String,
        thumbnailPreviewPath: String,
        syncState: String,
        retryCount: Int,
        lastSyncError: String,
        updatedAtMs: Long
    )

    @Query("SELECT * FROM companion_media WHERE syncState IN ('RETRY_QUEUED', 'DELETE_RETRY_QUEUED') ORDER BY updatedAtMs ASC")
    suspend fun getPendingRetryCompanionItems(): List<CompanionMediaEntity>

    @Query("UPDATE companion_media SET syncState = :syncState, retryCount = :retryCount, lastSyncError = :lastError, updatedAtMs = :now WHERE id = :id")
    suspend fun updateCompanionRetryState(id: Long, syncState: String, retryCount: Int, lastError: String, now: Long)

    @Query("UPDATE paired_devices SET isOnline = :isOnline, connectionStatus = :connectionStatus, pendingRetryCount = :pendingRetryCount, lastSyncMs = :lastSyncMs, lastAttemptSyncMs = :lastAttemptSyncMs WHERE deviceId = :deviceId")
    suspend fun updateDeviceFleetTelemetry(
        deviceId: String,
        isOnline: Boolean,
        connectionStatus: String,
        pendingRetryCount: Int,
        lastSyncMs: Long,
        lastAttemptSyncMs: Long
    )

    @Query("SELECT * FROM paired_devices WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getPairedDeviceById(deviceId: String): PairedDeviceEntity?

    @Query("DELETE FROM paired_devices WHERE deviceId = :deviceId")
    suspend fun deletePairedDeviceById(deviceId: String)

    @Query("DELETE FROM paired_devices WHERE deviceId != :localDeviceId AND isOnline = 0 AND deviceId NOT IN (SELECT DISTINCT deviceId FROM companion_media)")
    suspend fun purgeStaleEmptyOfflineDevices(localDeviceId: String): Int

    @Query("DELETE FROM companion_media WHERE id = :id AND deviceId = :deviceId")
    suspend fun deleteCompanionMedia(id: Long, deviceId: String)

    @Query("DELETE FROM companion_media WHERE deviceId = :deviceId")
    suspend fun deleteAllCompanionMediaForDevice(deviceId: String)

    @Query(
        "DELETE FROM companion_media WHERE encryptedBackupPath = '' AND thumbnailPreviewPath = '' " +
            "AND (remoteSyncId = '' OR title IN ('IMG_2026_1042.jpg', 'Passport_Scan.jpg'))"
    )
    suspend fun deleteLegacyDummyCompanionMedia(): Int
}
