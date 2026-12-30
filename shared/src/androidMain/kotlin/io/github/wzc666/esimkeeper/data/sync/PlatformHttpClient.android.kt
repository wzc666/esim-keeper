package io.github.wzc666.esimkeeper.data.sync

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig

/**
 * 与旧 OkHttp 语义一致：连接 10 秒、读/写空闲 20 秒，不设总请求时限。
 * 旧 OkHttp 只配置 connectTimeout(10s) 与 readTimeout(20s)，没有 callTimeout；
 * 慢网络下较大的 /pull 只要持续有数据就不能因总时限失败。
 */
data class SyncHttpTimeouts(
    val connectTimeoutMillis: Long = 10_000,
    val socketTimeoutMillis: Long = 20_000,
    val requestTimeoutMillis: Long = HttpTimeoutConfig.INFINITE_TIMEOUT_MS,
) {
    /** 用于单元测试按比例缩短时限（无限总时限保持无限）。 */
    fun scaledBy(factor: Double): SyncHttpTimeouts {
        require(factor > 0)
        return copy(
            connectTimeoutMillis = scale(connectTimeoutMillis, factor),
            socketTimeoutMillis = scale(socketTimeoutMillis, factor),
            requestTimeoutMillis = scale(requestTimeoutMillis, factor),
        )
    }

    private fun scale(value: Long, factor: Double): Long =
        if (value == HttpTimeoutConfig.INFINITE_TIMEOUT_MS) value
        else maxOf(1L, (value * factor).toLong())
}

/** Android 侧 Ktor 引擎：OkHttp 遵守系统明文流量策略（release 不允许明文 HTTP）。 */
fun createPlatformHttpClient(timeouts: SyncHttpTimeouts = SyncHttpTimeouts()): HttpClient = HttpClient(OkHttp) {
    install(HttpTimeout) {
        connectTimeoutMillis = timeouts.connectTimeoutMillis
        requestTimeoutMillis = timeouts.requestTimeoutMillis
        socketTimeoutMillis = timeouts.socketTimeoutMillis
    }
}
