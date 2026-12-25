package io.github.wzc666.esimkeeper.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RuleEngineTest {

    private val today: Long = LocalDate.parse("2026-11-21").toEpochDay()
    private fun daysFromToday(d: Long) = today + d

    // ---------- ACTIVITY ----------

    @Test
    fun activity_left5days_withinHalfWindow_isYellow() {
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 180, windowDays = 180)
        val state = CardState(lastActivityEpochDay = daysFromToday(-175))
        val st = RuleEngine.statusOf(rule, state, today)
        assertEquals(5L, st.daysLeft)
        assertEquals(Risk.YELLOW, st.risk)
    }

    @Test
    fun activity_left2days_isRed() {
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 180, windowDays = 180)
        val state = CardState(lastActivityEpochDay = daysFromToday(-178))
        assertEquals(Risk.RED, RuleEngine.statusOf(rule, state, today).risk)
    }

    @Test
    fun activity_fresh_isGreen() {
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 180, windowDays = 180)
        val state = CardState(lastActivityEpochDay = daysFromToday(-10))
        assertEquals(Risk.GREEN, RuleEngine.statusOf(rule, state, today).risk)
    }

    @Test
    fun activity_noCheckin_isGray() {
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 180)
        assertEquals(Risk.GRAY, RuleEngine.statusOf(rule, CardState(), today).risk)
    }

    @Test
    fun activity_overdue_isRedNegativeDays() {
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 180, windowDays = 180)
        val state = CardState(lastActivityEpochDay = daysFromToday(-182))
        val st = RuleEngine.statusOf(rule, state, today)
        assertEquals(-2L, st.daysLeft)
        assertEquals(Risk.RED, st.risk)
    }

    @Test
    fun activity_dueExactlyToday_isRed() {
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 180, windowDays = 180)
        val state = CardState(lastActivityEpochDay = daysFromToday(-180))
        assertEquals(Risk.RED, RuleEngine.statusOf(rule, state, today).risk)
    }

    @Test
    fun activity_seedOnly_computesWorstCaseCountdown() {
        // 基线未知时的保守起算：填最近确知活跃日（如购卡/激活日）即可出倒计时
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 80, windowDays = 80, expiryEpochDay = daysFromToday(-30))
        val st = RuleEngine.statusOf(rule, CardState(), today)
        assertEquals(50L, st.daysLeft)
        assertEquals(Risk.GREEN, st.risk)
    }

    @Test
    fun activity_seedOlderThanCheckin_usesCheckin() {
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 80, windowDays = 80, expiryEpochDay = daysFromToday(-60))
        val state = CardState(lastActivityEpochDay = daysFromToday(-10))
        assertEquals(70L, RuleEngine.statusOf(rule, state, today).daysLeft)
    }

    @Test
    fun activity_seedNewerThanBackfilledCheckin_usesSeed() {
        // 补录打卡比保守起算日还旧 → 取较新者，不虚增剩余天数
        val rule = Rule(RuleType.ACTIVITY, cycleDays = 80, windowDays = 80, expiryEpochDay = daysFromToday(-5))
        val state = CardState(lastActivityEpochDay = daysFromToday(-40))
        assertEquals(75L, RuleEngine.statusOf(rule, state, today).daysLeft)
    }

    // ---------- 容忍度 / 提醒起点 ----------

    @Test
    fun extremeLowTolerance_remindStartIsQuarterWindow() {
        // 窗口 200：EXTREME_LOW 起点=50 → 剩 60 为 GREEN；MID 起点=100 → 剩 60 为 YELLOW
        val rule = Rule(RuleType.RECHARGE, expiryEpochDay = daysFromToday(60), windowDays = 200)
        val ext = RuleEngine.statusOf(rule, CardState(tolerance = Tolerance.EXTREME_LOW), today)
        val mid = RuleEngine.statusOf(rule, CardState(tolerance = Tolerance.MID), today)
        assertEquals(Risk.GREEN, ext.risk)
        assertEquals(Risk.YELLOW, mid.risk)
    }

    @Test
    fun remindStartOverride_beatsToleranceAndWindow() {
        // 覆盖起点=5：剩 10 → GREEN，剩 4 → YELLOW
        val green = Rule(RuleType.RECHARGE, expiryEpochDay = daysFromToday(10), windowDays = 200, remindStartOverrideDays = 5)
        val yellow = green.copy(expiryEpochDay = daysFromToday(4))
        assertEquals(Risk.GREEN, RuleEngine.statusOf(green, CardState(), today).risk)
        assertEquals(Risk.YELLOW, RuleEngine.statusOf(yellow, CardState(), today).risk)
    }

    @Test
    fun defaultWindowFallback_is180() {
        assertEquals(90, RuleEngine.remindStartDays(Rule(RuleType.RECHARGE), Tolerance.MID))
        assertEquals(45, RuleEngine.remindStartDays(Rule(RuleType.RECHARGE), Tolerance.EXTREME_LOW))
    }

    // ---------- ONE_TIME / RECHARGE ----------

    @Test
    fun oneTime_unknownExpiry_isGray() {
        assertEquals(Risk.GRAY, RuleEngine.statusOf(Rule(RuleType.ONE_TIME), CardState(), today).risk)
    }

    @Test
    fun recharge_dueIn10_window30_isYellow() {
        val rule = Rule(RuleType.RECHARGE, expiryEpochDay = daysFromToday(10), windowDays = 30)
        assertEquals(Risk.YELLOW, RuleEngine.statusOf(rule, CardState(), today).risk)
    }

    // ---------- BALANCE_MIN ----------

    @Test
    fun balanceBelowMin_isRed() {
        val rule = Rule(RuleType.BALANCE_MIN, balanceMin = 20.0)
        assertEquals(Risk.RED, RuleEngine.statusOf(rule, CardState(balance = 19.9), today).risk)
    }

    @Test
    fun balanceHealthy_isGreen() {
        val rule = Rule(RuleType.BALANCE_MIN, balanceMin = 20.0)
        assertEquals(Risk.GREEN, RuleEngine.statusOf(rule, CardState(balance = 30.0), today).risk)
    }

    @Test
    fun balanceUnknown_isGray() {
        assertEquals(Risk.GRAY, RuleEngine.statusOf(Rule(RuleType.BALANCE_MIN, balanceMin = 20.0), CardState(), today).risk)
    }

    @Test
    fun zeroBalanceForLimitMonths_isRed() {
        val rule = Rule(RuleType.BALANCE_MIN, zeroBalanceMonths = 3)
        // 零余额 95 天 ≈ 3.17 个月（按 30 天/月）
        val state = CardState(balance = 0.0, zeroBalanceSinceEpochDay = daysFromToday(-95))
        assertEquals(Risk.RED, RuleEngine.statusOf(rule, state, today).risk)
    }

    @Test
    fun zeroBalanceBelowLimit_notRed() {
        val rule = Rule(RuleType.BALANCE_MIN, zeroBalanceMonths = 3)
        val state = CardState(balance = 0.0, zeroBalanceSinceEpochDay = daysFromToday(-50))
        assertEquals(Risk.GREEN, RuleEngine.statusOf(rule, state, today).risk)
    }

    // ---------- ACTIVATE_BY ----------

    @Test
    fun activateBy_alreadyActivated_isCompleted() {
        val rule = Rule(RuleType.ACTIVATE_BY, activateDeadlineEpochDay = daysFromToday(30))
        val st = RuleEngine.statusOf(rule, CardState(activated = true), today)
        assertTrue(st.completed)
        assertEquals(Risk.GREEN, st.risk)
    }

    @Test
    fun activateBy_deadlineTomorrow_isRed() {
        val rule = Rule(RuleType.ACTIVATE_BY, activateDeadlineEpochDay = daysFromToday(1))
        assertEquals(Risk.RED, RuleEngine.statusOf(rule, CardState(), today).risk)
    }

    @Test
    fun activateBy_unknownDeadline_isGray() {
        assertEquals(Risk.GRAY, RuleEngine.statusOf(Rule(RuleType.ACTIVATE_BY), CardState(), today).risk)
    }

    // ---------- 聚合 ----------

    @Test
    fun overall_takesWorstRisk_daysLeftIsMin() {
        val rules = listOf(
            Rule(RuleType.ACTIVITY, cycleDays = 200, windowDays = 200),                       // 无打卡 GRAY
            Rule(RuleType.RECHARGE, expiryEpochDay = daysFromToday(20), windowDays = 100),   // YELLOW
            Rule(RuleType.RECHARGE, expiryEpochDay = daysFromToday(5), windowDays = 10),     // YELLOW
        )
        val ev = RuleEngine.evaluate(rules, CardState(), today)
        assertEquals(Risk.YELLOW, ev.overall)
        assertEquals(5L, ev.daysLeft)
    }

    @Test
    fun overall_allGray_isGray() {
        val ev = RuleEngine.evaluate(
            listOf(Rule(RuleType.ACTIVITY, cycleDays = 90)),
            CardState(),
            today,
        )
        assertEquals(Risk.GRAY, ev.overall)
        assertNull(ev.daysLeft)
    }

    @Test
    fun overall_balanceRedWithoutDue_isRed() {
        val rules = listOf(Rule(RuleType.BALANCE_MIN, balanceMin = 20.0))
        val ev = RuleEngine.evaluate(rules, CardState(balance = 10.0), today)
        assertEquals(Risk.RED, ev.overall)
        assertNull(ev.daysLeft)
    }

    @Test
    fun overall_ignoresCompletedActivateBy() {
        val rules = listOf(
            Rule(RuleType.ACTIVATE_BY, activateDeadlineEpochDay = daysFromToday(1)),
            Rule(RuleType.RECHARGE, expiryEpochDay = daysFromToday(40), windowDays = 80),
        )
        val ev = RuleEngine.evaluate(rules, CardState(activated = true), today)
        // ACTIVATE_BY 已完成不参与聚合；剩 RECHARGE 40 天、起点 40 → 恰好 YELLOW
        assertEquals(Risk.YELLOW, ev.overall)
        assertEquals(40L, ev.daysLeft)
        assertFalse(ev.statuses[0].risk == Risk.RED)
    }
}
