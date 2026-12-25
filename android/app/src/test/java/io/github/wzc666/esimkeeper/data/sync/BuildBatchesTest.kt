package io.github.wzc666.esimkeeper.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回归：全量对账后无可上行内容时，不得产出空 records 批次
 * （空批次 POST /push → 服务端 400「records[] required」→ 首次同步后每次都报「同步失败」）。
 */
class BuildBatchesTest {

    @Test
    fun `全部为空时不产生批次`() {
        val batches = buildBatches(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(batches.isEmpty())
    }

    @Test
    fun `有内容时产出单批`() {
        val card = CardRow(id = "c1", name = "测试", updatedAt = 1L)
        val batches = buildBatches(listOf(card), emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(1, batches.size)
        assertEquals(1, batches[0].size)
    }

    @Test
    fun `费用记录进入同一批次`() {
        val expense = ExpenseRow(
            id = "e1", category = "PURCHASE", amount = 120.0, currency = "HKD",
            occurredAt = 1L, updatedAt = 1L,
        )
        val batches = buildBatches(emptyList(), emptyList(), emptyList(), emptyList(), listOf(expense))
        assertEquals(1, batches.size)
        assertEquals(1, batches[0].size)
    }
}
