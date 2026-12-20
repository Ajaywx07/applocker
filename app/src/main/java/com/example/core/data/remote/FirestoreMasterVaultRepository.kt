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
            val payload = mapOf(
                "userId" to uid,
                "deviceId" to safeId,
                "displayName" to displayName.trim().take(80).ifBlank { "Android Device" },
                "platformInfo" to platformInfo.trim().take(60).ifBlank { "Android" },
                "consentGranted" to consentGranted,
                "removePublicCopyDefault" to removePublicCopyDefault,
                "keyVersion" to keyVersion.coerceIn(1L, 10000L),
                "vaultCount" to 0L,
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
            val normalizedSource = if (sourceType == "LOCAL_LOCK") "LOCAL_LOCK" else "REMOTE_SCOPED_LOCK"
            val payload = mapOf(
                "userId" to uid,
                "deviceId" to safeDeviceId,
                "remoteSyncId" to remoteSyncId.ifBlank { docRef.id },
                "title" to title.trim().take(120).ifBlank { "encrypted_item.jpg" },
                "mimeType" to mimeType.trim().take(64).ifBlank { "image/jpeg" },
                "isVideo" to isVideo,
                "sizeBytes" to sizeBytes.coerceIn(0L, 524288000L),
                "cipherAlgo" to "AES-256-GCM",
                "keyVersion" to keyVersion.coerceIn(1L, 10000L),
                "folderNamespace" to "vault_remote/$safeDeviceId",
                "sourceType" to normalizedSource,
                "removedFromPublicGallery" to removedFromPublicGallery,
                "deletedLocally" to false,
                "deletedLocallyAtMs" to null,
                "syncStatus" to "SYNCED",
                "thumbnailBase64Preview" to thumbnailBase64Preview.take(90_000),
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
}
