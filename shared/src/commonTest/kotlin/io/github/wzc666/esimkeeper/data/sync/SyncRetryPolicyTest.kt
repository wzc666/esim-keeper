package io.github.wzc666.esimkeeper.data.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.io.IOException

private class ConnectException(message: String) : IOException(message)
private class SocketTimeoutException(message: String) : IOException(message)

class SyncRetryPolicyTest {

    @Test
    fun temporaryHttpErrors_retry() {
        listOf(408, 429, 500, 502, 503, 504).forEach { code ->
            val d = SyncRetryPolicy.decide(SyncException("pull $code", code))
            assertEquals(SyncFailureAction.RETRY, d.action, "HTTP $code")
            assertTrue(d.statusText.contains("稍后重试"))
        }
    }

    @Test
    fun permanentHttpErrors_stop() {
        listOf(400, 401, 403, 404, 409, 422).forEach { code ->
            val d = SyncRetryPolicy.decide(SyncException("pull $code", code))
            assertEquals(SyncFailureAction.STOP, d.action, "HTTP $code")
            assertTrue(d.statusText.contains("已停止重试"))
        }
    }

    @Test
    fun unconfigured_stops() {
        val d = SyncRetryPolicy.decide(SyncException("未配置 Token 或地址", 0))
        assertEquals(SyncFailureAction.STOP, d.action)
    }

    @Test
    fun networkAndTimeout_retry() {
        listOf(IOException("reset"), ConnectException("refused"), SocketTimeoutException("timeout")).forEach { e ->
            val d = SyncRetryPolicy.decide(e)
            assertEquals(SyncFailureAction.RETRY, d.action, e::class.simpleName ?: "")
            assertTrue(d.statusText.contains("稍后重试"))
        }
    }

    @Test
    fun unknownFailure_stops() {
        val d = SyncRetryPolicy.decide(IllegalStateException("bug"))
        assertEquals(SyncFailureAction.STOP, d.action)
    }

    @Test
    fun invalidTokenConfigError_stopsWithExactReason() {
        val msg = "Token 含无效字符，请用英文键盘重新输入"
        val d = SyncRetryPolicy.decide(SyncException(msg, 0))
        assertEquals(SyncFailureAction.STOP, d.action)
        assertEquals(msg, d.reason)
        assertEquals("同步失败：$msg · 已停止重试", d.statusText)
    }

    @Test
    fun invalidUrlConfigError_stopsWithExactReason() {
        val d = SyncRetryPolicy.decide(SyncException("服务地址格式不正确", 0))
        assertEquals(SyncFailureAction.STOP, d.action)
        assertEquals("服务地址格式不正确", d.reason)
    }

    @Test
    fun statusText_neverLeaksTokenOrExceptionMessage() {
        val http = SyncRetryPolicy.decide(SyncException("pull 401 Bearer supersecret-token", 401))
        val io = SyncRetryPolicy.decide(IOException("connect Authorization: Bearer supersecret-token"))
        listOf(http.statusText, io.statusText, http.reason, io.reason).forEach { text ->
            assertFalse(text.contains("supersecret-token"), text)
            assertFalse(text.contains("Bearer"), text)
        }
    }
}
