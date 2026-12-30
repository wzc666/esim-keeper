package io.github.wzc666.esimkeeper.domain

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

enum class ExpenseCategory { PURCHASE, RECHARGE, MONTHLY, DATA, OTHER }

enum class ExpensePeriod { THIS_MONTH, LAST_3_MONTHS, LAST_12_MONTHS, ALL }

data class CurrencyTotal(val currency: String?, val total: Double, val count: Int)

data class CategoryTotal(val category: ExpenseCategory, val totals: List<CurrencyTotal>)

data class CardTotal(val cardId: String?, val cardName: String, val totals: List<CurrencyTotal>)

data class CardKindTotal(val cardKind: String?, val totals: List<CurrencyTotal>)

data class ExpenseSummary(
    val totals: List<CurrencyTotal>,
    val byCategory: List<CategoryTotal>,
    val byCard: List<CardTotal>,
    val byCardKind: List<CardKindTotal>,
    val count: Int,
)

/** 费用统计纯函数：按币种分组，不换算币种。软删费用一律不计。 */
object ExpenseStats {

    fun inPeriod(
        expenses: List<ExpenseEntity>,
        period: ExpensePeriod,
        now: Instant,
        zone: TimeZone,
    ): List<ExpenseEntity> {
        val date = now.toLocalDateTime(zone).date
        val firstOfMonth = LocalDate(date.year, date.monthNumber, 1)
        val start: LocalDate? = when (period) {
            ExpensePeriod.THIS_MONTH -> firstOfMonth
            ExpensePeriod.LAST_3_MONTHS -> firstOfMonth.minus(2, DateTimeUnit.MONTH)
            ExpensePeriod.LAST_12_MONTHS -> firstOfMonth.minus(11, DateTimeUnit.MONTH)
            ExpensePeriod.ALL -> null
        }
        val startMs = start?.atStartOfDayIn(zone)?.toEpochMilliseconds()
        return expenses.filter { e ->
            e.deletedAt == null && (startMs == null || e.occurredAt >= startMs)
        }
    }

    fun totals(expenses: List<ExpenseEntity>): List<CurrencyTotal> =
        expenses.filter { it.deletedAt == null }
            .groupBy { it.currency }
            .map { (currency, rows) ->
                CurrencyTotal(currency, rows.sumOf { it.amount }, rows.size)
            }
            .sortedWith(compareBy(nullsLast()) { it.currency })

    fun summarize(
        expenses: List<ExpenseEntity>,
        cardsById: Map<String, CardEntity>,
        period: ExpensePeriod,
        now: Instant,
        zone: TimeZone,
    ): ExpenseSummary {
        val filtered = inPeriod(expenses, period, now, zone)

        val byCategory = filtered
            .groupBy { categoryOf(it.category) }
            .map { (category, rows) -> CategoryTotal(category, totals(rows)) }
            .sortedBy { it.category.ordinal }

        val byCard = filtered
            .groupBy { it.cardId }
            .map { (cardId, rows) ->
                val name = when {
                    cardId == null -> "未绑定"
                    cardsById[cardId] != null -> cardsById.getValue(cardId).name
                    else -> "已删除卡片"
                }
                CardTotal(cardId, name, totals(rows))
            }
            .sortedWith(
                compareBy<CardTotal> { it.cardId == null }.thenBy { it.cardName },
            )

        val kindOrder = listOf(
            CardKind.ESIM.name,
            CardKind.SIM.name,
            CardKind.OTHER.name,
            null,
        )
        val byCardKind = kindOrder.mapNotNull { kind ->
            val rows = filtered.filter { e ->
                val cardKind = e.cardId?.let { cardsById[it]?.cardKind }
                normalizeKind(cardKind) == kind
            }
            if (rows.isEmpty()) null else CardKindTotal(kind, totals(rows))
        }

        return ExpenseSummary(
            totals = totals(filtered),
            byCategory = byCategory,
            byCard = byCard,
            byCardKind = byCardKind,
            count = filtered.size,
        )
    }

    private fun categoryOf(raw: String): ExpenseCategory =
        ExpenseCategory.entries.firstOrNull { it.name == raw } ?: ExpenseCategory.OTHER

    private fun normalizeKind(raw: String?): String? =
        CardKind.entries.firstOrNull { it.name == raw }?.name
}
