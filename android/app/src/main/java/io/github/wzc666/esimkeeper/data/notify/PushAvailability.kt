package io.github.wzc666.esimkeeper.data.notify

import android.content.Context
import com.google.firebase.FirebaseApp

/**
 * 未放置 google-services.json 时 Firebase 不会初始化，
 * 任何 FirebaseMessaging 调用都可能抛 IllegalStateException；先检查再跳过。
 */
object PushAvailability {
    fun isAvailable(ctx: Context): Boolean =
        runCatching { FirebaseApp.getApps(ctx).isNotEmpty() }.getOrDefault(false)
}
