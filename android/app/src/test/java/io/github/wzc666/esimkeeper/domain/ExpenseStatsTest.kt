package io.github.wzc666.esimkeeper.domain

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant

class ExpenseStatsTest {

    private val now = Instant.parse("2026-11-22T08:00:00Z")
    private val zone = TimeZone.UTC

    private fun at(day: String): Long =
        LocalDate.parse(day).atTime(12, 0).toInstant(TimeZone.UTC).toEpochMilliseconds()

    private fun expense(
        id: String,
        amount: Double,
        currency: String? = "HKD",
        occurredAt: Long = at("2026-11-02"),
        cardId: String? = null,
        category: String = "PURCHASE",
        deletedAt: Long? = null,
    ) = ExpenseEntity(
        id = id, cardId = cardId, category = category, amount = amount,
        currency = currency, occurredAt = occurredAt, deletedAt = deletedAt,
    )

    private val cards = mapOf(
        "c1" to CardEntity(id = "c1", name = "卡一", cardKind = "ESIM"),
        "c2" to CardEntity(id = "c2", name = "卡二", cardKind = "SIM"),
        "c3" to CardEntity(id = "c3", name = "卡三", cardKind = null),
    )

    @Test
    fun `软删不计`() {
        val list = listOf(
            expense("a", 10.0),
            expense("b", 20.0, deletedAt = 1L),
        )
        val totals = ExpenseStats.totals(list)
        assertEquals(1, totals.size)
        assertEquals(10.0, totals.first().total, 0.001)
        assertEquals(1, totals.first().count)
    }

    @Test
    fun `按币种分组不混算且 null 币种单独一组`() {
        val list = listOf(
            expense("a", 100.0, "HKD"),
            expense("b", 50.0, "HKD"),
            expense("c", 30.0, "CNY"),
            expense("d", 7.0, null),
        )
        val totals = ExpenseStats.totals(list)
        assertEquals(listOf("CNY", "HKD", null), totals.map { it.currency })
        assertEquals(30.0, totals.first { it.currency == "CNY" }.total, 0.001)
        assertEquals(150.0, totals.first { it.currency == "HKD" }.total, 0.001)
        assertEquals(7.0, totals.first { it.currency == null }.total, 0.001)
    }

    @Test
    fun `周期边界`() {
        val list = listOf(
            expense("nov", 100.0, occurredAt = at("2026-11-02")),
            expense("sep", 50.0, occurredAt = at("2026-09-01")),
            expense("aug", 25.0, occurredAt = at("2026-08-31")),
            expense("lastyear", 10.0, occurredAt = at("2025-11-30")),
            expense("dec25", 5.0, occurredAt = at("2025-12-01")),
        )
        assertEquals(listOf("nov"), ExpenseStats.inPeriod(list, ExpensePeriod.THIS_MONTH, now, zone).map { it.id })
        assertEquals(
            setOf("nov", "sep"),
            ExpenseStats.inPeriod(list, ExpensePeriod.LAST_3_MONTHS, now, zone).map { it.id }.toSet(),
        )
        assertEquals(
            setOf("nov", "sep", "aug", "dec25"),
            ExpenseStats.inPeriod(list, ExpensePeriod.LAST_12_MONTHS, now, zone).map { it.id }.toSet(),
        )
        assertEquals(5, ExpenseStats.inPeriod(list, ExpensePeriod.ALL, now, zone).size)
    }

    @Test
    fun `按类别按卡按卡类型分组`() {
        val list = listOf(
            expense("a", 100.0, cardId = "c1", category = "PURCHASE"),
            expense("b", 50.0, cardId = "c1", category = "RECHARGE"),
            expense("c", 30.0, cardId = "c2", category = "MONTHLY"),
            expense("d", 20.0, cardId = null, category = "DATA"),
            expense("e", 10.0, cardId = "gone", category = "OTHER"),
            expense("f", 5.0, cardId = "c3", category = "OTHER"),
        )
        val summary = ExpenseStats.summarize(list, cards, ExpensePeriod.ALL, now, zone)

        assertEquals(6, summary.count)
        assertEquals(
            listOf(ExpenseCategory.PURCHASE, ExpenseCategory.RECHARGE, ExpenseCategory.MONTHLY, ExpenseCategory.DATA, ExpenseCategory.OTHER),
            summary.byCategory.map { it.category },
        )
        assertEquals(
            listOf("卡一", "卡三", "卡二", "已删除卡片", "未绑定"),
            summary.byCard.map { it.cardName },
        )
        assertEquals(
            listOf(CardKind.ESIM.name, CardKind.SIM.name, null),
            summary.byCardKind.map { it.cardKind },
        )
    }
}
