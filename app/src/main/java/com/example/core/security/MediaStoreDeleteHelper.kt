package com.example.core.security

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface DeleteOriginalsResult {
    data class DeletedDirectly(val count: Int) : DeleteOriginalsResult
    data class RequiresUserConsent(
        val intentSender: IntentSender,
        val pendingCount: Int,
        val alreadyDeletedCount: Int
    ) : DeleteOriginalsResult
    data class SandboxedReadOnly(val message: String) : DeleteOriginalsResult
}

/**
 * Handles zero-permission Scoped Storage deletion of original Gallery / Google Photos
 * items after they have been safely copied and AES-256-GCM encrypted into CalcVault.
 *
 * - Android 11+ (API 30+): Resolves MediaStore URIs (including via MediaStore.getMediaUri
 *   for SAF MediaDocumentsProvider / compatible Picker URIs) and launches a single batch
 *   MediaStore.createDeleteRequest() IntentSender confirmation.
 * - Android 10 (API 29): Attempts resolver.delete() and surfaces RecoverableSecurityException.
 * - Android 7-9 (API 24-28): Deletes via DocumentsContract / ContentResolver.
 */
object MediaStoreDeleteHelper {

    suspend fun deleteOriginalsAfterEncrypt(
        context: Context,
        sourceUris: List<Uri>
    ): DeleteOriginalsResult = withContext(Dispatchers.IO) {
        if (sourceUris.isEmpty()) {
            return@withContext DeleteOriginalsResult.DeletedDirectly(0)
        }

        val resolver = context.contentResolver
        var directDeleted = 0
        val mediaStoreUris = mutableListOf<Uri>()

        for (uri in sourceUris) {
            // 1. Resolve canonical MediaStore URI on API 29+ when possible
            val resolvedMediaUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                resolveMediaStoreUri(context, uri)
            } else {
                if (uri.authority == MediaStore.AUTHORITY) uri else null
            }

            if (resolvedMediaUri != null) {
                mediaStoreUris.add(resolvedMediaUri)
                continue
            }

            // 2. Fallback: Document URI with direct FLAG_SUPPORTS_DELETE support
            if (DocumentsContract.isDocumentUri(context, uri)) {
                val deletedDoc = runCatching {
                    DocumentsContract.deleteDocument(resolver, uri)
                }.getOrDefault(false)
                if (deletedDoc) {
                    directDeleted++
                    continue
                }
            }

            // 3. Fallback: try direct resolver delete (succeeds on API 24-28 or owned URIs)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                val rows = runCatching { resolver.delete(uri, null, null) }.getOrDefault(0)
                if (rows > 0) directDeleted++
            }
        }

        // Batch MediaStore.createDeleteRequest on Android 11+ (API 30+)
        if (mediaStoreUris.isNotEmpty()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val pendingIntent: PendingIntent? = runCatching {
                    MediaStore.createDeleteRequest(resolver, mediaStoreUris)
                }.getOrNull()
                if (pendingIntent != null) {
                    return@withContext DeleteOriginalsResult.RequiresUserConsent(
                        intentSender = pendingIntent.intentSender,
                        pendingCount = mediaStoreUris.size,
                        alreadyDeletedCount = directDeleted
                    )
                }
            } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                for (mediaUri in mediaStoreUris) {
                    try {
                        val rows = resolver.delete(mediaUri, null, null)
                        if (rows > 0) directDeleted++
                    } catch (recoverable: RecoverableSecurityException) {
                        return@withContext DeleteOriginalsResult.RequiresUserConsent(
                            intentSender = recoverable.userAction.actionIntent.intentSender,
                            pendingCount = 1,
                            alreadyDeletedCount = directDeleted
                        )
                    } catch (_: Exception) {
                        // Ignore non-deletable cloud URIs
                    }
                }
            } else {
                for (mediaUri in mediaStoreUris) {
                    val rows = runCatching { resolver.delete(mediaUri, null, null) }.getOrDefault(0)
                    if (rows > 0) directDeleted++
                }
            }
        }

        if (directDeleted > 0) {
            DeleteOriginalsResult.DeletedDirectly(directDeleted)
        } else {
            DeleteOriginalsResult.SandboxedReadOnly(
                "Encrypted in CalcVault. Use 'Gallery (Auto-Delete)' source to delete read-only Photo Picker or cloud originals."
            )
        }
    }

    private fun resolveMediaStoreUri(context: Context, uri: Uri): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val str = uri.toString()
        if (uri.authority == MediaStore.AUTHORITY && !str.contains("/picker/")) {
            return uri
        }
        return runCatching {
            val mapped = MediaStore.getMediaUri(context, uri)
            if (mapped != null && !mapped.toString().contains("/picker/")) mapped else null
        }.getOrNull()
    }
}
