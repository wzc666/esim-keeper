package io.github.wzc666.esimkeeper.data.notify

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.EntryPointAccessors

/**
 * FCM 入口（data-only 消息）：进程被系统拉起数秒 → 发通知 → 回收。
 * 文案/渠道/深链完全复用 AppNotifier，与轮询路径一致。
 */
class PushService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        if (!PushAvailability.isAvailable(this)) return
        PushTokenWorker.enqueue(this, token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val body = data["body"] ?: return
        val note = AppNotification(
            id = data["id"] ?: message.messageId ?: return,
            cardId = data["cardId"],
            kind = data["kind"] ?: "REMINDER",
            title = data["title"] ?: "eSIM 管家 · 保号提醒",
            body = body,
            daysLeft = data["daysLeft"]?.toIntOrNull(),
            createdAt = message.sentTime,
        )
        EntryPointAccessors
            .fromApplication(applicationContext, NotifyEntryPoint::class.java)
            .notifier()
            .show(note)
        // 深链目标卡若尚未同步，后台补一次（失败由下轮轮询兜底）
        PushSyncWorker.enqueue(this)
    }
}
