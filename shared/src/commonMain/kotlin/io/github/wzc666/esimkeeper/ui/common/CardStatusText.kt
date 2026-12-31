package io.github.wzc666.esimkeeper.ui.common

import io.github.wzc666.esimkeeper.domain.CardEvaluation
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.RuleType

/** 卡片状态主文案类别（看板右侧与详情头部共用）。 */
enum class CardHeadlineKind { DAYS_LEFT, BALANCE_OK, BALANCE_LOW, PENDING }

/** 卡片状态主文案：`text` 为看板文案；有剩余天数时 `daysLeft` 非空。 */
data class CardHeadline(val kind: CardHeadlineKind, val text: String, val daysLeft: Long? = null)

/**
 * 纯函数判定卡片状态主文案，不修改规则引擎结果。
 * 规则：
 * - 有剩余天数：优先显示剩余天数（保持不变）；
 * - 无剩余天数且余额规则 RED：余额低（紧急状态优先于待补录）；
 * - 无剩余天数且存在未完成 GRAY 规则：待补录（基线未知），不能被余额正常盖住；
 * - 无剩余天数且余额规则 GREEN：余额正常；
 * - 其余（无规则、规则全部已完成、余额未知等）：基线未知。
 */
object CardStatusText {
    const val PENDING_TEXT = "基线未知"
    const val BALANCE_OK_TEXT = "余额正常"
    const val BALANCE_LOW_TEXT = "余额低"

    fun headline(evaluation: CardEvaluation): CardHeadline {
        evaluation.daysLeft?.let { return CardHeadline(CardHeadlineKind.DAYS_LEFT, daysLeftText(it), it) }
        val active = evaluation.statuses.filter { !it.completed }
        val balanceStatuses = active.filter { it.rule.type == RuleType.BALANCE_MIN }
        if (balanceStatuses.any { it.risk == Risk.RED }) {
            return CardHeadline(CardHeadlineKind.BALANCE_LOW, BALANCE_LOW_TEXT)
        }
        if (active.any { it.risk == Risk.GRAY }) {
            return CardHeadline(CardHeadlineKind.PENDING, PENDING_TEXT)
        }
        if (balanceStatuses.any { it.risk == Risk.GREEN }) {
            return CardHeadline(CardHeadlineKind.BALANCE_OK, BALANCE_OK_TEXT)
        }
        return CardHeadline(CardHeadlineKind.PENDING, PENDING_TEXT)
    }

    fun daysLeftText(daysLeft: Long): String = when {
        daysLeft < 0 -> "逾期 ${-daysLeft} 天"
        daysLeft == 0L -> "今日到期"
        else -> "剩 $daysLeft 天"
    }
}
