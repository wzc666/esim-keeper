package io.github.wzc666.esimkeeper.data.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncValidationTest {

    @Test
    fun acceptsHttpAndHttpsWithHostPortPathAndIpv6() {
        val valid = listOf(
            "http://localhost:8787",
            "https://example.com",
            "https://example.com:443/api/v1",
            "https://example.com/a/b?x=1#frag",
            "http://127.0.0.1:8787",
            "https://[::1]",
            "https://[::1]:8787",
            "https://[2001:db8::1]/api/v1",
            "https://user:pass@example.com:8443/path",
            "HTTPS://EXAMPLE.COM",
            "https://host_path/x",
            "https://example.com.",
        )
        for (url in valid) {
            assertTrue(SyncValidation.isHttpUrl(url), "should accept $url")
            assertNull(SyncValidation.problem(url, "valid-token"), "problem for $url")
        }
    }

    @Test
    fun rejectsInvalidSchemesAndMissingHost() {
        val invalid = listOf(
            "",
            "not a url",
            "ftp://example.com",
            "example.com",
            "https://",
            "https:///path",
            "https://?x",
            "https://#x",
            "https://@",
            "https://host@",
            "https://ho st",
        )
        for (url in invalid) {
            assertFalse(SyncValidation.isHttpUrl(url), "should reject $url")
        }
        assertEquals(SyncValidation.URL_INVALID, SyncValidation.problem("ftp://example.com", "valid-token")?.message)
    }

    @Test
    fun rejectsInvalidPorts() {
        val invalid = listOf(
            "https://host:abc",
            "https://host:99999",
            "https://host:65536",
            "https://host:0",
            "https://host:-1",
            "https://host:12x",
            "https://host:123:456",
            "https://host: 80",
        )
        for (url in invalid) {
            assertFalse(SyncValidation.isHttpUrl(url), "should reject $url")
        }
        assertTrue(SyncValidation.isHttpUrl("https://host:65535"))
        assertTrue(SyncValidation.isHttpUrl("https://host:1"))
    }

    @Test
    fun handlesIpv6LiteralAndRejectsMalformedIpv6() {
        assertTrue(SyncValidation.isHttpUrl("https://[2001:db8::1]"))
        assertTrue(SyncValidation.isHttpUrl("https://[::ffff:192.0.2.1]:8080/x"))
        assertFalse(SyncValidation.isHttpUrl("https://[::1"))
        assertFalse(SyncValidation.isHttpUrl("https://::1"))
        assertFalse(SyncValidation.isHttpUrl("https://[gggg::1]"))
        assertFalse(SyncValidation.isHttpUrl("https://[1::2::3]"))
        assertFalse(SyncValidation.isHttpUrl("https://[::1]extra"))
    }

    @Test
    fun rejectsInvalidHostLabels() {
        assertFalse(SyncValidation.isHttpUrl("https://a..b"))
        assertFalse(SyncValidation.isHttpUrl("https://.example.com"))
        assertFalse(SyncValidation.isHttpUrl("https://host[abc]"))
        assertFalse(SyncValidation.isHttpUrl("https://host%20"))
    }
}
