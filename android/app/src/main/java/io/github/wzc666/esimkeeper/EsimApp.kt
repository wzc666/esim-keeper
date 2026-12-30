package io.github.wzc666.esimkeeper

import android.app.Application

/**
 * 到期提醒生成源在云端（TG + 邮件 + app_notifications）；
 * 端内 WorkManager 轮询在 MainActivity 启动时登记（见 MainActivity.scheduleNotificationPolling）。
 */
class EsimApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
