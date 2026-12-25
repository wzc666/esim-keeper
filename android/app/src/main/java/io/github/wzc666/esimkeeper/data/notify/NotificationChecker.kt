package io.github.wzc666.esimkeeper.data.notify

import android.content.Context
import com.google.firebase.messaging.FirebaseMessaging
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.wzc666.esimkeeper.data.sync.SyncClient
import io.github.wzc666.esimkeeper.data.sync.SyncPrefs
import io.github.wzc666.esimkeeper.data.sync.SyncRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 通知栏同步：每 2 小时只拉一条 /notifications 增量（FCM 实时，轮询兜底）；
 * 全量同步降为「每 12 小时」或「真有新通知时」执行一次（保证深链卡片已在本地）。
 * 首次只建立水位基线，不补发历史。
 */
@Singleton
class NotificationChecker @Inject constructor(
    @ApplicationContext private val ctx: Context,
    private val sync: SyncRepository,
    private val client: SyncClient,
    private val prefs: SyncPrefs,
    private val notifier: AppNotifier,
) {
    companion object {
        private const val FULL_SYNC_INTERVAL_MS = 12 * 3600_000L
    }

    suspend fun poll(): Int = withContext(Dispatchers.IO) {
        if (!prefs.config().ready) return@withContext 0

        // 网络恢复后自动补报 token（首启失败/换网不必等下次打开 App）；
        // 未配置 Firebase（无 google-services.json）时安全跳过
        if (PushAvailability.isAvailable(ctx)) {
            runCatching {
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        if (prefs.pushTokenStale(token, System.currentTimeMillis())) PushTokenWorker.enqueue(ctx, token)
                    }
            }
        }

        val watermark = prefs.notifyWatermark
        val feed = client.notifications(if (watermark < 0) null else watermark)

        val syncStale = System.currentTimeMillis() - prefs.lastSyncAt > FULL_SYNC_INTERVAL_MS
        if (syncStale || feed.notifications.isNotEmpty()) {
            // 同步失败不阻塞通知（本地优先）；下个周期再补
            runCatching { sync.sync() }
        }

        if (watermark < 0) {
            prefs.notifyWatermark = feed.maxCreatedAt
            return@withContext 0
        }

        var posted = 0
        for (n in feed.notifications.sortedBy { it.createdAt }) {
            if (notifier.show(n)) posted++
        }
        if (feed.maxCreatedAt > watermark) prefs.notifyWatermark = feed.maxCreatedAt
        posted
    }
}
