package io.github.wzc666.esimkeeper.data.sync

import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class PlatformHttpClientTest {

    @Test(timeout = 10_000)
    fun streamingResponseLongerThanScaled20sSucceedsWhileDataKeepsArriving() = runBlocking {
        val body = """{"ok":true,"serverTime":"2026-12-23T10:00:00Z","db":"bound"}"""
        val bytes = body.toByteArray(Charsets.UTF_8)
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val serverThread = thread(start = true, isDaemon = true, name = "slow-body-server") {
            try {
                server.accept().use { socket ->
                    val reader = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val out = socket.getOutputStream()
                    out.write(
                        (
                            "HTTP/1.1 200 OK\r\n" +
                                "Content-Type: application/json\r\n" +
                                "Content-Length: ${bytes.size}\r\n" +
                                "Connection: close\r\n\r\n"
                            ).toByteArray(Charsets.ISO_8859_1),
                    )
                    out.flush()
                    for (b in bytes) {
                        Thread.sleep(10)
                        out.write(b.toInt())
                        out.flush()
                    }
                }
            } catch (_: Exception) {
                // 客户端超时或测试结束关闭连接
            }
        }
        val timeouts = SyncHttpTimeouts().scaledBy(0.01)
        assertEquals(HttpTimeoutConfig.INFINITE_TIMEOUT_MS, timeouts.requestTimeoutMillis)
        assertEquals(200L, timeouts.socketTimeoutMillis)
        val client = createPlatformHttpClient(timeouts)
        try {
            val text = withTimeout(5_000) {
                client.get("http://127.0.0.1:${server.localPort}/health").bodyAsText()
            }
            assertEquals(body, text)
        } finally {
            client.close()
            server.close()
            serverThread.join(1_000)
        }
    }
}
