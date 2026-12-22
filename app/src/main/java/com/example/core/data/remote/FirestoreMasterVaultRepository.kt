package com.example.core.data.remote

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * Firebase Firestore implementation of [RemoteVaultSyncRepository].
 * Uses strictly the named database ID from `R.string.firestore_database_id`,
 * server timestamps, partial updates, and fail-fast auth checks.
 */
class FirestoreMasterVaultRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : RemoteVaultSyncRepository {

    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing cloud sync.")
    }

    override fun observeDevices(userId: String): Flow<List<DeviceRecord>> {
        val path = "users/$userId/devices"
        return db.collection("users").document(userId).collection("devices")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    DeviceRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logIfActive(error, userId, OperationType.LIST, path)
                throw error
            }
    }

    override fun observeDeviceVaultItems(userId: String, deviceId: String): Flow<List<RemoteVaultItem>> {
        val path = "users/$userId/devices/$deviceId/vault_items"
        return db.collection("users").document(userId)
            .collection("devices").document(deviceId)
            .collection("vault_items")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    RemoteVaultItem::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logIfActive(error, userId, OperationType.LIST, path)
                throw error
            }
    }

    override fun observeGalleryRequests(userId: String, deviceId: String): Flow<List<GalleryRequest>> {
        val path = "users/$userId/devices/$deviceId/gallery_requests"
        return db.collection("users").document(userId)
            .collection("devices").document(deviceId)
            .collection("gallery_requests")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    GalleryRequest::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logIfActive(error, userId, OperationType.LIST, path)
                throw error
            }
    }

    override suspend fun registerDevice(
        deviceId: String,
        displayName: String,
        platformInfo: String,
        consentGranted: Boolean,
        removePublicCopyDefault: Boolean,
        keyVersion: Long
    ): Result<Unit> {
        var docPath = "users/unauthenticated/devices/$deviceId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeId(deviceId)
            val docRef = db.collection("users").document(uid)
                .collection("devices").document(safeId)
            docPath = docRef.path
            val cleanDisplayName = displayName.trim().take(80).ifBlank { "Android Device" }
            val cleanPlatform = platformInfo.trim().take(60).ifBlank { "Android" }
            val cleanKeyVersion = keyVersion.coerceIn(1L, 10000L)
            val existingSnapshot = docRef.get().await()
            if (existingSnapshot.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to cleanDisplayName,
                        "platformInfo" to cleanPlatform,
                        "consentGranted" to consentGranted,
                        "removePublicCopyDefault" to removePublicCopyDefault,
                        "keyVersion" to cleanKeyVersion,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "deviceId" to safeId,
                    "displayName" to cleanDisplayName,
                    "platformInfo" to cleanPlatform,
                    "consentGranted" to consentGranted,
                    "removePublicCopyDefault" to removePublicCopyDefault,
                    "keyVersion" to cleanKeyVersion,
                    "vaultCount" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun updateDeviceConsent(
        deviceId: String,
        consentGranted: Boolean,
        removePublicCopyDefault: Boolean,
        keyVersion: Long,
        vaultCount: Long
    ): Result<Unit> {
        var docPath = "users/unauthenticated/devices/$deviceId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeId(deviceId)
            val docRef = db.collection("users").document(uid)
                .collection("devices").document(safeId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "consentGranted" to consentGranted,
                    "removePublicCopyDefault" to removePublicCopyDefault,
                    "keyVersion" to keyVersion.coerceIn(1L, 10000L),
                    "vaultCount" to vaultCount.coerceIn(0L, 100000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun lockRemoteItemIntoDeviceNamespace(
        deviceId: String,
        title: String,
        mimeType: String,
        sizeBytes: Long,
        keyVersion: Long,
        sourceType: String,
        removedFromPublicGallery: Boolean,
        remoteSyncId: String,
        isVideo: Boolean,
        thumbnailBase64Preview: String
    ): Result<Unit> {
        var docPath = "users/unauthenticated/devices/$deviceId/vault_items"
        return try {
            val uid = requireUserId()
            val safeDeviceId = sanitizeId(deviceId)
            val collectionRef = db.collection("users").document(uid)
                .collection("devices").document(safeDeviceId)
                .collection("vault_items")
            val docRef = if (remoteSyncId.isNotBlank()) {
                collectionRef.document(sanitizeId(remoteSyncId))
            } else {
                collectionRef.document()
            }
            docPath = docRef.path
            val cleanTitle = title.trim().take(120).ifBlank { "encrypted_item.jpg" }
            val cleanMime = mimeType.trim().take(64).ifBlank { "image/jpeg" }
            val cleanKeyVersion = keyVersion.coerceIn(1L, 10000L)
            val cleanThumb = thumbnailBase64Preview.take(90_000)
            val normalizedSource = if (sourceType == "LOCAL_LOCK") "LOCAL_LOCK" else "REMOTE_SCOPED_LOCK"

            val parentDeviceRef = db.collection("users").document(uid)
                .collection("devices").document(safeDeviceId)
            if (!parentDeviceRef.get().await().exists()) {
                parentDeviceRef.set(
                    mapOf(
                        "userId" to uid,
                        "deviceId" to safeDeviceId,
                        "displayName" to "Android Device",
                        "platformInfo" to "Android ${android.os.Build.VERSION.RELEASE}",
                        "consentGranted" to true,
                        "removePublicCopyDefault" to true,
                        "keyVersion" to cleanKeyVersion,
                        "vaultCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val updatePayload = mapOf(
                    "title" to cleanTitle,
                    "keyVersion" to cleanKeyVersion,
                    "removedFromPublicGallery" to removedFromPublicGallery,
                    "syncStatus" to "SYNCED",
                    "thumbnailBase64Preview" to cleanThumb,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updatePayload).await()
            } else {
                val payload = mapOf<String, Any?>(
                    "userId" to uid,
                    "deviceId" to safeDeviceId,
                    "remoteSyncId" to remoteSyncId.ifBlank { docRef.id },
                    "title" to cleanTitle,
                    "mimeType" to cleanMime,
                    "isVideo" to isVideo,
                    "sizeBytes" to sizeBytes.coerceIn(0L, 524288000L),
                    "cipherAlgo" to "AES-256-GCM",
                    "keyVersion" to cleanKeyVersion,
                    "folderNamespace" to "vault_remote/$safeDeviceId",
                    "folderName" to "Camera",
                    "sourceType" to normalizedSource,
                    "removedFromPublicGallery" to removedFromPublicGallery,
                    "deletedLocally" to false,
                    "syncStatus" to "SYNCED",
                    "thumbnailBase64Preview" to cleanThumb,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                docRef.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun markItemDeletedLocally(
        deviceId: String,
        remoteSyncId: String,
        deletedAtMs: Long
    ): Result<Unit> {
        var docPath = "users/unauthenticated/devices/$deviceId/vault_items/$remoteSyncId"
        return try {
            val uid = requireUserId()
            val safeDeviceId = sanitizeId(deviceId)
            val safeSyncId = sanitizeId(remoteSyncId)
            val docRef = db.collection("users").document(uid)
                .collection("devices").document(safeDeviceId)
                .collection("vault_items").document(safeSyncId)
            docPath = docRef.path
            // Persistent Storage (No Cascade Deletion): update status flag instead of deleting document
            docRef.update(
                mapOf(
                    "deletedLocally" to true,
                    "deletedLocallyAtMs" to deletedAtMs,
                    "syncStatus" to "DELETED_LOCALLY",
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun createGalleryRequest(
        targetDeviceId: String,
        requestLabel: String,
        removePublicCopy: Boolean
    ): Result<Unit> {
        var docPath = "users/unauthenticated/devices/$targetDeviceId/gallery_requests"
        return try {
            val uid = requireUserId()
            val safeDeviceId = sanitizeId(targetDeviceId)
            val docRef = db.collection("users").document(uid)
                .collection("devices").document(safeDeviceId)
                .collection("gallery_requests").document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "targetDeviceId" to safeDeviceId,
                "requestLabel" to requestLabel.trim().take(120).ifBlank { "Gallery thumbnail review" },
                "status" to "PENDING",
                "removePublicCopy" to removePublicCopy,
                "selectedCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun resolveGalleryRequest(
        targetDeviceId: String,
        requestId: String,
        newStatus: String,
        selectedCount: Long,
        removePublicCopy: Boolean
    ): Result<Unit> {
        var docPath = "users/unauthenticated/devices/$targetDeviceId/gallery_requests/$requestId"
        return try {
            val uid = requireUserId()
            val safeDeviceId = sanitizeId(targetDeviceId)
            val safeReqId = sanitizeId(requestId)
            val docRef = db.collection("users").document(uid)
                .collection("devices").document(safeDeviceId)
                .collection("gallery_requests").document(safeReqId)
            docPath = docRef.path
            val allowedStatus = when (newStatus) {
                "APPROVED", "LOCKED", "DECLINED" -> newStatus
                else -> "PENDING"
            }
            docRef.update(
                mapOf(
                    "status" to allowedStatus,
                    "selectedCount" to selectedCount.coerceIn(0L, 500L),
                    "removePublicCopy" to removePublicCopy,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    override fun observeRubiVaultEntries(userId: String): Flow<List<RubiVaultSyncRecord>> {
        val path = COLLECTION_RUBIVAULT
        return db.collection(COLLECTION_RUBIVAULT)
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    RubiVaultSyncRecord::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            .catch { error ->
                logIfActive(error, userId, OperationType.LIST, path)
                throw error
            }
    }

    override suspend fun syncRubiVaultAnchor(
        deviceId: String,
        cloudfireValue: String,
        vaultCount: Long,
        syncStatus: String
    ): Result<RubiVaultSyncRecord?> {
        var docPath = "$COLLECTION_RUBIVAULT/$MANUAL_CONSOLE_SEED_DOC_ID"
        return try {
            val uid = requireUserId()
            val safeDeviceId = sanitizeId(deviceId)
            val cleanCloudfire = cloudfireValue.trim().take(2000).ifBlank { "ONLINE_READY" }
            val cleanStatus = syncStatus.trim().take(32).ifBlank { "SYNCED" }
            val cleanCount = vaultCount.coerceIn(0L, 100000L)

            // 1. Read user's manual Cloud Firestore Console anchor document (`RubiVault/8Y1vaQViNmH2hOqg3pUx`) if accessible
            val seedRef = db.collection(COLLECTION_RUBIVAULT).document(MANUAL_CONSOLE_SEED_DOC_ID)
            val seedSnap = runCatching { seedRef.get().await() }.getOrNull()
            val existingSeedRecord = seedSnap?.takeIf { it.exists() }?.let { snap ->
                val rawCloudfire = snap.getString("Cloudfire").orEmpty()
                RubiVaultSyncRecord(
                    id = snap.id,
                    userId = snap.getString("userId").orEmpty(),
                    deviceId = snap.getString("deviceId").orEmpty(),
                    cloudfire = rawCloudfire,
                    remoteSyncId = snap.getString("remoteSyncId").orEmpty(),
                    mediaTitle = snap.getString("mediaTitle").orEmpty(),
                    folderName = snap.getString("folderName") ?: "General",
                    syncStatus = snap.getString("syncStatus") ?: "SYNCED",
                    vaultCount = (snap.get("vaultCount") as? Number)?.toLong() ?: 0L,
                    createdAt = snap.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                    updatedAt = snap.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                )
            }

            // If the manual console doc is owned by this user (or unowned and claimable by owner email), update its sync status while preserving user text
            if (seedSnap != null && seedSnap.exists()) {
                val seedUserId = seedSnap.getString("userId")
                val ownerEmail = auth.currentUser?.email.orEmpty()
                val canSyncManualAnchor = seedUserId == uid ||
                    (seedUserId == null && ownerEmail.equals(PRIMARY_OWNER_EMAIL, ignoreCase = true))
                if (canSyncManualAnchor) {
                    val existingCreatedAt = seedSnap.getTimestamp("createdAt")
                    val mergedCloudfire = existingSeedRecord?.cloudfire?.takeIf { it.isNotBlank() } ?: cleanCloudfire
                    val updatePayload = hashMapOf<String, Any>(
                        "userId" to uid,
                        "deviceId" to safeDeviceId,
                        "Cloudfire" to mergedCloudfire,
                        "syncStatus" to cleanStatus,
                        "vaultCount" to cleanCount,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    updatePayload["createdAt"] = existingCreatedAt ?: FieldValue.serverTimestamp()
                    runCatching { seedRef.update(updatePayload).await() }
                }
            }

            // 2. Always maintain a strict per-user, per-device RubiVault document using exact `Cloudfire` field
            val deviceAnchorId = sanitizeId("device_$safeDeviceId")
            val deviceDocRef = db.collection(COLLECTION_RUBIVAULT).document(deviceAnchorId)
            docPath = deviceDocRef.path
            val existingDeviceAnchor = deviceDocRef.get().await()
            if (existingDeviceAnchor.exists()) {
                val existingCreatedAt = existingDeviceAnchor.getTimestamp("createdAt")
                val updatePayload = hashMapOf<String, Any>(
                    "userId" to uid,
                    "deviceId" to safeDeviceId,
                    "Cloudfire" to cleanCloudfire,
                    "syncStatus" to cleanStatus,
                    "vaultCount" to cleanCount,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                updatePayload["createdAt"] = existingCreatedAt ?: FieldValue.serverTimestamp()
                deviceDocRef.update(updatePayload).await()
            } else {
                deviceDocRef.set(
                    mapOf(
                        "userId" to uid,
                        "deviceId" to safeDeviceId,
                        "Cloudfire" to cleanCloudfire,
                        "syncStatus" to cleanStatus,
                        "vaultCount" to cleanCount,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(existingSeedRecord)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    override suspend fun pushRubiVaultMediaEntry(
        deviceId: String,
        remoteSyncId: String,
        mediaTitle: String,
        folderName: String,
        cloudfirePayload: String,
        syncStatus: String
    ): Result<Unit> {
        var docPath = COLLECTION_RUBIVAULT
        return try {
            val uid = requireUserId()
            val safeDeviceId = sanitizeId(deviceId)
            val safeSyncId = sanitizeId(remoteSyncId.ifBlank { "media_item" })
            val docId = sanitizeId("item_${safeDeviceId}_$safeSyncId")
            val docRef = db.collection(COLLECTION_RUBIVAULT).document(docId)
            docPath = docRef.path

            val cleanTitle = mediaTitle.trim().take(120).ifBlank { "encrypted_item.jpg" }
            val cleanFolder = folderName.trim().take(64).ifBlank { "General" }
            val cleanCloudfire = cloudfirePayload.trim().take(2000).ifBlank { "$syncStatus | $cleanTitle" }
            val cleanStatus = syncStatus.trim().take(32).ifBlank { "SYNCED" }

            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                val existingCreatedAt = existingSnap.getTimestamp("createdAt")
                val updatePayload = hashMapOf<String, Any>(
                    "userId" to uid,
                    "deviceId" to safeDeviceId,
                    "remoteSyncId" to safeSyncId,
                    "mediaTitle" to cleanTitle,
                    "folderName" to cleanFolder,
                    "Cloudfire" to cleanCloudfire,
                    "syncStatus" to cleanStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                updatePayload["createdAt"] = existingCreatedAt ?: FieldValue.serverTimestamp()
                docRef.update(updatePayload).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "deviceId" to safeDeviceId,
                        "remoteSyncId" to safeSyncId,
                        "mediaTitle" to cleanTitle,
                        "folderName" to cleanFolder,
                        "Cloudfire" to cleanCloudfire,
                        "syncStatus" to cleanStatus,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    private fun sanitizeId(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128)
        require(cleaned.isNotBlank()) { "Identifier must not be blank" }
        return cleaned
    }

    private fun logIfActive(error: Throwable, userId: String, op: OperationType, path: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        if (auth.currentUser?.uid == userId) {
            handleFirestoreError(firestoreError ?: error, op, path)
        }
    }

    companion object {
        const val COLLECTION_RUBIVAULT = "RubiVault"
        const val MANUAL_CONSOLE_SEED_DOC_ID = "8Y1vaQViNmH2hOqg3pUx"
        private const val PRIMARY_OWNER_EMAIL = "ajaywx07@gmail.com"
    }
}
