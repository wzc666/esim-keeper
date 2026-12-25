package io.github.wzc666.esimkeeper.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.wzc666.esimkeeper.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncPrefsTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun freshInstall_defaultsToEmptyBaseUrl_andIsNotReady() {
        val prefs = SyncPrefs(ctx)
        assertEquals("", SyncPrefs.DEFAULT_BASE_URL)
        assertEquals("", prefs.config().baseUrl)
        assertFalse(prefs.config().ready)
    }

    @Test
    fun existingUserWithSavedUrl_upgradeKeepsAddressAndToken() {
        // 模拟旧版本已保存过的用户配置（升级后读取同一 SharedPreferences）
        ctx.getSharedPreferences("sync", Context.MODE_PRIVATE).edit()
            .putString("baseUrl", "https://saved.example.test")
            .putString("token", "valid-token")
            .commit()
        val prefs = SyncPrefs(ctx)
        val cfg = prefs.config()
        assertEquals("https://saved.example.test", cfg.baseUrl)
        assertEquals("valid-token", cfg.token)
        assertTrue(cfg.ready)
        assertTrue(cfg.problem == null)
    }

    @Test
    fun legacyToken_isMovedOutOfBackedUpFile() {
        val legacy = ctx.getSharedPreferences("sync", Context.MODE_PRIVATE)
        legacy.edit().putString("token", "valid-token").commit()
        assertEquals("valid-token", SyncPrefs(ctx).config().token)
        assertFalse(legacy.contains("token"))
        assertEquals("valid-token", SyncPrefs(ctx).config().token)
    }

    @Test
    fun save_neverWritesTokenToBackedUpFile() {
        SyncPrefs(ctx).save("https://saved.example.test", "valid-token")
        val backedUp = ctx.getSharedPreferences("sync", Context.MODE_PRIVATE)
        assertFalse(backedUp.contains("token"))
        assertEquals("valid-token", SyncPrefs(ctx).config().token)
    }

    /** 备份规则里的文件名必须与 SyncPrefs 实际使用的一致，否则排除会静默失效 */
    @Test
    fun backupRules_excludeSecretFile() {
        fun excluded(resId: Int): List<String> {
            val parser = ctx.resources.getXml(resId)
            val paths = mutableListOf<String>()
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "exclude") {
                    assertEquals("sharedpref", parser.getAttributeValue(null, "domain"))
                    paths += parser.getAttributeValue(null, "path")
                }
            }
            return paths
        }
        assertEquals(listOf("sync_secret.xml"), excluded(R.xml.backup_rules))
        assertEquals(listOf("sync_secret.xml", "sync_secret.xml"), excluded(R.xml.data_extraction_rules))
    }

    @Test
    fun savingBlankBaseUrl_clearsAddress_andStopsNetworkUse() {
        val prefs = SyncPrefs(ctx)
        prefs.save("https://saved.example.test", "valid-token")
        prefs.save("   ", "valid-token")
        assertEquals("", prefs.config().baseUrl)
        assertFalse(prefs.config().ready)
    }

    @Test
    fun pushToken_isReportedAgainAfterServerOrTokenChange() {
        val prefs = SyncPrefs(ctx)
        prefs.save("https://a.example.test", "valid-token")
        prefs.pushToken = "fcm"
        prefs.save(" https://a.example.test ", "valid-token")
        assertEquals("fcm", prefs.pushToken)
        prefs.save("https://b.example.test", "valid-token")
        assertEquals("", prefs.pushToken)
        prefs.pushToken = "fcm"
        prefs.save("https://b.example.test", "other-token")
        assertEquals("", prefs.pushToken)
    }

    @Test
    fun pushToken_goesStaleAfterRefreshInterval() {
        val prefs = SyncPrefs(ctx)
        val at = 1_000_000L
        prefs.pushToken = "fcm"
        prefs.pushTokenAt = at
        assertFalse(prefs.pushTokenStale("fcm", at + 1))
        assertTrue(prefs.pushTokenStale("other", at + 1))
        assertTrue(prefs.pushTokenStale("fcm", at + SyncPrefs.PUSH_TOKEN_REFRESH_MS))
        assertTrue(prefs.pushTokenStale("fcm", at - 1))
    }

    @Test
    fun missingBaseUrlWithValidToken_reportsExplicitMessage() {
        val cfg = SyncConfig("", "valid-token")
        assertFalse(cfg.ready)
        val problem = cfg.problem
        assertNotNull(problem)
        assertEquals(SyncValidation.BASE_URL_MISSING, problem!!.message)
    }
}
