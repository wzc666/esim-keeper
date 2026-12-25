package io.github.wzc666.esimkeeper.domain

/** 看板任务与详情主按钮共用的选规则逻辑。 */
object RuleSelection {
    const val TASK_WINDOW_DAYS = 30L

    /**
     * 看板任务候选：
     * - 其他规则：未完成且（daysLeft <= 30 或 risk RED）；
     * - ONE_TIME：仅剩 0~30 天进入任务区（记费用），逾期移出；
     * - 同卡有其他候选时优先其他规则，没有其他候选才选 ONE_TIME；
     * - 其他规则之间先按风险 RED > YELLOW > GREEN，再按 daysLeft 升序（null 排最后）。
     */
    fun dashboardTask(statuses: List<RuleStatus>): RuleStatus? {
        val candidates = statuses.filter { s ->
            if (s.completed || s.risk == Risk.GRAY) return@filter false
            if (s.rule.type == RuleType.ONE_TIME) {
                s.daysLeft != null && s.daysLeft in 0..TASK_WINDOW_DAYS
            } else {
                (s.daysLeft != null && s.daysLeft <= TASK_WINDOW_DAYS) || s.risk == Risk.RED
            }
        }
        val regular = candidates
            .filter { it.rule.type != RuleType.ONE_TIME }
            .sortedWith(compareBy<RuleStatus> { riskRank(it.risk) }.thenBy { it.daysLeft ?: Long.MAX_VALUE })
        if (regular.isNotEmpty()) return regular.first()
        return candidates
            .filter { it.rule.type == RuleType.ONE_TIME }
            .minByOrNull { it.daysLeft ?: Long.MAX_VALUE }
    }

    /** 红最前(0)，灰最后(3) */
    fun riskRank(risk: Risk): Int = when (risk) {
        Risk.RED -> 0
        Risk.YELLOW -> 1
        Risk.GREEN -> 2
        Risk.GRAY -> 3
    }
}
