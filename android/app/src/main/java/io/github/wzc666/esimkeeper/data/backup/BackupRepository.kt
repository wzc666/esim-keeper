package io.github.wzc666.esimkeeper.data.backup

import io.github.wzc666.esimkeeper.data.sync.BindingRow
import io.github.wzc666.esimkeeper.data.sync.CardRow
import io.github.wzc666.esimkeeper.data.sync.CheckinRow
import io.github.wzc666.esimkeeper.data.sync.ExpenseRow
import io.github.wzc666.esimkeeper.data.sync.RuleRow
import io.github.wzc666.esimkeeper.data.sync.SyncCodec
import io.github.wzc666.esimkeeper.data.sync.toEntity
import io.github.wzc666.esimkeeper.data.sync.toRow
import androidx.room.withTransaction
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.sync.BackupCloudPullException
import io.github.wzc666.esimkeeper.data.sync.BackupCloud
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 备份仓库（N18）：五表全量 ⇄ 单条口令加密文本。
 * 格式与 /push 载荷同构（{v, records}），时间戳原样保留，恢复后 LWW 与云端自然对账。
 * v2 起包含 expenses；导入 v1 旧备份时保留本地费用，避免抹掉新数据。
 */
@Singleton
class BackupRepository @Inject constructor(
    private val db: EsimDatabase,
    private val cloud: BackupCloud,
) {

    /** 全量导出（明文 JSON，加密由 [BackupCodec] 包裹） */
    suspend fun export(): String = withContext(Dispatchers.IO) {
        val records = SyncCodec.merge(
            SyncCodec.encodeTable("cards", db.cardDao().allForSync().map { it.toRow(it.deviceId) }),
            SyncCodec.encodeTable("rules", db.ruleDao().allForSync().map { it.toRow(it.deviceId) }),
            SyncCodec.encodeTable("checkins", db.checkinDao().allForSync().map { it.toRow(it.deviceId) }),
            SyncCodec.encodeTable("bindings", db.bindingDao().allForSync().map { it.toRow(it.deviceId) }),
            SyncCodec.encodeTable("expenses", db.expenseDao().allForSync().map { it.toRow(it.deviceId) }),
        )
        buildJsonObject {
            put("v", 2)
            put("records", records)
        }.toString()
    }

    fun isSyncConfigured(): Boolean = cloud.configured()

    /** 计算导入预览（不写入、不触发同步）；已配置同步时先拉取云端 */
    suspend fun preview(json: String, mode: BackupImportMode): BackupImportPreview = withContext(Dispatchers.IO) {
        val parsed = parseBackup(json)
        withRemoteSnapshot { remote ->
            val local = localSnapshot()
            val plan = BackupMerger.plan(
                parsed.snapshot, local, remote, mode, System.currentTimeMillis(), includeExpenses = !parsed.isV1,
            )
            BackupImportPreview(plan.writeCount, plan.deleteCount)
        }
    }

    /**
     * 导入：先解析（任何写入之前）→ 已配置同步时在同步互斥锁内拉取云端（失败即中止）→
     * 单一数据库事务写入/删除标记 → 完成后触发一次上行同步。
     */
    suspend fun import(json: String, mode: BackupImportMode): BackupImportResult = withContext(Dispatchers.IO) {
        val parsed = parseBackup(json)
        val plan = withRemoteSnapshot { remote ->
            val local = localSnapshot()
            val p = BackupMerger.plan(
                parsed.snapshot, local, remote, mode, System.currentTimeMillis(), includeExpenses = !parsed.isV1,
            )
            db.withTransaction { applyPlan(p) }
            p
        }
        cloud.requestSync()
        BackupImportResult(plan.writeCount, plan.deleteCount)
    }

    private data class ParsedBackup(val snapshot: BackupSnapshot, val isV1: Boolean)

    private fun parseBackup(json: String): ParsedBackup {
        val root = try {
            SyncCodec.json.parseToJsonElement(json) as? kotlinx.serialization.json.JsonObject
        } catch (_: Exception) {
            null
        } ?: throw BackupCodec.BackupException("备份格式无效")
        val records = root["records"] as? JsonArray ?: throw BackupCodec.BackupException("备份格式无效")
        val decoded = try {
            SyncCodec.decode(records)
        } catch (_: Exception) {
            throw BackupCodec.BackupException("备份格式无效")
        }
        val version = (root["v"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: 1
        return ParsedBackup(snapshotOf(decoded), isV1 = version < 2)
    }

    private suspend fun <T> withRemoteSnapshot(block: suspend (BackupSnapshot) -> T): T {
        if (!cloud.configured()) return block(BackupSnapshot())
        return try {
            cloud.withCloudRecords { rows -> block(snapshotOf(rows)) }
        } catch (e: BackupCloudPullException) {
            throw BackupImportException("云端拉取失败，未做任何修改", e)
        }
    }

    private fun snapshotOf(rows: List<Pair<String, Any>>): BackupSnapshot = BackupSnapshot(
        cards = rows.filter { it.first == "cards" }.mapNotNull { it.second as? CardRow },
        rules = rows.filter { it.first == "rules" }.mapNotNull { it.second as? RuleRow },
        checkins = rows.filter { it.first == "checkins" }.mapNotNull { it.second as? CheckinRow },
        bindings = rows.filter { it.first == "bindings" }.mapNotNull { it.second as? BindingRow },
        expenses = rows.filter { it.first == "expenses" }.mapNotNull { it.second as? ExpenseRow },
    )

    private suspend fun localSnapshot(): BackupSnapshot = BackupSnapshot(
        cards = db.cardDao().allForSync().map { it.toRow(it.deviceId) },
        rules = db.ruleDao().allForSync().map { it.toRow(it.deviceId) },
        checkins = db.checkinDao().allForSync().map { it.toRow(it.deviceId) },
        bindings = db.bindingDao().allForSync().map { it.toRow(it.deviceId) },
        expenses = db.expenseDao().allForSync().map { it.toRow(it.deviceId) },
    )

    private suspend fun applyPlan(plan: BackupImportPlan) {
        for (w in plan.writes) {
            when (val row = w.row) {
                is CardRow -> db.cardDao().upsert(row.toEntity())
                is RuleRow -> db.ruleDao().upsertAll(listOf(row.toEntity()))
                is CheckinRow -> db.checkinDao().upsert(row.toEntity())
                is BindingRow -> db.bindingDao().upsert(row.toEntity())
                is ExpenseRow -> db.expenseDao().upsert(row.toEntity())
            }
        }
    }
}
