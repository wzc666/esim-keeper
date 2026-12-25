package io.github.wzc666.esimkeeper.ui.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 邮件草稿 note 解析（与 worker email handler hint 格式对齐） */
class EmailDraftParseTest {

    @Test
    fun `完整 note 提取 ICCID 日期 金额`() {
        val parts = parseEmailDraft("ICCID 89852012345678901234 · 日期 2026-12-25,2027-06-25 · 金额 HKD 15, HKD 20 · 来自邮件「Fwd: 感謝你」")
        assertEquals("89852012345678901234", parts.iccid)
        assertEquals(listOf("2026-12-25", "2027-06-25"), parts.dates)
        assertEquals(listOf("HKD 15", "HKD 20"), parts.amounts)
    }

    @Test
    fun `无日期段（未识别）返回空列表不抛错`() {
        val parts = parseEmailDraft("ICCID 89852012345678901234 · 来自邮件「Fwd: 感謝你」")
        assertNull(parts.iccid)
        assertTrue(parts.dates.isEmpty() && parts.amounts.isEmpty())
    }
}
