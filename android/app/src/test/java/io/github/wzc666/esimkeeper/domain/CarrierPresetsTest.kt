package io.github.wzc666.esimkeeper.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarrierPresetsTest {

    @Test
    fun `三个预设齐备且标签唯一`() {
        assertEquals(3, CarrierPresets.all.size)
        assertEquals(CarrierPresets.all.size, CarrierPresets.all.map { it.label }.distinct().size)
        CarrierPresets.all.forEach { assertTrue(it.label.isNotBlank()) }
    }

    @Test
    fun `香港预设带地区与充值规则基线未知待补录`() {
        listOf(CarrierPresets.CLUB_SIM_HK, CarrierPresets.THREE_HK).forEach { p ->
            assertEquals("HK", p.regionIso)
            assertEquals(RuleType.RECHARGE, p.rule?.type)
            assertEquals(true, p.rule?.baselineUnknown)
        }
        // 3HK 附官方余额查询码
        assertEquals("##107#", CarrierPresets.THREE_HK.ussdCode)
    }

    @Test
    fun `旅行 eSIM 无地区无 USSD 一次性规则`() {
        val p = CarrierPresets.TRAVEL_ESIM
        assertNull(p.regionIso)
        assertNull(p.ussdCode)
        assertEquals(RuleType.ONE_TIME, p.rule?.type)
        assertEquals(false, p.rule?.baselineUnknown)
    }
}
