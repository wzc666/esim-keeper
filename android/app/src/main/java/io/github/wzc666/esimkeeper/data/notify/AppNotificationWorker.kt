package io.github.wzc666.esimkeeper.data.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.wzc666.esimkeeper.EsimApp

/** 后台轮询云端通知（2 小时兜底；FCM 是实时通道，Doze 下可能顺延） */
class AppNotificationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        (applicationContext as EsimApp).container.notificationChecker.poll()
        Result.success()
    } catch (_: Exception) {
        // 网络/服务端抖动：有限重试，之后交给下个周期
        if (runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        const val UNIQUE_NAME = "app-notifications"
        /** 云端 cron 每天 3 次；FCM 实时到达，WorkManager 仅作 2 小时兜底 */
        const val INTERVAL_MINUTES = 120L
    }
}
