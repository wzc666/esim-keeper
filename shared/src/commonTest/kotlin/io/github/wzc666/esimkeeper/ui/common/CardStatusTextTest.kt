package io.github.wzc666.esimkeeper.ui.common

import io.github.wzc666.esimkeeper.domain.CardEvaluation
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.Rule
import io.github.wzc666.esimkeeper.domain.RuleStatus
import io.github.wzc666.esimkeeper.domain.RuleType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class CardStatusTextTest {

    private fun status(
        type: RuleType,
        risk: Risk,
        daysLeft: Long? = null,
        completed: Boolean = false,
    ) = RuleStatus(
        rule = Rule(type),
        dueEpochDay = daysLeft?.let { 20_000 + it },
        daysLeft = daysLeft,
        risk = risk,
        completed = completed,
    )

    private fun eval(vararg statuses: RuleStatus): CardEvaluation {
        val list = statuses.toList()
        val active = list.filter { !it.completed }
        val overall = when {
            active.any { it.risk == Risk.RED } -> Risk.RED
            active.any { it.risk == Risk.YELLOW } -> Risk.YELLOW
            active.any { it.risk == Risk.GREEN } -> Risk.GREEN
            else -> Risk.GRAY
        }
        return CardEvaluation(list, overall, active.mapNotNull { it.daysLeft }.minOrNull())
    }

    @Test
    fun balanceSufficient_showsBalanceOk() {
        val h = CardStatusText.headline(eval(status(RuleType.BALANCE_MIN, Risk.GREEN)))
        assertEquals(CardHeadlineKind.BALANCE_OK, h.kind)
        assertEquals("余额正常", h.text)
    }

    @Test
    fun balanceInsufficient_showsBalanceLow() {
        val h = CardStatusText.headline(eval(status(RuleType.BALANCE_MIN, Risk.RED)))
        assertEquals(CardHeadlineKind.BALANCE_LOW, h.kind)
        assertEquals("余额低", h.text)
    }

    @Test
    fun balanceUnknown_showsPending() {
        val h = CardStatusText.headline(eval(status(RuleType.BALANCE_MIN, Risk.GRAY)))
        assertEquals(CardHeadlineKind.PENDING, h.kind)
        assertEquals("基线未知", h.text)
    }

    @Test
    fun balanceSufficient_withDueRule_keepsDaysLeft() {
        val h = CardStatusText.headline(
            eval(
                status(RuleType.BALANCE_MIN, Risk.GREEN),
                status(RuleType.RECHARGE, Risk.GREEN, daysLeft = 12),
            ),
        )
        assertEquals(CardHeadlineKind.DAYS_LEFT, h.kind)
        assertEquals(12L, h.daysLeft)
        assertEquals("剩 12 天", h.text)
    }

    @Test
    fun balanceSufficient_withDueDateUnknownRule_staysPending() {
        val h = CardStatusText.headline(
            eval(
                status(RuleType.BALANCE_MIN, Risk.GREEN),
                status(RuleType.RECHARGE, Risk.GRAY),
            ),
        )
        assertEquals(CardHeadlineKind.PENDING, h.kind)
        assertEquals("基线未知", h.text)
    }

    @Test
    fun balanceInsufficient_withDueDateUnknownRule_showsBalanceLow() {
        val h = CardStatusText.headline(
            eval(
                status(RuleType.BALANCE_MIN, Risk.RED),
                status(RuleType.RECHARGE, Risk.GRAY),
            ),
        )
        assertEquals(CardHeadlineKind.BALANCE_LOW, h.kind)
        assertEquals("余额低", h.text)
    }

    @Test
    fun completedRule_isIgnoredForPendingAndDoesNotHideBalanceOk() {
        val done = status(RuleType.ACTIVATE_BY, Risk.GRAY, completed = true)
        val h = CardStatusText.headline(
            eval(status(RuleType.BALANCE_MIN, Risk.GREEN), done),
        )
        assertEquals(CardHeadlineKind.BALANCE_OK, h.kind)
        assertEquals("余额正常", h.text)
        assertEquals(
            CardHeadlineKind.PENDING,
            CardStatusText.headline(eval(status(RuleType.ACTIVATE_BY, Risk.GREEN, completed = true))).kind,
        )
    }

    @Test
    fun daysLeftText_variants() {
        assertEquals("逾期 3 天", CardStatusText.daysLeftText(-3))
        assertEquals("今日到期", CardStatusText.daysLeftText(0))
        assertEquals("剩 15 天", CardStatusText.daysLeftText(15))
        assertNotNull(CardStatusText.headline(eval(status(RuleType.RECHARGE, Risk.GREEN, daysLeft = 15))).daysLeft)
    }
}
