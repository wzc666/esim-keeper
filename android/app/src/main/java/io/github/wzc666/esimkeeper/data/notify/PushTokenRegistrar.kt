package io.github.wzc666.esimkeeper.data.notify

import io.github.wzc666.esimkeeper.data.DeviceIdProvider
import io.github.wzc666.esimkeeper.data.sync.SyncClient
import io.github.wzc666.esimkeeper.data.sync.SyncPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** FCM token 上报（服务端 cron 直接推送；轮询仍保留为兜底） */
@Singleton
class PushTokenRegistrar @Inject constructor(
    private val client: SyncClient,
    private val prefs: SyncPrefs,
    private val deviceIds: DeviceIdProvider,
) {
    suspend fun register(token: String): Boolean = withContext(Dispatchers.IO) {
        if (token.isBlank() || !prefs.config().ready) return@withContext false
        val now = System.currentTimeMillis()
        if (!prefs.pushTokenStale(token, now)) return@withContext true
        client.registerFcmToken(deviceIds.id, token)
        prefs.pushToken = token
        prefs.pushTokenAt = now
        true
    }
}
