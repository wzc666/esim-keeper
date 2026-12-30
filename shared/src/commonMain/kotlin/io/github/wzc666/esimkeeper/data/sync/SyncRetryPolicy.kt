package io.github.wzc666.esimkeeper.data.sync

import kotlinx.io.IOException

enum class SyncFailureAction { RETRY, STOP }

data class SyncFailureDecision(
    val action: SyncFailureAction,
    /** 脱敏后的失败原因（不含异常消息，避免带出请求头/Token） */
    val reason: String,
) {
    val statusText: String
        get() = "同步失败：$reason · " +
            if (action == SyncFailureAction.RETRY) "稍后重试" else "已停止重试"
}

/** 同步失败分类：临时错误持续重试（指数退避由 WorkManager 提供）；无意义的重试直接停止。 */
object SyncRetryPolicy {

    fun decide(error: Throwable): SyncFailureDecision =
        SyncFailureDecision(actionOf(error), reasonOf(error))

    fun actionOf(error: Throwable): SyncFailureAction = when (error) {
        is SyncException -> when {
            error.code == 408 || error.code == 429 || error.code >= 500 -> SyncFailureAction.RETRY
            error.code in 400..499 -> SyncFailureAction.STOP
            error.code == 0 -> SyncFailureAction.STOP // 配置缺失/请求未发出
            else -> SyncFailureAction.RETRY
        }
        is IOException -> SyncFailureAction.RETRY // 网络异常、连接/读取超时
        else -> SyncFailureAction.STOP
    }

    fun reasonOf(error: Throwable): String = when (error) {
        is SyncException -> if (error.code > 0) "HTTP ${error.code}" else {
            error.message?.takeIf { it.isNotBlank() } ?: "同步配置无效"
        }
        is IOException -> "网络异常（${error::class.simpleName ?: ""}）"
        else -> "未知错误（${error::class.simpleName ?: ""}）"
    }
}
