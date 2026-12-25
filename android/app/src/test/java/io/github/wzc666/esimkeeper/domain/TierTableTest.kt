package io.github.wzc666.esimkeeper.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** SoSIM 官方充值分档表，含边界档位与不足最低档的失败样本。 */
class TierTableTest {

    private val sosim = listOf(
        Tier(20.0, 30),
        Tier(33.0, 60),
        Tier(50.0, 90),
        Tier(100.0, 180),
        Tier(200.0, 365),
        Tier(500.0, 730),
    )

    @Test
    fun lowerBoundaries() {
        assertEquals(30, RuleEngine.applyTiers(20.0, sosim))
        assertEquals(60, RuleEngine.applyTiers(33.0, sosim))
        assertEquals(90, RuleEngine.applyTiers(50.0, sosim))
        assertEquals(180, RuleEngine.applyTiers(100.0, sosim))
        assertEquals(365, RuleEngine.applyTiers(200.0, sosim))
        assertEquals(730, RuleEngine.applyTiers(500.0, sosim))
    }

    @Test
    fun upperBoundaries() {
        assertEquals(30, RuleEngine.applyTiers(32.9, sosim))
        assertEquals(60, RuleEngine.applyTiers(49.9, sosim))
        assertEquals(90, RuleEngine.applyTiers(99.9, sosim))
        assertEquals(180, RuleEngine.applyTiers(199.9, sosim))
        assertEquals(365, RuleEngine.applyTiers(499.9, sosim))
    }

    @Test
    fun belowMinimumTier_returnsNull() {
        assertNull(RuleEngine.applyTiers(19.9, sosim))
    }

    @Test
    fun emptyTable_returnsNull() {
        assertNull(RuleEngine.applyTiers(50.0, emptyList()))
    }
}
