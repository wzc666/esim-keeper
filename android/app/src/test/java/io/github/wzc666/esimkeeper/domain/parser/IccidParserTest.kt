package io.github.wzc666.esimkeeper.domain.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class IccidParserTest {

    @Test
    fun hongKongIccid_withSeparators() {
        val info = IccidParser.parse("8985 2012 3456 7890 1234")
        assertNotNull(info)
        assertEquals("89852012345678901234", info!!.iccid)
        assertEquals("HK", info.region?.iso)
    }

    @Test
    fun mainlandIccid_noSeparators() {
        val info = IccidParser.parse("89861001234567890123")
        assertNotNull(info)
        assertEquals("CN", info!!.region?.iso)
    }

    @Test
    fun ukIccid_twoDigitCountryCode() {
        val info = IccidParser.parse("8944111234567890123")
        assertNotNull(info)
        assertEquals("GB", info!!.region?.iso)
    }

    @Test
    fun unknownCountry_validIccid_stillParsed_regionNull() {
        val info = IccidParser.parse("8999111234567890123") // 999 未收录
        assertNotNull(info)
        assertNull(info!!.region)
    }

    @Test
    fun tooShort_returnsNull() {
        assertNull(IccidParser.parse("8985201"))
    }

    @Test
    fun notStarting89_returnsNull() {
        assertNull(IccidParser.parse("1234567890123456789"))
    }

    @Test
    fun garbage_returnsNull() {
        assertNull(IccidParser.parse(""))
        assertNull(IccidParser.parse("不是卡号"))
    }
}
