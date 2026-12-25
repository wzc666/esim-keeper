package io.github.wzc666.esimkeeper.data.sync

import io.github.wzc666.esimkeeper.data.DeviceIdProvider
import io.github.wzc666.esimkeeper.data.TiersCodec
import io.github.wzc666.esimkeeper.data.db.BindingEntity
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.Tier
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 编解码门禁：实体 → 线上 JSON → 实体 roundtrip 全字段保真。 */
class SyncCodecTest {

    companion object {
        private const val DEV = "pixel-6a"
    }

    @Test
    fun cardRoundtrip() {
        val e = CardEntity(
            id = "c1", name = "测试卡", number = "+85212345678", carrier = "3HK",
            ussdCode = "*122#", regionIso = "HK", tolerance = "LOW", note = "备注",
            status = "ACTIVE", archivedAt = 123L, zeroBalanceSinceEpochDay = 456L,
            updatedAt = 789L, deviceId = DEV, deletedAt = null, cardKind = "SIM",
        )
        val back = e.toRow(DEV).let { encodeDecode("cards", it) as CardRow }.toEntity()
        assertEquals(e, back)
    }

    @Test
    fun ruleRoundtrip_inclTiersAndBoolean() {
        val tiers = TiersCodec.encode(listOf(Tier(20.0, 30), Tier(500.0, 730)))
        val e = RuleEntity(
            id = "r1", cardId = "c1", type = "RECHARGE", effectiveActivity = "RECHARGE_ONLY",
            cycleDays = null, expiryEpochDay = 20000L, startBasis = "ACTIVATION",
            activateDeadlineEpochDay = null, tiers = tiers, balanceMin = 20.0,
            zeroBalanceMonths = 3, windowDays = 365, baselineUnknown = true,
            remindStartOverrideDays = 45, sourceUrl = "https://example.com", verifiedAt = 1L,
            updatedAt = 100L, deviceId = DEV, deletedAt = null,
        )
        val back = e.toRow(DEV).let { encodeDecode("rules", it) as RuleRow }.toEntity()
        assertEquals(e, back)
        assertTrue(back!!.baselineUnknown) // 布尔经 0/1 往返保真
        assertEquals(tiers, back.tiers)
    }

    @Test
    fun checkinRoundtrip() {
        val e = CheckinEntity(
            id = "k1", cardId = "c1", ruleId = "r1", kind = "RECHARGE", occurredAt = 999L,
            amount = 50.0, newExpiryEpochDay = 20180L, prevExpiryEpochDay = 20000L,
            newBalance = 60.0, note = "充值", revokedAt = null, deviceId = DEV, updatedAt = 999L,
        )
        val back = e.toRow(DEV).let { encodeDecode("checkins", it) as CheckinRow }.toEntity()
        assertEquals(e, back)
    }

    @Test
    fun bindingRoundtrip() {
        val e = BindingEntity(
            id = "b1", cardId = "c1", service = "汇丰", accountHint = "hk", status = "BOUND",
            handledAt = null, updatedAt = 5L, deviceId = DEV, deletedAt = null,
        )
        val back = e.toRow(DEV).let { encodeDecode("bindings", it) as BindingRow }.toEntity()
        assertEquals(e, back)
    }

    @Test
    fun expenseRoundtrip() {
        val e = ExpenseEntity(
            id = "e1", cardId = "c1", category = "RECHARGE", amount = 50.0, currency = "HKD",
            occurredAt = 999L, note = "充值", sourceCheckinId = "k1", updatedAt = 999L,
            deviceId = DEV, deletedAt = null,
        )
        val back = e.toRow(DEV).let { encodeDecode("expenses", it) as ExpenseRow }.toEntity()
        assertEquals(e, back)
    }

    @Test
    fun encodeTableThenDecodeMixed() {
        val rows = listOf(
            CardRow(id = "c1", name = "A", updatedAt = 1),
            CardRow(id = "c2", name = "B", updatedAt = 2),
        )
        val encoded = SyncCodec.encodeTable("cards", rows)
        val decoded = SyncCodec.decode(encoded)
        assertEquals(2, decoded.size)
        assertEquals("cards", decoded.first().first)
        assertEquals(1L, (decoded.first().second as CardRow).updatedAt)
    }

    private fun encodeDecode(table: String, row: Any): Any {
        val arr = when (row) {
            is CardRow -> SyncCodec.encodeTable(table, listOf(row))
            is RuleRow -> SyncCodec.encodeTable(table, listOf(row))
            is CheckinRow -> SyncCodec.encodeTable(table, listOf(row))
            is BindingRow -> SyncCodec.encodeTable(table, listOf(row))
            is ExpenseRow -> SyncCodec.encodeTable(table, listOf(row))
            else -> throw IllegalArgumentException()
        }
        // 走真实 JSON 字符串再回来，验证线上格式可序列化
        val text = arr.toString()
        val reparsed = kotlinx.serialization.json.Json.parseToJsonElement(text).jsonArray
        return SyncCodec.decode(reparsed).first().second
    }
}
