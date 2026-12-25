package io.github.wzc666.esimkeeper.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.wzc666.esimkeeper.data.DeviceIdProvider
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncConnectionTest {

    private lateinit var ctx: Context
    private lateinit var db: EsimDatabase
    private lateinit var prefs: SyncPrefs
    private lateinit var client: FakeSyncClient
    private lateinit var repo: SyncRepository

    private class FakeSyncClient(configProvider: () -> SyncConfig) : SyncClient(configProvider) {
        var healthCalls = 0
        var pullCalls = 0
        var pushCalls = 0
        var lastPullSince: Long? = null
        var healthError: Throwable? = null
        var pullError: Throwable? = null

        override fun health(): HealthInfo {
            healthCalls++
            healthError?.let { throw it }
            return HealthInfo(ok = true, serverTime = "2026-12-23T10:00:00Z", db = "ok")
        }

        override fun pull(since: Long): PullResult {
            pullCalls++
            lastPullSince = since
            pullError?.let { throw it }
            return PullResult(JsonArray(emptyList()), since)
        }

        override fun push(records: JsonObject): Int {
            pushCalls++
            return 0
        }
    }

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, EsimDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SyncPrefs(ctx)
        prefs.save("https://example.test", "valid-token")
        prefs.lastResult = "旧状态"
        prefs.notifyWatermark = 111L
        prefs.lastSyncAt = 222L
        client = FakeSyncClient { prefs.config() }
        repo = SyncRepository(db, client, prefs, DeviceIdProvider(ctx))
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun success_healthThenAuthProbe_returnsServerTime_andHasNoSideEffects() = runBlocking {
        db.cardDao().upsert(CardEntity(id = "c1", name = "卡", updatedAt = 1))
        val msg = repo.testConnection()
        assertEquals("连接正常 · 服务器时间 2026-12-23T10:00:00Z", msg)
        assertEquals(1, client.healthCalls)
        assertEquals(1, client.pullCalls)
        assertTrue("应使用很大的 since 只读探测", (client.lastPullSince ?: 0) > 1_000_000_000_000L)
        assertEquals(0, client.pushCalls)
        assertEquals("旧状态", prefs.lastResult)
        assertEquals(111L, prefs.notifyWatermark)
        assertEquals(222L, prefs.lastSyncAt)
        assertEquals(1, db.cardDao().allForSync().size)
    }

    @Test
    fun unauthorized401_returnsTokenIncorrect() = runBlocking {
        client.pullError = SyncException("pull 401", 401)
        assertEquals("服务器可访问，但 Token 不正确", repo.testConnection())
    }

    @Test
    fun forbidden403_returnsTokenIncorrect() = runBlocking {
        client.pullError = SyncException("pull 403", 403)
        assertEquals("服务器可访问，但 Token 不正确", repo.testConnection())
    }

    @Test
    fun server500_returnsHttpStatus() = runBlocking {
        client.pullError = SyncException("pull 500", 500)
        assertEquals("连接失败：HTTP 500", repo.testConnection())
    }

    @Test
    fun health500_returnsHttpStatus() = runBlocking {
        client.healthError = SyncException("health 500", 500)
        assertEquals("连接失败：HTTP 500", repo.testConnection())
    }

    @Test
    fun networkError_isDistinguishableFromHttp() = runBlocking {
        client.healthError = IOException("timeout")
        assertEquals("连接失败：网络异常（IOException）", repo.testConnection())
        client.healthError = null
        client.pullError = IOException("reset")
        assertEquals("连接失败：网络异常（IOException）", repo.testConnection())
    }

    @Test
    fun missingToken_reportsNotConfigured_withoutAnyRequest() = runBlocking {
        prefs.save("https://example.test", "")
        val msg = repo.testConnection()
        assertTrue(msg.contains("未配置 Token"))
        assertFalse(msg.contains("连接正常"))
        assertEquals(0, client.healthCalls)
        assertEquals(0, client.pullCalls)
    }

    @Test
    fun missingBaseUrl_reportsMessage_withoutAnyRequest() = runBlocking {
        prefs.save("", "valid-token")
        val msg = repo.testConnection()
        assertEquals(SyncValidation.BASE_URL_MISSING, msg)
        assertEquals(0, client.healthCalls)
        assertEquals(0, client.pullCalls)
        val e = runCatching { repo.sync() }.exceptionOrNull()
        assertTrue(e is SyncException)
        assertEquals(SyncValidation.BASE_URL_MISSING, e!!.message)
        assertEquals(0, client.healthCalls)
        assertEquals(0, client.pullCalls)
        assertEquals(0, client.pushCalls)
    }

    @Test
    fun invalidTokenChars_reportsMessage_withoutAnyRequest() = runBlocking {
        prefs.save("https://example.test", "abc中文")
        val msg = repo.testConnection()
        assertEquals("Token 含无效字符，请用英文键盘重新输入", msg)
        assertFalse(msg.contains("abc中文"))
        assertEquals(0, client.healthCalls)
        assertEquals(0, client.pullCalls)
    }

    @Test
    fun invalidUrl_reportsMessage_withoutAnyRequest() = runBlocking {
        prefs.save("not a url", "valid-token")
        val msg = repo.testConnection()
        assertEquals("服务地址格式不正确", msg)
        assertEquals(0, client.healthCalls)
        assertEquals(0, client.pullCalls)
    }

    @Test
    fun sync_withInvalidToken_throwsConfigError_andSendsNoRequest() = runBlocking {
        prefs.save("https://example.test", "abc中文")
        val e = runCatching { repo.sync() }.exceptionOrNull()
        assertTrue(e is SyncException)
        assertEquals(0, (e as SyncException).code)
        assertEquals("Token 含无效字符，请用英文键盘重新输入", e.message)
        assertEquals(0, client.healthCalls)
        assertEquals(0, client.pullCalls)
        assertEquals(0, client.pushCalls)
    }

    @Test
    fun sync_withInvalidUrl_throwsConfigError() = runBlocking {
        prefs.save("ftp://example.test", "valid-token")
        val e = runCatching { repo.sync() }.exceptionOrNull()
        assertTrue(e is SyncException)
        assertEquals("服务地址格式不正确", (e as SyncException).message)
        assertEquals(0, client.pullCalls)
    }

    @Test
    fun syncErrorMessage_configErrorsAreExact_andNeverContainToken() {
        assertEquals(
            "Token 含无效字符，请用英文键盘重新输入",
            SyncRepository.syncErrorMessage(SyncException("Token 含无效字符，请用英文键盘重新输入", 0)),
        )
        assertEquals("同步失败：HTTP 401", SyncRepository.syncErrorMessage(SyncException("pull 401", 401)))
        assertEquals("同步失败：网络异常（IOException）", SyncRepository.syncErrorMessage(IOException("x")))
        val leak = SyncRepository.syncErrorMessage(SyncException("pull 401 Bearer secret-token", 401))
        assertFalse(leak.contains("secret-token"))
    }
}
