package io.github.wzc666.esimkeeper.data.sync

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** 同步配置持久化（单用户：Token + 地址） */
@Singleton
class SyncPrefs @Inject constructor(
    @ApplicationContext private val ctx: Context,
) {
    companion object {
        private const val FILE = "sync"
        /** Token 单独存放：该文件在 res/xml 的备份规则中被排除，不进系统备份/换机迁移 */
        private const val SECRET_FILE = "sync_secret"
        /** 默认不内置任何服务地址：未填写时离线功能照常，不发任何网络请求 */
        const val DEFAULT_BASE_URL = ""
        /** FCM token 未变化时的重报间隔 */
        const val PUSH_TOKEN_REFRESH_MS = 24 * 3600_000L
    }

    private val prefs by lazy { ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE) }

    private val secrets by lazy {
        ctx.getSharedPreferences(SECRET_FILE, Context.MODE_PRIVATE).also(::migrateLegacyToken)
    }

    /** 旧版本把 Token 存在 [FILE]：先确认写入新文件，再从旧文件删除，避免中途失败丢 Token */
    private fun migrateLegacyToken(target: SharedPreferences) {
        val legacy = prefs.getString("token", null) ?: return
        if (target.contains("token") || target.edit().putString("token", legacy).commit()) {
            prefs.edit().remove("token").apply()
        }
    }

    fun config(): SyncConfig = SyncConfig(
        baseUrl = prefs.getString("baseUrl", DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL,
        token = secrets.getString("token", "") ?: "",
    )

    fun save(baseUrl: String, token: String) {
        // 换了服务端或 Token：旧的 FCM 上报记录作废，下次向新服务端重新注册
        if (config() != SyncConfig(baseUrl.trim(), token.trim())) pushToken = ""
        secrets.edit().putString("token", token.trim()).apply()
        prefs.edit().putString("baseUrl", baseUrl.trim()).apply()
    }

    /** 连接测试状态展示 */
    var lastResult: String
        get() = prefs.getString("lastResult", "") ?: ""
        set(value) { prefs.edit().putString("lastResult", value).apply() }

    /**
     * 已消费的通知水位（服务端 createdAt）。
     * -1 = 尚未建立基线：首轮只取服务端时间，避免新装补发 30 天历史。
     */
    var notifyWatermark: Long
        get() = prefs.getLong("notifyWatermark", -1L)
        set(value) { prefs.edit().putLong("notifyWatermark", value).apply() }

    /** 上次全量同步时间（通知轮询不再每次都全量同步） */
    var lastSyncAt: Long
        get() = prefs.getLong("lastSyncAt", 0L)
        set(value) { prefs.edit().putLong("lastSyncAt", value).apply() }

    /** 旧版本归档/软删/撤销未推进 updatedAt 的一次性回填标记 */
    var tombstoneBackfillDone: Boolean
        get() = prefs.getBoolean("tombstoneBackfillDone", false)
        set(value) { prefs.edit().putBoolean("tombstoneBackfillDone", value).apply() }

    /** 已上报的 FCM token（相同且未过期则不再重复上报，见 [pushTokenAt]） */
    var pushToken: String
        get() = prefs.getString("pushToken", "") ?: ""
        set(value) { prefs.edit().putString("pushToken", value).apply() }

    /** 上次成功上报 FCM token 的时间：服务端可能已清理该 token，需定期重报 */
    var pushTokenAt: Long
        get() = prefs.getLong("pushTokenAt", 0L)
        set(value) { prefs.edit().putLong("pushTokenAt", value).apply() }

    /** 该 token 是否需要（重新）上报；系统时间被回拨时也重报 */
    fun pushTokenStale(token: String, now: Long): Boolean =
        pushToken != token || now - pushTokenAt !in 0 until PUSH_TOKEN_REFRESH_MS
}
