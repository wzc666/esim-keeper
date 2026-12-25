package io.github.wzc666.esimkeeper.data.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import io.github.wzc666.esimkeeper.data.notify.NotificationFeed
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.TimeUnit

data class HealthInfo(val ok: Boolean, val serverTime: String, val db: String)
data class PullResult(val records: JsonArray, val maxUpdatedAt: Long)

/** 配置校验问题（文案固定，不含 Token 内容） */
data class SyncConfigProblem(val message: String)

object SyncValidation {
    const val TOKEN_MISSING = "未配置 Token，请填写后再试"
    const val TOKEN_INVALID = "Token 含无效字符，请用英文键盘重新输入"
    const val BASE_URL_MISSING = "未配置服务地址，请填写后再试"
    const val URL_INVALID = "服务地址格式不正确"

    /** Token 只允许可见 ASCII（0x21–0x7E，已 trim） */
    fun isTokenValid(token: String): Boolean =
        token.isNotEmpty() && token.all { it.code in 0x21..0x7E }

    fun isHttpUrl(url: String): Boolean {
        val parsed = url.trim().toHttpUrlOrNull() ?: return false
        return parsed.scheme == "http" || parsed.scheme == "https"
    }

    fun problem(baseUrl: String, token: String): SyncConfigProblem? {
        val t = token.trim()
        if (t.isEmpty()) return SyncConfigProblem(TOKEN_MISSING)
        if (!isTokenValid(t)) return SyncConfigProblem(TOKEN_INVALID)
        if (baseUrl.isBlank()) return SyncConfigProblem(BASE_URL_MISSING)
        if (!isHttpUrl(baseUrl)) return SyncConfigProblem(URL_INVALID)
        return null
    }
}

/** 同步配置（SharedPreferences 持久；Token 用户粘贴） */
data class SyncConfig(val baseUrl: String, val token: String) {
    val problem: SyncConfigProblem? get() = SyncValidation.problem(baseUrl, token)

    /** 是否已填写（Token 与地址非空）；格式合法性见 [problem] */
    val ready: Boolean get() = token.isNotBlank() && baseUrl.isNotBlank()
}

/**
 * 极薄 HTTP 客户端：三个端点，手写不引框架。
 * 失败抛 [SyncException]；由调用方决定重试时机。
 */
class SyncException(message: String, val code: Int = 0) : Exception(message)

open class SyncClient(private val configProvider: () -> SyncConfig) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    private fun request(path: String, method: String = "GET", body: String? = null): okhttp3.Response {
        val cfg = configProvider()
        cfg.problem?.let { throw SyncException(it.message, 0) }
        val req = Request.Builder()
            .url(cfg.baseUrl.trim().trimEnd('/') + path)
            .header("Authorization", "Bearer ${cfg.token.trim()}")
            .method(method, body?.toRequestBody("application/json".toMediaType()))
            .build()
        return http.newCall(req).execute()
    }

    open fun health(): HealthInfo {
        // /health 无需鉴权，但配置仍需合法
        val cfg = configProvider()
        cfg.problem?.let { throw SyncException(it.message, 0) }
        val req = Request.Builder().url(cfg.baseUrl.trim().trimEnd('/') + "/health").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw SyncException("health ${resp.code}", resp.code)
            val o = json.parseToJsonElement(resp.body!!.string()).jsonObject
            return HealthInfo(
                ok = o["ok"]?.jsonPrimitive?.content == "true",
                serverTime = o["serverTime"]?.jsonPrimitive?.content ?: "",
                db = o["db"]?.jsonPrimitive?.content ?: "",
            )
        }
    }

    open fun pull(since: Long): PullResult {
        request("/pull?since=$since").use { resp ->
            if (!resp.isSuccessful) throw SyncException("pull ${resp.code}", resp.code)
            val o = json.parseToJsonElement(resp.body!!.string()).jsonObject
            return PullResult(
                records = o["records"]?.jsonArray ?: JsonArray(emptyList()),
                maxUpdatedAt = o["maxUpdatedAt"]?.jsonPrimitive?.long ?: since,
            )
        }
    }

    open fun push(records: JsonObject): Int {
        request("/push", method = "POST", body = records.toString()).use { resp ->
            if (!resp.isSuccessful) throw SyncException("push ${resp.code}", resp.code)
            val o = json.parseToJsonElement(resp.body!!.string()).jsonObject
            return o["pushed"]?.jsonPrimitive?.long?.toInt() ?: 0
        }
    }

    /**
     * 通知栏 feed（与 TG 同一批提醒）。
     * since=null 只取服务端时间建立首轮水位，不补发历史。
     */
    open fun notifications(since: Long?): NotificationFeed {
        val query = since?.let { "?since=$it" } ?: ""
        request("/notifications$query").use { resp ->
            if (!resp.isSuccessful) throw SyncException("notifications ${resp.code}", resp.code)
            return json.decodeFromString(NotificationFeed.serializer(), resp.body!!.string())
        }
    }

    /** 上报 FCM token（服务端 cron 直接推送，轮询兜底） */
    fun registerFcmToken(deviceId: String, token: String) {
        val body = buildJsonObject {
            put("deviceId", deviceId)
            put("token", token)
        }.toString()
        request("/fcm-token", method = "POST", body = body).use { resp ->
            if (!resp.isSuccessful) throw SyncException("fcm-token ${resp.code}", resp.code)
        }
    }
}
