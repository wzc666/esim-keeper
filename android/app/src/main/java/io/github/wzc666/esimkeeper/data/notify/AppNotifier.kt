package io.github.wzc666.esimkeeper.data.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.wzc666.esimkeeper.MainActivity
import io.github.wzc666.esimkeeper.R
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 通知栏投递：服务端 cron 与 TG 同批生成，App 轮询后原样落地。
 * 每卡一个固定 tag → 同日多次提醒只更新，不堆叠。
 */
@Singleton
class AppNotifier @Inject constructor(
    @ApplicationContext private val ctx: Context,
) {
    companion object {
        const val CHANNEL_ID = "reminders"
        const val EXTRA_CARD_ID = "io.github.wzc666.esimkeeper.CARD_ID"

        /** 系统层面是否允许本应用发通知（Android 13+ 含运行时权限） */
        fun enabled(ctx: Context): Boolean {
            val runtimeOk = Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            return runtimeOk && NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        }
    }

    fun ensureChannel() {
        val mgr = ctx.getSystemService(NotificationManager::class.java)
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            mgr.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "保号提醒", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "临期卡到期提醒（与 Telegram、邮件同源）"
                },
            )
        }
    }

    /** @return true 表示已进入通知栏；未授权时静默跳过 */
    fun show(n: AppNotification): Boolean {
        if (!enabled(ctx)) return false
        ensureChannel()

        val intent = Intent(ctx, MainActivity::class.java).apply {
            n.cardId?.let { putExtra(EXTRA_CARD_ID, it) }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            ctx,
            n.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(n.title)
            .setContentText(n.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(n.body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .build()

        // tag=cardId：同卡新提醒覆盖旧提醒；草稿通知同理
        NotificationManagerCompat.from(ctx).notify(n.cardId ?: n.id, 0, notification)
        return true
    }
}
