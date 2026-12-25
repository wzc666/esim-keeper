package io.github.wzc666.esimkeeper.data.sync

import io.github.wzc666.esimkeeper.data.db.BindingEntity
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 同步线上格式（worker/src/index.ts TABLE_COLUMNS 一一对应）。
 * 布尔按 SQLite 口径存 0/1。
 */
@Serializable
data class CardRow(
    val id: String,
    val name: String,
    val number: String? = null,
    val carrier: String? = null,
    val ussdCode: String? = null,
    val regionIso: String? = null,
    val tolerance: String = "MID",
    val note: String = "",
    val status: String = "ACTIVE",
    val archivedAt: Long? = null,
    val zeroBalanceSinceEpochDay: Long? = null,
    val updatedAt: Long,
    val deviceId: String = "",
    val deletedAt: Long? = null,
    val cardKind: String? = null,
)

@Serializable
data class RuleRow(
    val id: String,
    val cardId: String,
    val type: String,
    val effectiveActivity: String? = null,
    val cycleDays: Int? = null,
    val expiryEpochDay: Long? = null,
    val startBasis: String? = null,
    val activateDeadlineEpochDay: Long? = null,
    val tiers: String? = null,
    val balanceMin: Double? = null,
    val zeroBalanceMonths: Int? = null,
    val windowDays: Int? = null,
    val baselineUnknown: Int = 0,
    val remindStartOverrideDays: Int? = null,
    val sourceUrl: String? = null,
    val verifiedAt: Long? = null,
    val updatedAt: Long,
    val deviceId: String = "",
    val deletedAt: Long? = null,
)

@Serializable
data class CheckinRow(
    val id: String,
    val cardId: String,
    val ruleId: String? = null,
    val kind: String,
    val occurredAt: Long,
    val amount: Double? = null,
    val newExpiryEpochDay: Long? = null,
    val prevExpiryEpochDay: Long? = null,
    val newBalance: Double? = null,
    val note: String = "",
    val revokedAt: Long? = null,
    val deviceId: String = "",
    val updatedAt: Long,
)

@Serializable
data class BindingRow(
    val id: String,
    val cardId: String,
    val service: String,
    val accountHint: String = "",
    val status: String = "BOUND",
    val handledAt: Long? = null,
    val updatedAt: Long,
    val deviceId: String = "",
    val deletedAt: Long? = null,
)

@Serializable
data class ExpenseRow(
    val id: String,
    val cardId: String? = null,
    val category: String,
    val amount: Double,
    val currency: String? = null,
    val occurredAt: Long,
    val note: String = "",
    val sourceCheckinId: String? = null,
    val updatedAt: Long,
    val deviceId: String = "",
    val deletedAt: Long? = null,
)

// ---- 实体 ↔ 行 ----

fun CardEntity.toRow(deviceId: String) = CardRow(
    id, name, number, carrier, ussdCode, regionIso, tolerance, note, status,
    archivedAt, zeroBalanceSinceEpochDay, updatedAt, deviceId, deletedAt, cardKind,
)

fun CardRow.toEntity() = CardEntity(
    id, name, number, carrier, ussdCode, regionIso, tolerance, note, status,
    archivedAt, zeroBalanceSinceEpochDay, updatedAt, deviceId, deletedAt, cardKind,
)

fun RuleEntity.toRow(deviceId: String) = RuleRow(
    id, cardId, type, effectiveActivity, cycleDays, expiryEpochDay, startBasis,
    activateDeadlineEpochDay, tiers, balanceMin, zeroBalanceMonths, windowDays,
    if (baselineUnknown) 1 else 0, remindStartOverrideDays, sourceUrl, verifiedAt,
    updatedAt, deviceId, deletedAt,
)

fun RuleRow.toEntity() = RuleEntity(
    id, cardId, type, effectiveActivity, cycleDays, expiryEpochDay, startBasis,
    activateDeadlineEpochDay, tiers, balanceMin, zeroBalanceMonths, windowDays,
    baselineUnknown != 0, remindStartOverrideDays, sourceUrl, verifiedAt,
    updatedAt, deviceId, deletedAt,
)

fun CheckinEntity.toRow(deviceId: String) = CheckinRow(
    id, cardId, ruleId, kind, occurredAt, amount, newExpiryEpochDay, prevExpiryEpochDay,
    newBalance, note, revokedAt, deviceId, updatedAt,
)

fun CheckinRow.toEntity() = CheckinEntity(
    id, cardId, ruleId, kind, occurredAt, amount, newExpiryEpochDay, prevExpiryEpochDay,
    newBalance, note, revokedAt, deviceId, updatedAt,
)

fun BindingEntity.toRow(deviceId: String) = BindingRow(
    id, cardId, service, accountHint, status, handledAt, updatedAt, deviceId, deletedAt,
)

fun BindingRow.toEntity() = BindingEntity(
    id, cardId, service, accountHint, status, handledAt, updatedAt, deviceId, deletedAt,
)

fun ExpenseEntity.toRow(deviceId: String) = ExpenseRow(
    id, cardId, category, amount, currency, occurredAt, note, sourceCheckinId,
    updatedAt, deviceId, deletedAt,
)

fun ExpenseRow.toEntity() = ExpenseEntity(
    id, cardId, category, amount, currency, occurredAt, note, sourceCheckinId,
    updatedAt, deviceId, deletedAt,
)

// ---- 信封编解码（{table, row}） ----

object SyncCodec {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** 按表打包（类型化，避免运行时 serializer 查找） */
    inline fun <reified T : Any> encodeTable(table: String, rows: List<T>): JsonArray =
        buildJsonArray {
            val ser = serializer<T>()
            for (row in rows) {
                add(buildJsonObject {
                    put("table", table)
                    put("row", json.encodeToJsonElement(ser, row))
                })
            }
        }

    /** 多表合并为一个 records 数组 */
    fun merge(vararg arrays: JsonArray): JsonArray {
        val all = mutableListOf<JsonElement>()
        arrays.forEach { all.addAll(it) }
        return JsonArray(all)
    }

    /** pull 返回的 records[] 解码为 (table, row DTO) */
    fun decode(records: JsonArray): List<Pair<String, Any>> = records.mapNotNull { el ->
        val obj = el as? JsonObject ?: return@mapNotNull null
        val table = (obj["table"] as? JsonPrimitive)?.content ?: return@mapNotNull null
        val row = obj["row"] as? JsonObject ?: return@mapNotNull null
        val decoded: Any = when (table) {
            "cards" -> json.decodeFromJsonElement(CardRow.serializer(), row)
            "rules" -> json.decodeFromJsonElement(RuleRow.serializer(), row)
            "checkins" -> json.decodeFromJsonElement(CheckinRow.serializer(), row)
            "bindings" -> json.decodeFromJsonElement(BindingRow.serializer(), row)
            "expenses" -> json.decodeFromJsonElement(ExpenseRow.serializer(), row)
            else -> return@mapNotNull null
        }
        table to decoded
    }
}
