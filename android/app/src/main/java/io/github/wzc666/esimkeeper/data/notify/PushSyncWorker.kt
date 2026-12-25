package io.github.wzc666.esimkeeper.data.notify

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.android.EntryPointAccessors

/** 收到 FCM 后补一次同步，保证通知点击的卡片已在本地（随后被 WorkManager 回收） */
class PushSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        EntryPointAccessors
            .fromApplication(applicationContext, NotifyEntryPoint::class.java)
            .sync()
            .sync()
        Result.success()
    } catch (_: Exception) {
        if (runAttemptCount < 2) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "push-sync"

        fun enqueue(ctx: Context) {
            val request = OneTimeWorkRequestBuilder<PushSyncWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
