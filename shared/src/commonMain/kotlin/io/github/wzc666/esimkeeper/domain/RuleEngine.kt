package io.github.wzc666.esimkeeper.domain

/**
 * 纯函数计算核心：5 种规则的到期/风险评估。
 * 无 Android 依赖，先于 UI 可单测。
 */
object RuleEngine {

    fun evaluate(rules: List<Rule>, state: CardState, todayEpochDay: Long): CardEvaluation {
        val statuses = rules.map { statusOf(it, state, todayEpochDay) }
        val active = statuses.filter { !it.completed }

        // 无到期日的规则（如余额下限）同样参与风险聚合；只有全部不可计算才是 GRAY
        val overall = when {
            active.any { it.risk == Risk.RED } -> Risk.RED
            active.any { it.risk == Risk.YELLOW } -> Risk.YELLOW
            active.any { it.risk == Risk.GREEN } -> Risk.GREEN
            else -> Risk.GRAY
        }
        val daysLeft = active.mapNotNull { it.daysLeft }.minOrNull()
        return CardEvaluation(statuses, overall, daysLeft)
    }

    fun statusOf(rule: Rule, state: CardState, todayEpochDay: Long): RuleStatus = when (rule.type) {
        RuleType.ONE_TIME -> dateRule(rule.expiryEpochDay, rule, state, todayEpochDay)

        RuleType.ACTIVITY -> {
            // 基线 = 最近活动打卡与保守起算日（expiryEpochDay）中较新者；都缺 → 基线未知置灰
            val last = state.lastActivityEpochDay
            val seed = rule.expiryEpochDay
            val base = if (last != null && seed != null) maxOf(last, seed) else last ?: seed
            if (base == null) gray(rule)
            else dateRule(base + requireNotNull(rule.cycleDays) { "ACTIVITY 需要 cycleDays" }, rule, state, todayEpochDay)
        }

        RuleType.RECHARGE -> dateRule(rule.expiryEpochDay, rule, state, todayEpochDay)

        RuleType.BALANCE_MIN -> balanceRule(rule, state, todayEpochDay)

        RuleType.ACTIVATE_BY -> {
            if (state.activated) RuleStatus(rule, risk = Risk.GREEN, completed = true)
            else dateRule(rule.activateDeadlineEpochDay, rule, state, todayEpochDay)
        }
    }

    private fun dateRule(due: Long?, rule: Rule, state: CardState, todayEpochDay: Long): RuleStatus {
        if (due == null) return gray(rule)
        val left = due - todayEpochDay
        return RuleStatus(rule, due, left, riskOf(left, rule, state.tolerance))
    }

    private fun gray(rule: Rule): RuleStatus = RuleStatus(rule, risk = Risk.GRAY)

    private fun balanceRule(rule: Rule, state: CardState, todayEpochDay: Long): RuleStatus {
        val min = rule.balanceMin
        val balance = state.balance
        if (balance != null && min != null && balance < min) {
            return RuleStatus(rule, risk = Risk.RED)
        }
        val since = state.zeroBalanceSinceEpochDay
        val months = rule.zeroBalanceMonths
        if (since != null && months != null) {
            val monthsZero = (todayEpochDay - since) / 30L
            if (monthsZero >= months) return RuleStatus(rule, risk = Risk.RED)
        }
        // 余额未知 → 不可计算置灰；余额健康 → 绿
        val risk = if (balance == null) Risk.GRAY else Risk.GREEN
        return RuleStatus(rule, risk = risk)
    }

    fun riskOf(daysLeft: Long, rule: Rule, tolerance: Tolerance): Risk {
        val start = remindStartDays(rule, tolerance)
        return when {
            daysLeft < 0 || daysLeft <= 3 -> Risk.RED
            daysLeft <= start -> Risk.YELLOW
            else -> Risk.GREEN
        }
    }

    /** 默认提醒起点 = 官方窗口 50%；EXTREME_LOW 容忍度 → 25%；规则级覆盖优先 */
    fun remindStartDays(rule: Rule, tolerance: Tolerance): Int {
        rule.remindStartOverrideDays?.let { return it }
        val window = rule.windowDays ?: 180
        val ratio = if (tolerance == Tolerance.EXTREME_LOW) 0.25 else 0.5
        return (window * ratio).toInt()
    }

    /** 充值金额 → 延长天数（分档表；低于最低档或空表返回 null 由用户手填） */
    fun applyTiers(amount: Double, tiers: List<Tier>): Int? {
        if (tiers.isEmpty()) return null
        return tiers.filter { amount >= it.minAmount }.maxByOrNull { it.days }?.days
    }
}
