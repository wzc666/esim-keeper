package io.github.wzc666.esimkeeper.domain.sync

/**
 * 同步记录信封：任意表行的通用外壳。
 * merge 决策只依赖 (table, id, updatedAt)；payload 由实现层随记录携带。
 */
data class SyncRecord(
    val table: String,
    val id: String,
    val updatedAt: Long,
    val deviceId: String = "",
    val deletedAt: Long? = null,
)

data class MergeResult(
    /** 本地比云端新（或云端缺失）→ 需要上行 */
    val toPush: List<SyncRecord>,
    /** 云端比本地新（或本地缺失）→ 需要落到本地 */
    val toApply: List<SyncRecord>,
)

data class SyncOutcome(
    /** 本次上行数 / 落数 */
    val pushed: Int,
    val applied: Int,
    /** 合并后本地视图 */
    val merged: Map<Pair<String, String>, SyncRecord>,
)

/**
 * 同步引擎纯函数：
 * - LWW 按 updatedAt（同刻保本地）
 * - 软删传播：deletedAt 不参与比较，记录本身 LWW 后按 deletedAt 判可见
 * - 探针/断网重放不重复：上行队列按 (table,id) 去重，水位单调不减
 */
object SyncEngine {

    fun key(r: SyncRecord) = r.table to r.id

    /** 本地 ↔ 云端对账：返回上行/下行两个方向的差集 */
    fun merge(local: List<SyncRecord>, remote: List<SyncRecord>): MergeResult {
        val localMap = local.associateBy(::key)
        val remoteMap = remote.associateBy(::key)

        val toPush = localMap.filter { (k, l) ->
            val r = remoteMap[k]
            r == null || l.updatedAt > r.updatedAt
        }.values.toList()

        val toApply = remoteMap.filter { (k, r) ->
            val l = localMap[k]
            l == null || r.updatedAt > l.updatedAt
        }.values.toList()

        return MergeResult(toPush, toApply)
    }

    /** 应用下行后的本地视图（幂等：重复应用同一条不产生变化） */
    fun applyMerged(local: List<SyncRecord>, incoming: List<SyncRecord>): Map<Pair<String, String>, SyncRecord> {
        val map = local.associateBy(::key).toMutableMap()
        for (r in incoming) {
            val cur = map[key(r)]
            // 幂等：仅当确实更新才覆盖
            if (cur == null || r.updatedAt > cur.updatedAt) map[key(r)] = r
        }
        return map
    }

    /** 水位前进：单调不减 */
    fun advanceWatermark(current: Long, pulledMax: Long?): Long =
        if (pulledMax == null) current else maxOf(current, pulledMax)

    /** 断网重放队列：按 (table,id) 去重，新版本替换旧版本 */
    fun enqueue(pending: List<SyncRecord>, newRecords: List<SyncRecord>): List<SyncRecord> {
        val map = pending.associateBy(::key).toMutableMap()
        for (r in newRecords) {
            val cur = map[key(r)]
            if (cur == null || r.updatedAt > cur.updatedAt) map[key(r)] = r
        }
        return map.values.toList()
    }
}
