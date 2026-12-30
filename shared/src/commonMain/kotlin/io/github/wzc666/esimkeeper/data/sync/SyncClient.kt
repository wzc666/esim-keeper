package io.github.wzc666.esimkeeper.data.sync

import io.github.wzc666.esimkeeper.data.notify.NotificationFeed
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

data class HealthInfo(val ok: Boolean, val serverTime: String, val db: String)
data class PullResult(val records: JsonArray, val maxUpdatedAt: Long)

class SyncException(message: String, val code: Int = 0) : Exception(message)

/**
 * Ktor 实现的极薄 HTTP 客户端：与 Worker 的 /health /pull /push /notifications /fcm-token 对接。
 * 失败抛 [SyncException]；由调用方决定重试时机。
 */
open class SyncClient(
    private val configProvider: () -> SyncConfig,
    private val http: HttpClient? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun request(
        path: String,
        method: HttpMethod = HttpMethod.Get,
        body: String? = null,
        auth: Boolean = true,
    ): HttpResponse {
        val cfg = configProvider()
        cfg.problem?.let { throw SyncException(it.message, 0) }
        val client = http ?: throw SyncException("网络客户端未初始化", 0)
        return client.request(cfg.baseUrl.trim().trimEnd('/') + path) {
            this.method = method
            if (auth) header("Authorization", "Bearer ${cfg.token.trim()}")
            if (body != null) {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        }
    }

    open suspend fun health(): HealthInfo {
        // /health 无需鉴权，但配置仍需合法
        val cfg = configProvider()
        cfg.problem?.let { throw SyncException(it.message, 0) }
        val resp = request("/health", auth = false)
        if (!resp.status.isSuccess()) throw SyncException("health ${resp.status.value}", resp.status.value)
        val o = json.parseToJsonElement(resp.bodyAsText()).jsonObject
        return HealthInfo(
            ok = o["ok"]?.jsonPrimitive?.content == "true",
            serverTime = o["serverTime"]?.jsonPrimitive?.content ?: "",
            db = o["db"]?.jsonPrimitive?.content ?: "",
        )
    }

    open suspend fun pull(since: Long): PullResult {
        val resp = request("/pull?since=$since")
        if (!resp.status.isSuccess()) throw SyncException("pull ${resp.status.value}", resp.status.value)
        val o = json.parseToJsonElement(resp.bodyAsText()).jsonObject
        return PullResult(
            records = o["records"]?.jsonArray ?: JsonArray(emptyList()),
            maxUpdatedAt = o["maxUpdatedAt"]?.jsonPrimitive?.long ?: since,
        )
    }

    open suspend fun push(records: JsonObject): Int {
        val resp = request("/push", method = HttpMethod.Post, body = records.toString())
        if (!resp.status.isSuccess()) throw SyncException("push ${resp.status.value}", resp.status.value)
        val o = json.parseToJsonElement(resp.bodyAsText()).jsonObject
        return o["pushed"]?.jsonPrimitive?.long?.toInt() ?: 0
    }

    /**
     * 通知栏 feed（与 TG 同一批提醒）。
     * since=null 只取服务端时间建立首轮水位，不补发历史。
     */
    open suspend fun notifications(since: Long?): NotificationFeed {
        val query = since?.let { "?since=$it" } ?: ""
        val resp = request("/notifications$query")
        if (!resp.status.isSuccess()) {
            throw SyncException("notifications ${resp.status.value}", resp.status.value)
        }
        return json.decodeFromString(NotificationFeed.serializer(), resp.bodyAsText())
    }

    /** 上报 FCM token（服务端 cron 直接推送，轮询兜底） */
    suspend fun registerFcmToken(deviceId: String, token: String) {
        val body = buildJsonObject {
            put("deviceId", deviceId)
            put("token", token)
        }.toString()
        val resp = request("/fcm-token", method = HttpMethod.Post, body = body)
        if (!resp.status.isSuccess()) throw SyncException("fcm-token ${resp.status.value}", resp.status.value)
    }
}
