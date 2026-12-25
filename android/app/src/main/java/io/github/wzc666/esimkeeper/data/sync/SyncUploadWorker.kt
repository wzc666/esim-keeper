package io.github.wzc666.esimkeeper.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** 本地写入后的防抖上行同步（WorkManager 唯一任务 + 联网约束，进程退出也最终执行）。 */
class SyncUploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val entry = EntryPointAccessors.fromApplication(applicationContext, SyncUploadEntryPoint::class.java)
        val prefs = entry.syncPrefs()
        if (!prefs.config().ready) return Result.success()
        return try {
            entry.syncRepository().sync()
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val decision = SyncRetryPolicy.decide(e)
            prefs.lastResult = if (e is SyncException && e.code == 0) decision.reason else decision.statusText
            when (decision.action) {
                SyncFailureAction.RETRY -> Result.retry()
                SyncFailureAction.STOP -> Result.failure()
            }
        }
    }

    companion object {
        const val UNIQUE_NAME = "local-write-sync"
        const val DEBOUNCE_MS = 3_000L

        fun enqueue(ctx: Context) {
            val request = OneTimeWorkRequestBuilder<SyncUploadWorker>()
                .setInitialDelay(DEBOUNCE_MS, TimeUnit.MILLISECONDS)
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

@EntryPoint
@InstallIn(SingletonComponent::class)
interface SyncUploadEntryPoint {
    fun syncPrefs(): SyncPrefs
    fun syncRepository(): SyncRepository
}
