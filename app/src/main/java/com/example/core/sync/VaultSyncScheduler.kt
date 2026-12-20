package com.example.core.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * Schedules reliable WorkManager background jobs when photos/videos are locked locally
 * or when local deletions occur and need to be tracked in the Master repository without
 * cascading deletes.
 */
object VaultSyncScheduler {
    const val TAG_AUTO_SYNC = "calcvault_auto_sync"
    const val TAG_DELETION_SYNC = "calcvault_deletion_sync"

    fun buildMediaSyncRequest(mediaId: Long, remoteSyncId: String): OneTimeWorkRequest {
        val data = Data.Builder()
            .putString(VaultAutoSyncWorker.KEY_ACTION, VaultAutoSyncWorker.ACTION_SYNC_LOCKED_MEDIA)
            .putLong(VaultAutoSyncWorker.KEY_MEDIA_ID, mediaId)
            .putString(VaultAutoSyncWorker.KEY_REMOTE_SYNC_ID, remoteSyncId)
            .build()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()

        return OneTimeWorkRequestBuilder<VaultAutoSyncWorker>()
            .setInputData(data)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(TAG_AUTO_SYNC)
            .build()
    }

    fun buildDeletionTrackingRequest(remoteSyncId: String, deletedAtMs: Long): OneTimeWorkRequest {
        val data = Data.Builder()
            .putString(VaultAutoSyncWorker.KEY_ACTION, VaultAutoSyncWorker.ACTION_MARK_DELETED_LOCALLY)
            .putString(VaultAutoSyncWorker.KEY_REMOTE_SYNC_ID, remoteSyncId)
            .putLong(VaultAutoSyncWorker.KEY_DELETED_AT_MS, deletedAtMs)
            .build()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.NOT_REQUIRED)
            .build()

        return OneTimeWorkRequestBuilder<VaultAutoSyncWorker>()
            .setInputData(data)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(TAG_DELETION_SYNC)
            .build()
    }

    fun enqueueMediaSync(context: Context, mediaId: Long, remoteSyncId: String) {
        val request = buildMediaSyncRequest(mediaId, remoteSyncId)
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "sync_media_$remoteSyncId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    fun enqueueLocalDeletionTracking(context: Context, remoteSyncId: String, deletedAtMs: Long) {
        val request = buildDeletionTrackingRequest(remoteSyncId, deletedAtMs)
        runCatching {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "delete_track_$remoteSyncId",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
