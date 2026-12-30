package io.github.wzc666.esimkeeper.data.sync

import kotlinx.serialization.json.JsonArray

/** 纯函数：上行批次切分。无内容时返回空表（不发空 records，服务端 400）。 */
fun buildBatches(
    cards: List<CardRow>,
    rules: List<RuleRow>,
    checkins: List<CheckinRow>,
    bindings: List<BindingRow>,
    expenses: List<ExpenseRow>,
): List<JsonArray> {
    val all = SyncCodec.merge(
        SyncCodec.encodeTable("cards", cards),
        SyncCodec.encodeTable("rules", rules),
        SyncCodec.encodeTable("checkins", checkins),
        SyncCodec.encodeTable("bindings", bindings),
        SyncCodec.encodeTable("expenses", expenses),
    )
    if (all.isEmpty()) return emptyList()
    if (all.size <= 200) return listOf(all)
    return all.chunked(200).map { JsonArray(it) }
}
