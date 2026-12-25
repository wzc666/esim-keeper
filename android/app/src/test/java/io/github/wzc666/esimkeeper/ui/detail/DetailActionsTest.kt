package io.github.wzc666.esimkeeper.ui.detail

import io.github.wzc666.esimkeeper.domain.CardEvaluation
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.RuleSelection
import io.github.wzc666.esimkeeper.domain.Rule
import io.github.wzc666.esimkeeper.domain.RuleStatus
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.ui.common.Labels
import io.github.wzc666.esimkeeper.ui.common.TaskAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailActionsTest {

    private fun status(
        type: RuleType,
        daysLeft: Long? = null,
        risk: Risk = Risk.GREEN,
        completed: Boolean = false,
    ) = RuleStatus(
        rule = Rule(type),
        dueEpochDay = daysLeft?.let { 20_000 + it },
        daysLeft = daysLeft,
        risk = risk,
        completed = completed,
    )

    private fun eval(vararg s: RuleStatus) = CardEvaluation(
        statuses = s.toList(),
        overall = s.maxByOrNull { it.risk.ordinal }?.risk ?: Risk.GRAY,
        daysLeft = s.mapNotNull { it.daysLeft }.minOrNull(),
    )

    @Test
    fun oneTime_primaryIsExpense_noCheckin() {
        val e = eval(status(RuleType.ONE_TIME, daysLeft = 20, risk = Risk.YELLOW))
        assertEquals(RuleType.ONE_TIME, DetailActions.primary(e)!!.rule.type)
        assertEquals(TaskAction.EXPENSE, DetailActions.actionOf(DetailActions.primary(e)))
    }

    @Test
    fun activity_primaryIsCheckin() {
        val e = eval(status(RuleType.ACTIVITY, daysLeft = 5, risk = Risk.YELLOW))
        assertEquals(TaskAction.CHECKIN, DetailActions.actionOf(DetailActions.primary(e)))
    }

    @Test
    fun balanceRedWithoutDue_isPrimary() {
        val e = eval(status(RuleType.BALANCE_MIN, risk = Risk.RED))
        assertEquals(RuleType.BALANCE_MIN, DetailActions.primary(e)!!.rule.type)
        assertEquals(TaskAction.RECHARGE, DetailActions.actionOf(DetailActions.primary(e)))
    }

    @Test
    fun completedActivateBy_hasNoAction() {
        val e = eval(status(RuleType.ACTIVATE_BY, risk = Risk.GREEN, completed = true))
        assertNull(DetailActions.primary(e))
        assertNull(DetailActions.actionOf(DetailActions.primary(e)))
    }

    @Test
    fun boardChoice_takesPriorityOverNearest() {
        val e = eval(
            status(RuleType.ACTIVITY, daysLeft = 20, risk = Risk.GREEN),
            status(RuleType.BALANCE_MIN, risk = Risk.RED),
        )
        val board = RuleSelection.dashboardTask(e.statuses)
        val primary = DetailActions.primary(e)
        assertEquals(board, primary)
        assertEquals(RuleType.BALANCE_MIN, primary!!.rule.type)
        assertEquals(TaskAction.RECHARGE, DetailActions.actionOf(primary))
    }

    @Test
    fun noBoardTask_keepsLegacyNearestSelection() {
        val e = eval(
            status(RuleType.RECHARGE, daysLeft = 60, risk = Risk.GREEN),
            status(RuleType.ACTIVITY, daysLeft = 40, risk = Risk.GREEN),
        )
        assertNull(RuleSelection.dashboardTask(e.statuses))
        assertEquals(RuleType.ACTIVITY, DetailActions.primary(e)!!.rule.type)
        assertEquals(TaskAction.CHECKIN, DetailActions.actionOf(DetailActions.primary(e)))
    }

    @Test
    fun balanceRedWithoutDue_exposesReason() {
        val e = eval(
            status(RuleType.ACTIVITY, daysLeft = 20, risk = Risk.GREEN),
            status(RuleType.BALANCE_MIN, risk = Risk.RED),
        )
        val primary = DetailActions.primary(e)!!
        assertEquals(RuleType.BALANCE_MIN, primary.rule.type)
        assertEquals("余额低于下限", DetailActions.primaryReason(primary))
        // 到期日规则作为次要信息时仍能取到
        assertEquals(RuleType.ACTIVITY, DetailActions.secondaryDue(e, primary)?.rule?.type)
    }

    @Test
    fun secondaryDueText_earlierRule_isShownWithTypeAndDate() {
        val e = eval(
            status(RuleType.ONE_TIME, daysLeft = 5, risk = Risk.YELLOW),
            status(RuleType.RECHARGE, daysLeft = 10, risk = Risk.YELLOW),
        )
        val primary = DetailActions.primary(e)!!
        assertEquals(RuleType.RECHARGE, primary.rule.type)
        val text = DetailActions.secondaryDueText(e, primary)
        val date = Labels.formatEpochDay(20_005L)
        assertEquals("另有一次性有效期：$date 到期 · 剩 5 天", text)
    }

    @Test
    fun secondaryDueText_laterRule_isHidden() {
        val e = eval(
            status(RuleType.ACTIVITY, daysLeft = 5, risk = Risk.YELLOW),
            status(RuleType.RECHARGE, daysLeft = 20, risk = Risk.YELLOW),
        )
        val primary = DetailActions.primary(e)!!
        assertNull(DetailActions.secondaryDueText(e, primary))
    }

    @Test
    fun secondaryDueText_dueToday_usesTodayText() {
        val e = eval(
            status(RuleType.RECHARGE, daysLeft = 10, risk = Risk.YELLOW),
            status(RuleType.ONE_TIME, daysLeft = 0, risk = Risk.RED),
        )
        val primary = DetailActions.primary(e)!!
        assertEquals(RuleType.RECHARGE, primary.rule.type)
        val text = DetailActions.secondaryDueText(e, primary)!!
        assertTrue(text.endsWith("今日到期"))
    }

    @Test
    fun secondaryDueText_overdue_usesOverdueText() {
        val e = eval(
            status(RuleType.RECHARGE, daysLeft = 10, risk = Risk.YELLOW),
            status(RuleType.ONE_TIME, daysLeft = -3, risk = Risk.RED),
        )
        val primary = DetailActions.primary(e)!!
        val text = DetailActions.secondaryDueText(e, primary)!!
        assertTrue(text, text.endsWith("已逾期 3 天"))
        assertFalse(text.contains("剩 -3"))
    }

    @Test
    fun secondaryDueText_noOtherRule_returnsNull() {
        val e = eval(status(RuleType.RECHARGE, daysLeft = 10, risk = Risk.YELLOW))
        val primary = DetailActions.primary(e)!!
        assertNull(DetailActions.secondaryDueText(e, primary))
    }

    @Test
    fun secondaryDueText_balanceReason_alwaysShowsNearestDueRule() {
        val e = eval(
            status(RuleType.ACTIVITY, daysLeft = 20, risk = Risk.GREEN),
            status(RuleType.BALANCE_MIN, risk = Risk.RED),
        )
        val primary = DetailActions.primary(e)!!
        assertEquals(RuleType.BALANCE_MIN, primary.rule.type)
        val text = DetailActions.secondaryDueText(e, primary)!!
        val date = Labels.formatEpochDay(20_020L)
        assertEquals("另有活动保活：$date 到期 · 剩 20 天", text)
    }

    @Test
    fun ruleDueLine_usesDuePhrase_forNegativeTodayAndPositive() {
        val due = 20_005L
        val date = Labels.formatEpochDay(due)
        fun st(days: Long?) = RuleStatus(
            rule = Rule(RuleType.RECHARGE, expiryEpochDay = due),
            dueEpochDay = due,
            daysLeft = days,
            risk = Risk.YELLOW,
        )
        assertEquals("到期 $date · 已逾期 3 天", DetailActions.ruleDueLine(st(-3)))
        assertEquals("到期 $date · 今日到期", DetailActions.ruleDueLine(st(0)))
        assertEquals("到期 $date · 剩 10 天", DetailActions.ruleDueLine(st(10)))
    }

    @Test
    fun ruleDueLine_handlesMissingDueDate() {
        val balanceGreen = RuleStatus(
            rule = Rule(RuleType.BALANCE_MIN),
            dueEpochDay = null,
            daysLeft = null,
            risk = Risk.GREEN,
        )
        assertEquals("余额正常", DetailActions.ruleDueLine(balanceGreen))
        val balanceRed = balanceGreen.copy(risk = Risk.RED)
        assertEquals("余额低于下限", DetailActions.ruleDueLine(balanceRed))
        val gray = RuleStatus(
            rule = Rule(RuleType.ACTIVITY),
            dueEpochDay = null,
            daysLeft = null,
            risk = Risk.GRAY,
        )
        assertEquals("待补录", DetailActions.ruleDueLine(gray))
        val noDue = RuleStatus(
            rule = Rule(RuleType.ACTIVITY),
            dueEpochDay = null,
            daysLeft = 5,
            risk = Risk.YELLOW,
        )
        assertEquals("剩 5 天", DetailActions.ruleDueLine(noDue))
    }

    @Test
    fun multipleRules_pickNearestDue() {
        val e = eval(
            status(RuleType.RECHARGE, daysLeft = 40, risk = Risk.GREEN),
            status(RuleType.ACTIVITY, daysLeft = 3, risk = Risk.YELLOW),
        )
        assertEquals(RuleType.ACTIVITY, DetailActions.primary(e)!!.rule.type)
    }
}
