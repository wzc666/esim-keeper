package io.github.wzc666.esimkeeper.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 充值新到期日：分档自动算（自充值日重算）、手填优先。 */
class RechargeMathTest {

    private val sosim = listOf(
        Tier(20.0, 30),
        Tier(33.0, 60),
        Tier(50.0, 90),
        Tier(100.0, 180),
        Tier(200.0, 365),
        Tier(500.0, 730),
    )
    private val today = 20_000L

    @Test
    fun tierHit_extendsFromRechargeDate() {
        // SoSIM 口径：自充值日重算，不加旧到期日
        assertEquals(today + 365, RechargeMath.newExpiry(200.0, sosim, today))
        assertEquals(today + 30, RechargeMath.newExpiry(20.0, sosim, today))
    }

    @Test
    fun manualExpiry_beatsTiers() {
        assertEquals(today + 99, RechargeMath.newExpiry(200.0, sosim, today, manualEpochDay = today + 99))
    }

    @Test
    fun belowMinimumTier_withoutManual_isNull() {
        assertNull(RechargeMath.newExpiry(19.9, sosim, today))
    }

    @Test
    fun noAmountNoManual_isNull() {
        assertNull(RechargeMath.newExpiry(null, sosim, today))
        assertNull(RechargeMath.newExpiry(null, emptyList(), today))
    }
}
