package com.example.core.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class DeviceRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceId: String = "",
    val displayName: String = "",
    val platformInfo: String = "",
    val consentGranted: Boolean = false,
    val removePublicCopyDefault: Boolean = false,
    val keyVersion: Long = 1L,
    val vaultCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RemoteVaultItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceId: String = "",
    val title: String = "",
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
    val cipherAlgo: String = "AES-256-GCM",
    val keyVersion: Long = 1L,
    val folderNamespace: String = "",
    val sourceType: String = "REMOTE_SCOPED_LOCK",
    val removedFromPublicGallery: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GalleryRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val targetDeviceId: String = "",
    val requestLabel: String = "",
    val status: String = "PENDING",
    val removePublicCopy: Boolean = false,
    val selectedCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
