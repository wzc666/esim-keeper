package io.github.wzc666.esimkeeper.domain.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 同步引擎门禁：LWW / 软删传播 / 幂等 / 重放去重 / 水位单调。 */
class SyncEngineTest {

    private fun rec(table: String = "cards", id: String = "a", ts: Long = 100, deleted: Long? = null) =
        SyncRecord(table, id, updatedAt = ts, deviceId = "dev", deletedAt = deleted)

    @Test
    fun localNewer_isPushed_remoteNewer_isApplied() {
        val local = listOf(rec(ts = 200))
        val remote = listOf(rec(id = "b", ts = 300))
        val m = SyncEngine.merge(local, remote)
        // 云端缺 a → 上行；本地缺 b → 下行
        assertEquals(listOf("a"), m.toPush.map { it.id })
        assertEquals(listOf("b"), m.toApply.map { it.id })
    }

    @Test
    fun lww_byUpdatedAt_sameTsKeepsLocal() {
        val local = listOf(rec(ts = 500))
        val remote = listOf(rec(ts = 500))
        val m = SyncEngine.merge(local, remote)
        assertTrue(m.toPush.isEmpty())
        assertTrue(m.toApply.isEmpty())
    }

    @Test
    fun conflict_remoteNewerWins() {
        val local = listOf(rec(ts = 200))
        val remote = listOf(rec(ts = 900))
        val m = SyncEngine.merge(local, remote)
        assertTrue(m.toPush.isEmpty())
        assertEquals(900L, m.toApply.first().updatedAt)
    }

    @Test
    fun deletedRecordTravelsLikeAnyOther() {
        // 软删随 LWW 传播：云端删除记录的 updatedAt 更新 → 下行覆盖本地
        val local = listOf(rec(ts = 100))
        val remote = listOf(rec(ts = 500, deleted = 500))
        val m = SyncEngine.merge(local, remote)
        assertEquals(500L, m.toApply.first().deletedAt)
    }

    @Test
    fun applyMerged_isIdempotent() {
        val local = listOf(rec(ts = 100))
        val incoming = listOf(rec(ts = 300), rec(ts = 300)) // 同条重复
        val merged = SyncEngine.applyMerged(local, incoming)
        assertEquals(1, merged.size)
        assertEquals(300L, merged.values.first().updatedAt)
        // 旧版本不再覆盖新版本
        val older = SyncEngine.applyMerged(merged.values.toList(), listOf(rec(ts = 100)))
        assertEquals(300L, older.values.first().updatedAt)
    }

    @Test
    fun replayQueue_dedupesAndReplaces() {
        val pending = listOf(rec(ts = 100))
        val next = SyncEngine.enqueue(pending, listOf(rec(ts = 300), rec(id = "c", ts = 50)))
        assertEquals(2, next.size) // a(更新) + c(新增)
        assertEquals(300L, next.first { it.id == "a" }.updatedAt)
        // 再来一条更旧的 a 不回退
        val after = SyncEngine.enqueue(next, listOf(rec(ts = 200)))
        assertEquals(300L, after.first { it.id == "a" }.updatedAt)
    }

    @Test
    fun watermarkNeverDecreases() {
        assertEquals(500L, SyncEngine.advanceWatermark(500, 300))
        assertEquals(700L, SyncEngine.advanceWatermark(500, 700))
        assertEquals(500L, SyncEngine.advanceWatermark(500, null))
    }
}
