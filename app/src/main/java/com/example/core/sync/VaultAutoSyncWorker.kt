package com.example.core.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.RubiVaultApp

/**
 * WorkManager background worker that encrypts & pushes newly locked Primary Vault items
 * (and their compact thumbnail previews + metadata) to the central Master repository,
 * propagates `Deleted Locally` status flags without cascading remote deletions,
 * and drains the offline retry queue when connectivity resumes.
 */
class VaultAutoSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? RubiVaultApp ?: return Result.failure()
        val container = app.container
        val action = inputData.getString(KEY_ACTION) ?: return Result.failure()

        return when (action) {
            ACTION_SYNC_LOCKED_MEDIA -> {
                val mediaId = inputData.getLong(KEY_MEDIA_ID, -1L)
                if (mediaId <= 0L) return Result.failure()
                val outcome = container.vaultRepository.performAutoSyncForMedia(mediaId)
                if (outcome.isSuccess) Result.success() else Result.retry()
            }

            ACTION_MARK_DELETED_LOCALLY -> {
                val remoteSyncId = inputData.getString(KEY_REMOTE_SYNC_ID).orEmpty()
                val deletedAtMs = inputData.getLong(KEY_DELETED_AT_MS, System.currentTimeMillis())
                if (remoteSyncId.isBlank()) return Result.failure()
                val outcome = container.vaultRepository.applyLocalDeletionTracking(remoteSyncId, deletedAtMs)
                if (outcome.isSuccess) Result.success() else Result.retry()
            }

            ACTION_FLUSH_RETRY_QUEUE -> {
                val outcome = container.vaultRepository.flushOfflineRetryQueue()
                if (outcome.isSuccess) Result.success() else Result.retry()
            }

            else -> Result.failure()
        }
    }

    companion object {
        const val KEY_ACTION = "sync_action"
        const val KEY_MEDIA_ID = "media_id"
        const val KEY_REMOTE_SYNC_ID = "remote_sync_id"
        const val KEY_DELETED_AT_MS = "deleted_at_ms"

        const val ACTION_SYNC_LOCKED_MEDIA = "ACTION_SYNC_LOCKED_MEDIA"
        const val ACTION_MARK_DELETED_LOCALLY = "ACTION_MARK_DELETED_LOCALLY"
        const val ACTION_FLUSH_RETRY_QUEUE = "ACTION_FLUSH_RETRY_QUEUE"
    }
}
