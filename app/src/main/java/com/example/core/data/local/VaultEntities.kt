package com.example.core.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "vault_media")
data class VaultMediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val album: String = "General",
    val encryptedFilePath: String,
    val namespace: String,
    val mimeType: String = "image/jpeg",
    val isVideo: Boolean = false,
    val sizeBytes: Long = 0L,
    val keyVersion: Int = 1,
    val addedAtMs: Long = System.currentTimeMillis(),
    val trashedAtMs: Long? = null,
    val isBundledSample: Boolean = false,
    val remoteSyncId: String = UUID.randomUUID().toString(),
    val syncStatus: String = "PENDING", // PENDING, SYNCING, SYNCED, DELETED_LOCALLY, SKIPPED
    val lastSyncedAtMs: Long? = null
) {
    val isImageFile: Boolean
        get() = !isVideo && mimeType.startsWith("image/", ignoreCase = true)

    val isDocumentFile: Boolean
        get() = !isVideo && !mimeType.startsWith("image/", ignoreCase = true) &&
            !mimeType.startsWith("video/", ignoreCase = true)

    val fileExtensionLabel: String
        get() {
            val ext = title.substringAfterLast('.', "").uppercase()
            return if (ext.isNotBlank() && ext.length <= 5) ext else "FILE"
        }
}

@Entity(tableName = "vault_folders")
data class VaultFolderEntity(
    @PrimaryKey val name: String,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "hidden_notes")
data class HiddenNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val eventType: String,
    val summary: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "calc_history")
data class CalcHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val expression: String,
    val result: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "intruder_logs")
data class IntruderLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val maskedAttempt: String,
    val timestampMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "paired_devices")
data class PairedDeviceEntity(
    @PrimaryKey val deviceId: String,
    val deviceName: String,
    val modelName: String,
    val isOnline: Boolean = true,
    val lastSyncMs: Long = System.currentTimeMillis(),
    val consentGranted: Boolean = true,
    val keyVersion: Int = 1,
    val pendingRetryCount: Int = 0,
    val connectionStatus: String = "ONLINE", // ONLINE, RECONNECTING, OFFLINE
    val lastAttemptSyncMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "companion_media")
data class CompanionMediaEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val title: String,
    val folderName: String = "Camera",
    val mimeType: String = "image/jpeg",
    val isVideo: Boolean = false,
    val sizeBytes: Long = 0L,
    val isLockedInVault: Boolean = false,
    val isHiddenFromGallery: Boolean = false,
    val sampleResKey: String = "alpine",
    val updatedAtMs: Long = System.currentTimeMillis(),
    val remoteSyncId: String = "",
    val deletedLocally: Boolean = false,
    val deletedLocallyAtMs: Long? = null,
    val syncState: String = "SYNCED", // SYNCED, RETRY_QUEUED, DELETED_LOCALLY, DELETE_RETRY_QUEUED
    val encryptedBackupPath: String = "",
    val thumbnailPreviewPath: String = "",
    val retryCount: Int = 0,
    val lastSyncError: String = ""
)
