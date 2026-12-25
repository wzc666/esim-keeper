package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.CardState
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.RuleEngine
import io.github.wzc666.esimkeeper.domain.RuleType
import org.junit.Assert.assertEquals
import org.junit.Test

class MappersTest {

    @Test
    fun toDomain_mapsRuleIdAndBalanceMin() {
        val entity = RuleEntity(
            id = "r1", cardId = "c1", type = RuleType.BALANCE_MIN.name,
            balanceMin = 20.0, updatedAt = 1,
        )
        val rule = entity.toDomain()
        assertEquals("r1", rule.id)
        assertEquals(20.0, rule.balanceMin!!, 0.001)
    }

    @Test
    fun balanceMin_belowThreshold_isRed() {
        val rule = RuleEntity(
            id = "r1", cardId = "c1", type = RuleType.BALANCE_MIN.name,
            balanceMin = 20.0, updatedAt = 1,
        ).toDomain()
        val status = RuleEngine.statusOf(rule, CardState(balance = 10.0), todayEpochDay = 100)
        assertEquals(Risk.RED, status.risk)
    }
}
