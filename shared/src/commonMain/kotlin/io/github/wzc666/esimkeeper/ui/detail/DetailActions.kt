package io.github.wzc666.esimkeeper.ui.detail

import io.github.wzc666.esimkeeper.domain.CardEvaluation
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.RuleSelection
import io.github.wzc666.esimkeeper.domain.RuleStatus
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.ui.common.Labels
import io.github.wzc666.esimkeeper.ui.common.TaskAction

/**
 * 详情页动作：与看板同一套选规则（看板能选出任务时主按钮必须是同一条规则）；
 * 看板无任务时保持旧逻辑：最近到期优先，无到期日但已 RED 兜底（含仅 ONE_TIME 时给记费用）。
 */
object DetailActions {

    fun primary(evaluation: CardEvaluation): RuleStatus? =
        RuleSelection.dashboardTask(evaluation.statuses) ?: legacyPrimary(evaluation)

    private fun legacyPrimary(evaluation: CardEvaluation): RuleStatus? {
        val active = evaluation.statuses.filter { !it.completed }
        val nearest = active.filter { it.daysLeft != null }.minByOrNull { it.daysLeft!! }
        return nearest ?: active.firstOrNull { it.risk == Risk.RED }
    }

    /** 主规则无到期日但 RED（余额规则）时的明确原因文案 */
    fun primaryReason(status: RuleStatus?): String? {
        if (status == null || status.completed) return null
        return if (
            status.rule.type == RuleType.BALANCE_MIN && status.daysLeft == null && status.risk == Risk.RED
        ) "余额低于下限" else null
    }

    /**
     * 顶部副标题的次要规则信息（规则类型 + 到期日 + 剩余/逾期/今日文案）：
     * 另一条有效规则更早到期，或主规则是余额原因时显示；否则返回 null。
     */
    fun secondaryDueText(evaluation: CardEvaluation, primary: RuleStatus?): String? {
        val secondary = secondaryDue(evaluation, primary) ?: return null
        val reason = primaryReason(primary)
        val primaryDays = primary?.daysLeft
        val secondaryDays = secondary.daysLeft
        val earlier = primaryDays != null && secondaryDays != null && secondaryDays < primaryDays
        if (reason == null && !earlier) return null
        val due = secondary.dueEpochDay ?: return null
        val phrase = duePhrase(secondary.daysLeft) ?: return null
        return "另有${Labels.ruleType(secondary.rule.type)}：${Labels.formatEpochDay(due)} 到期 · $phrase"
    }

    /** 详情页规则卡到期行：到期日 + 到期文案（复用 [duePhrase]） */
    fun ruleDueLine(st: RuleStatus): String {
        val daysLeft = st.daysLeft
        return when {
        st.completed -> "已完成"
        daysLeft != null -> {
            val phrase = duePhrase(daysLeft) ?: "—"
            if (st.dueEpochDay != null) "到期 ${Labels.formatEpochDay(st.dueEpochDay)} · $phrase" else phrase
        }
        st.rule.type == RuleType.BALANCE_MIN ->
            if (st.risk == Risk.RED) "余额低于下限" else "余额正常"
        st.risk == Risk.GRAY -> "待补录"
        else -> "—"
        }
    }

    /** 到期文案：剩 N 天 / 今日到期 / 已逾期 N 天 */
    fun duePhrase(daysLeft: Long?): String? = when {
        daysLeft == null -> null
        daysLeft < 0 -> "已逾期 ${-daysLeft} 天"
        daysLeft == 0L -> "今日到期"
        else -> "剩 $daysLeft 天"
    }

    /** 顶部次要信息：除主规则外最近到期的可计算规则 */
    fun secondaryDue(evaluation: CardEvaluation, primary: RuleStatus?): RuleStatus? =
        evaluation.statuses
            .filter { it !== primary && !it.completed && it.risk != Risk.GRAY && it.dueEpochDay != null }
            .minByOrNull { it.daysLeft ?: Long.MAX_VALUE }

    fun actionOf(status: RuleStatus?): TaskAction? = when {
        status == null || status.completed -> null
        status.rule.type == RuleType.ACTIVITY -> TaskAction.CHECKIN
        status.rule.type == RuleType.RECHARGE || status.rule.type == RuleType.BALANCE_MIN -> TaskAction.RECHARGE
        status.rule.type == RuleType.ONE_TIME -> TaskAction.EXPENSE
        status.rule.type == RuleType.ACTIVATE_BY -> TaskAction.ACTIVATE
        else -> null
    }
}
