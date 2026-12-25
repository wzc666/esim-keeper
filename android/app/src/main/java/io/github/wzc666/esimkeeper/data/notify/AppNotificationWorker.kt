package io.github.wzc666.esimkeeper.data.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/** 后台轮询云端通知（2 小时兜底；FCM 是实时通道，Doze 下可能顺延） */
class AppNotificationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        EntryPointAccessors
            .fromApplication(applicationContext, NotifyEntryPoint::class.java)
            .checker()
            .poll()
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

/** 不引 hilt-work：Worker/Service 内按需取依赖，避免改 WorkManager 初始化链路 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface NotifyEntryPoint {
    fun checker(): NotificationChecker
    fun notifier(): AppNotifier
    fun registrar(): PushTokenRegistrar
    fun sync(): io.github.wzc666.esimkeeper.data.sync.SyncRepository
}
