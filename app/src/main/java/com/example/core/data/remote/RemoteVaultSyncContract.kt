package com.example.core.data.remote

import kotlinx.coroutines.flow.Flow

/**
 * Clean TLS-backed multi-device vault sync contract for the opt-in Master Console.
 * Enforces per-device namespace isolation (`vault_remote/<deviceId>`), persistent
 * no-cascade retention tracking (`deletedLocally`), explicit consent flags, and
 * versioned key rotation metadata.
 */
interface RemoteVaultSyncRepository {
    fun observeDevices(userId: String): Flow<List<DeviceRecord>>
    fun observeDeviceVaultItems(userId: String, deviceId: String): Flow<List<RemoteVaultItem>>
    fun observeGalleryRequests(userId: String, deviceId: String): Flow<List<GalleryRequest>>

    suspend fun registerDevice(
        deviceId: String,
        displayName: String,
        platformInfo: String,
        consentGranted: Boolean,
        removePublicCopyDefault: Boolean,
        keyVersion: Long
    ): Result<Unit>

    suspend fun updateDeviceConsent(
        deviceId: String,
        consentGranted: Boolean,
        removePublicCopyDefault: Boolean,
        keyVersion: Long,
        vaultCount: Long
    ): Result<Unit>

    suspend fun lockRemoteItemIntoDeviceNamespace(
        deviceId: String,
        title: String,
        mimeType: String,
        sizeBytes: Long,
        keyVersion: Long,
        sourceType: String,
        removedFromPublicGallery: Boolean,
        remoteSyncId: String = "",
        isVideo: Boolean = false,
        thumbnailBase64Preview: String = ""
    ): Result<Unit>

    suspend fun markItemDeletedLocally(
        deviceId: String,
        remoteSyncId: String,
        deletedAtMs: Long
    ): Result<Unit>

    suspend fun createGalleryRequest(
        targetDeviceId: String,
        requestLabel: String,
        removePublicCopy: Boolean
    ): Result<Unit>

    suspend fun resolveGalleryRequest(
        targetDeviceId: String,
        requestId: String,
        newStatus: String,
        selectedCount: Long,
        removePublicCopy: Boolean
    ): Result<Unit>

    fun observeRubiVaultEntries(userId: String): Flow<List<RubiVaultSyncRecord>>

    suspend fun syncRubiVaultAnchor(
        deviceId: String,
        cloudfireValue: String,
        vaultCount: Long,
        syncStatus: String = "SYNCED"
    ): Result<RubiVaultSyncRecord?>

    suspend fun pushRubiVaultMediaEntry(
        deviceId: String,
        remoteSyncId: String,
        mediaTitle: String,
        folderName: String,
        cloudfirePayload: String,
        syncStatus: String
    ): Result<Unit>
}
