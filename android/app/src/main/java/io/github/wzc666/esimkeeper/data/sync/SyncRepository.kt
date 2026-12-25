package io.github.wzc666.esimkeeper.data.sync

import io.github.wzc666.esimkeeper.data.DeviceIdProvider
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.sync.SyncEngine
import io.github.wzc666.esimkeeper.domain.sync.SyncRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import java.io.IOException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

data class SyncResult(val pushed: Int, val applied: Int)

/**
 * 同步编排：
 * 全量 pull → SyncEngine 对账 → 远端新者条件落库（幂等）→ 本地新者分批上行。
 * 数据量级小（单用户），全量对账最稳；水位仅用于记录，不裁剪。
 */
@Singleton
class SyncRepository @Inject constructor(
    private val db: EsimDatabase,
    private val client: SyncClient,
    private val prefs: SyncPrefs,
    private val deviceIds: DeviceIdProvider,
) {

    private val provider: () -> SyncConfig = { prefs.config() }

    /** 进程内互斥：并发触发时排队执行，后来者拿锁后仍会完整跑一次 */
    private val mutex = Mutex()

    /**
     * 连接测试：/health 成功后用当前 Token 发一个轻量只读鉴权探测（GET /pull?since=很大值）。
     * 不写云端/本机，不改同步水位、通知水位与 lastResult。
     */
    suspend fun testConnection(): String = withContext(Dispatchers.IO) {
        prefs.config().problem?.let { return@withContext it.message }
        try {
            val info = client.health()
            client.pull(since = AUTH_PROBE_SINCE)
            "连接正常 · 服务器时间 ${info.serverTime}"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            connectionErrorMessage(e)
        }
    }

    suspend fun sync(): SyncResult {
        prefs.config().problem?.let { throw SyncException(it.message, 0) }
        mutex.lock()
        try {
            return doSync()
        } finally {
            mutex.unlock()
        }
    }

    /**
     * 在同步互斥锁内拉取云端并执行 [block]（备份导入用）：
     * 防止拉取与写入之间被并发同步覆盖；拉取失败抛 [BackupCloudPullException]。
     */
    suspend fun <T> withLockedRemote(block: suspend (List<Pair<String, Any>>) -> T): T {
        mutex.lock()
        try {
            val remote = try {
                withContext(Dispatchers.IO) {
                    val pull = client.pull(since = 0)
                    SyncCodec.decode(pull.records)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw BackupCloudPullException(e)
            }
            return block(remote)
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun doSync(): SyncResult = withContext(Dispatchers.IO) {
        val deviceId = deviceIds.id

        // 1) 全量拉取
        val pull = client.pull(since = 0)
        val remoteRecords = SyncCodec.decode(pull.records)

        // 旧版本归档/软删/撤销未推进 updatedAt：用远端较新字段 + 本地 tombstone 状态回填一次
        backfillTombstones(remoteRecords)

        // 2) 本地快照 → SyncRecord 视图
        val localCards = db.cardDao().allForSync()
        val localRules = db.ruleDao().allForSync()
        val localCheckins = db.checkinDao().allForSync()
        val localBindings = db.bindingDao().allForSync()
        val localExpenses = db.expenseDao().allForSync()

        fun record(table: String, id: String, updatedAt: Long, deletedAt: Long?) =
            SyncRecord(table, id, updatedAt, deviceId, deletedAt)

        val localSnapshot = buildList {
            localCards.forEach { add(record("cards", it.id, it.updatedAt, it.deletedAt)) }
            localRules.forEach { add(record("rules", it.id, it.updatedAt, it.deletedAt)) }
            localCheckins.forEach { add(record("checkins", it.id, it.updatedAt, null)) }
            localBindings.forEach { add(record("bindings", it.id, it.updatedAt, it.deletedAt)) }
            localExpenses.forEach { add(record("expenses", it.id, it.updatedAt, it.deletedAt)) }
        }
        val remoteSnapshot = remoteRecords.map { (table, row) ->
            when (row) {
                is CardRow -> record(table, row.id, row.updatedAt, row.deletedAt)
                is RuleRow -> record(table, row.id, row.updatedAt, row.deletedAt)
                is CheckinRow -> record(table, row.id, row.updatedAt, null)
                is BindingRow -> record(table, row.id, row.updatedAt, row.deletedAt)
                is ExpenseRow -> record(table, row.id, row.updatedAt, row.deletedAt)
                else -> throw SyncException("unknown row type")
            }
        }

        // 3) 对账
        val merge = SyncEngine.merge(localSnapshot, remoteSnapshot)
        val applyKeys = merge.toApply.map { it.table to it.id }.toSet()

        // 4) 远端新者条件落库（幂等）
        var applied = 0
        for ((table, row) in remoteRecords) {
            if ((table to rowIdOf(row)) !in applyKeys) continue
            applyRow(table, row)
            applied++
        }

        // 5) 本地新者分批上行（≤200/批，与 worker MAX_PUSH 对齐）
        val pushIds = merge.toPush.map { it.table to it.id }.toSet()
        val pushCards = localCards.filter { ("cards" to it.id) in pushIds }.map { it.toRow(deviceId) }
        val pushRules = localRules.filter { ("rules" to it.id) in pushIds }.map { it.toRow(deviceId) }
        val pushCheckins = localCheckins.filter { ("checkins" to it.id) in pushIds }.map { it.toRow(deviceId) }
        val pushBindings = localBindings.filter { ("bindings" to it.id) in pushIds }.map { it.toRow(deviceId) }
        val pushExpenses = localExpenses.filter { ("expenses" to it.id) in pushIds }.map { it.toRow(deviceId) }

        var pushed = 0
        val batches = buildBatches(pushCards, pushRules, pushCheckins, pushBindings, pushExpenses)
        for (batch in batches) {
            pushed += client.push(buildJsonObject { put("records", batch) })
        }

        prefs.lastResult = "已上传 $pushed 条 · 已写入 $applied 条"
        prefs.lastSyncAt = System.currentTimeMillis()
        SyncResult(pushed, applied)
    }

    private fun rowIdOf(row: Any): String = when (row) {
        is CardRow -> row.id
        is RuleRow -> row.id
        is CheckinRow -> row.id
        is BindingRow -> row.id
        is ExpenseRow -> row.id
        else -> throw SyncException("unknown row type")
    }

    /**
     * 一次性回填历史 tombstone：旧版 DAO 在归档/软删/撤销时没推进 updatedAt，
     * 本地与云端同刻导致永远不上行。保留本地删除/归档状态，其余字段取远端较新值，
     * 再把 updatedAt 推到远端之后，让正常 LWW 完成上行。
     */
    private suspend fun backfillTombstones(remoteRecords: List<Pair<String, Any>>) {
        if (prefs.tombstoneBackfillDone) return
        val remote = remoteRecords.associateBy { (table, row) -> table to rowIdOf(row) }
        val now = System.currentTimeMillis()

        db.cardDao().allForSync()
            .filter { it.status == CardStatus.ARCHIVED.name || it.deletedAt != null }
            .forEach { local ->
                db.cardDao().upsert(local.backfilledTombstone(remote["cards" to local.id] as? CardRow, now))
            }
        db.ruleDao().allForSync()
            .filter { it.deletedAt != null }
            .forEach { local ->
                db.ruleDao().upsertAll(
                    listOf(local.backfilledTombstone(remote["rules" to local.id] as? RuleRow, now)),
                )
            }
        db.checkinDao().allForSync()
            .filter { it.revokedAt != null }
            .forEach { local ->
                db.checkinDao().upsert(
                    local.backfilledTombstone(remote["checkins" to local.id] as? CheckinRow, now),
                )
            }
        prefs.tombstoneBackfillDone = true
    }

    /** 条件落库：仅当远端确实更新（Room upsert 幂等，但保持显式 LWW 检查） */
    private suspend fun applyRow(table: String, row: Any) {
        when (row) {
            is CardRow -> {
                val cur = db.cardDao().getById(row.id)
                if (cur == null || cur.updatedAt < row.updatedAt) db.cardDao().upsert(row.toEntity())
            }

            is RuleRow -> {
                val cur = db.ruleDao().byId(row.id)
                if (cur == null || cur.updatedAt < row.updatedAt) db.ruleDao().upsertAll(listOf(row.toEntity()))
            }

            is CheckinRow -> {
                val cur = db.checkinDao().byId(row.id)
                if (cur == null || cur.updatedAt < row.updatedAt) db.checkinDao().upsert(row.toEntity())
            }

            is BindingRow -> {
                val cur = db.bindingDao().byId(row.id)
                if (cur == null || cur.updatedAt < row.updatedAt) db.bindingDao().upsert(row.toEntity())
            }

            is ExpenseRow -> {
                val cur = db.expenseDao().byId(row.id)
                if (cur == null || cur.updatedAt < row.updatedAt) db.expenseDao().upsert(row.toEntity())
            }
        }
    }

    companion object {
        /** 鉴权探测用的极大 since：只读、返回空集，不触碰任何水位 */
        const val AUTH_PROBE_SINCE = 9_999_999_999_999L

        fun connectionErrorMessage(e: Throwable): String = when {
            e is SyncException && (e.code == 401 || e.code == 403) ->
                "服务器可访问，但 Token 不正确"
            e is SyncException && e.code > 0 -> "连接失败：HTTP ${e.code}"
            e is SyncException -> e.message?.takeIf { it.isNotBlank() } ?: "连接失败：配置无效"
            e is IOException -> "连接失败：网络异常（${e.javaClass.simpleName}）"
            else -> "连接失败：${e.javaClass.simpleName}"
        }

        fun syncErrorMessage(e: Throwable): String = when {
            e is SyncException && e.code == 0 ->
                e.message?.takeIf { it.isNotBlank() } ?: "同步配置无效"
            e is SyncException && e.code > 0 -> "同步失败：HTTP ${e.code}"
            e is IOException -> "同步失败：网络异常（${e.javaClass.simpleName}）"
            else -> "同步失败：${e.javaClass.simpleName}"
        }
    }

}
/** 历史 tombstone 回填：保留本地删除/归档语义，其余字段优先远端较新版本。 */
internal fun CardEntity.backfilledTombstone(remote: CardRow?, now: Long): CardEntity {
    val base = if (remote != null && remote.updatedAt >= updatedAt) remote.toEntity() else this
    return base.copy(
        status = this.status,
        archivedAt = this.archivedAt,
        deletedAt = this.deletedAt,
        updatedAt = maxOf(now, (remote?.updatedAt ?: 0L) + 1),
    )
}

internal fun RuleEntity.backfilledTombstone(remote: RuleRow?, now: Long): RuleEntity {
    val base = if (remote != null && remote.updatedAt >= updatedAt) remote.toEntity() else this
    return base.copy(
        deletedAt = this.deletedAt,
        updatedAt = maxOf(now, (remote?.updatedAt ?: 0L) + 1),
    )
}

internal fun CheckinEntity.backfilledTombstone(remote: CheckinRow?, now: Long): CheckinEntity {
    val base = if (remote != null && remote.updatedAt >= updatedAt) remote.toEntity() else this
    return base.copy(
        revokedAt = this.revokedAt,
        updatedAt = maxOf(now, (remote?.updatedAt ?: 0L) + 1),
    )
}

/** 纯函数：上行批次切分。无内容时返回空表（不发空 records，服务端 400）。 */
internal fun buildBatches(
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
