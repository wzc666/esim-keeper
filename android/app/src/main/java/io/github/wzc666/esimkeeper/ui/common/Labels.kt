package io.github.wzc666.esimkeeper.ui.common

import io.github.wzc666.esimkeeper.domain.CardKind
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.domain.ExpensePeriod
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.RuleType
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** N6 临时中文标签；N9 统一进 strings.xml */
object Labels {
    fun ruleType(t: RuleType): String = when (t) {
        RuleType.ONE_TIME -> "一次性有效期"
        RuleType.ACTIVITY -> "活动保活"
        RuleType.RECHARGE -> "充值续期"
        RuleType.BALANCE_MIN -> "余额下限"
        RuleType.ACTIVATE_BY -> "启用截止"
    }

    fun tolerance(t: io.github.wzc666.esimkeeper.domain.Tolerance): String = when (t) {
        io.github.wzc666.esimkeeper.domain.Tolerance.LOW -> "低"
        io.github.wzc666.esimkeeper.domain.Tolerance.MID -> "中"
        io.github.wzc666.esimkeeper.domain.Tolerance.HIGH -> "高"
        io.github.wzc666.esimkeeper.domain.Tolerance.EXTREME_LOW -> "极低"
    }

    fun risk(r: Risk): String = when (r) {
        Risk.RED -> "紧急"
        Risk.YELLOW -> "临期"
        Risk.GREEN -> "正常"
        Risk.GRAY -> "基线未知"
    }

    fun cardKind(raw: String?): String = when (raw) {
        CardKind.ESIM.name -> "eSIM"
        CardKind.SIM.name -> "实体 SIM"
        CardKind.OTHER.name -> "其他"
        else -> "未分类"
    }

    fun expenseCategory(c: ExpenseCategory): String = when (c) {
        ExpenseCategory.PURCHASE -> "购买"
        ExpenseCategory.RECHARGE -> "充值"
        ExpenseCategory.MONTHLY -> "月租·保号"
        ExpenseCategory.DATA -> "流量·漫游"
        ExpenseCategory.OTHER -> "其他"
    }

    fun expensePeriod(p: ExpensePeriod): String = when (p) {
        ExpensePeriod.THIS_MONTH -> "本月"
        ExpensePeriod.LAST_3_MONTHS -> "近3月"
        ExpensePeriod.LAST_12_MONTHS -> "近一年"
        ExpensePeriod.ALL -> "全部"
    }

    private val FMT = DateTimeFormatter.ISO_LOCAL_DATE

    fun parseEpochDay(text: String): Long? = runCatching {
        LocalDate.parse(text.trim(), FMT).toEpochDay()
    }.getOrNull()

    fun formatEpochDay(day: Long?): String =
        day?.let { LocalDate.ofEpochDay(it).format(FMT) } ?: "—"
}
