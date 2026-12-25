package io.github.wzc666.esimkeeper.data.backup

import io.github.wzc666.esimkeeper.data.sync.BindingRow
import io.github.wzc666.esimkeeper.data.sync.CardRow
import io.github.wzc666.esimkeeper.data.sync.CheckinRow
import io.github.wzc666.esimkeeper.data.sync.ExpenseRow
import io.github.wzc666.esimkeeper.data.sync.RuleRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 纯函数：备份 + 本机 + 云端 → 要写入/删除的记录。 */
class BackupMergerTest {

    private fun card(id: String, updatedAt: Long, name: String = "卡$id", deletedAt: Long? = null) =
        CardRow(id = id, name = name, updatedAt = updatedAt, deletedAt = deletedAt)

    private fun rule(id: String, cardId: String = "c1", updatedAt: Long, deletedAt: Long? = null) =
        RuleRow(id = id, cardId = cardId, type = "RECHARGE", updatedAt = updatedAt, deletedAt = deletedAt)

    private fun checkin(id: String, cardId: String = "c1", updatedAt: Long, revokedAt: Long? = null) =
        CheckinRow(id = id, cardId = cardId, kind = "ACTIVITY", occurredAt = 1, updatedAt = updatedAt, revokedAt = revokedAt)

    private fun binding(id: String, cardId: String = "c1", updatedAt: Long, deletedAt: Long? = null) =
        BindingRow(id = id, cardId = cardId, service = "银行", updatedAt = updatedAt, deletedAt = deletedAt)

    private fun expense(id: String, updatedAt: Long, deletedAt: Long? = null) =
        ExpenseRow(id = id, category = "PURCHASE", amount = 10.0, occurredAt = 1, updatedAt = updatedAt, deletedAt = deletedAt)

    private fun writesByTable(plan: BackupImportPlan) =
        plan.writes.groupBy({ it.table }, { it.row })

    @Test
    fun fillMissing_insertsOnlyIdsAbsentFromLocalAndCloud_preservesUpdatedAt() {
        val backup = BackupSnapshot(
            cards = listOf(card("c1", 10), card("c2", 20)),
            rules = listOf(rule("r1", updatedAt = 30)),
            checkins = listOf(checkin("k1", updatedAt = 40)),
            bindings = listOf(binding("b1", updatedAt = 50)),
            expenses = listOf(expense("e1", updatedAt = 60)),
        )
        val local = BackupSnapshot(cards = listOf(card("c1", 99, name = "本机")))
        val remote = BackupSnapshot(bindings = listOf(binding("b1", updatedAt = 88)))

        val plan = BackupMerger.plan(backup, local, remote, BackupImportMode.FILL_MISSING, 1000)

        assertEquals(4, plan.writeCount)
        assertEquals(0, plan.deleteCount)
        val byTable = writesByTable(plan)
        assertEquals(listOf("c2"), (byTable["cards"] ?: emptyList()).map { (it as CardRow).id })
        assertEquals(20L, (byTable["cards"]!!.single() as CardRow).updatedAt)
        assertEquals(listOf("r1"), byTable["rules"]!!.map { (it as RuleRow).id })
        assertEquals(listOf("k1"), byTable["checkins"]!!.map { (it as CheckinRow).id })
        assertTrue(byTable["bindings"].isNullOrEmpty())
        assertEquals(listOf("e1"), byTable["expenses"]!!.map { (it as ExpenseRow).id })
    }

    @Test
    fun fillMissing_deletedLocalRecordsCountAsExisting_andDoNotResurrect() {
        val backup = BackupSnapshot(
            cards = listOf(card("c1", 10)),
            checkins = listOf(checkin("k1", updatedAt = 20)),
        )
        val local = BackupSnapshot(
            cards = listOf(card("c1", 5, deletedAt = 5)),
            checkins = listOf(checkin("k1", updatedAt = 6, revokedAt = 6)),
        )
        val plan = BackupMerger.plan(backup, local, null, BackupImportMode.FILL_MISSING, 1000)
        assertTrue(plan.writes.isEmpty())
        assertEquals(0, plan.writeCount)
    }

    @Test
    fun overwrite_writesBackupRowsWithUpdatedAtWinningOverNowLocalAndCloud() {
        val now = 1000L
        val backup = BackupSnapshot(cards = listOf(card("c1", 10, name = "备份")))
        val local = BackupSnapshot(cards = listOf(card("c1", 500, name = "本机")))
        val remote = BackupSnapshot(cards = listOf(card("c1", 2000, name = "云端")))

        val plan = BackupMerger.plan(backup, local, remote, BackupImportMode.OVERWRITE, now)

        val written = writesByTable(plan)["cards"]!!.single() as CardRow
        assertEquals("备份", written.name)
        assertEquals(2001L, written.updatedAt) // max(1000, 500+1, 2000+1)
        assertEquals(1, plan.writeCount)
        assertEquals(0, plan.deleteCount)
    }

    @Test
    fun overwrite_usesNowWhenNoLocalOrCloudVersion() {
        val backup = BackupSnapshot(cards = listOf(card("c1", 10)))
        val plan = BackupMerger.plan(backup, BackupSnapshot(), null, BackupImportMode.OVERWRITE, 5000)
        assertEquals(5000L, (writesByTable(plan)["cards"]!!.single() as CardRow).updatedAt)
    }

    @Test
    fun overwrite_marksLocalAndCloudOnlyRecordsDeleted_withWinningUpdatedAt() {
        val now = 5L
        val backup = BackupSnapshot(cards = listOf(card("keep", 10)))
        val local = BackupSnapshot(
            cards = listOf(card("keep", 10), card("localOnly", 20)),
            checkins = listOf(checkin("kLocal", updatedAt = 30)),
        )
        val remote = BackupSnapshot(
            cards = listOf(card("keep", 10), card("cloudOnly", 40)),
            checkins = listOf(checkin("kCloud", updatedAt = 50)),
        )

        val plan = BackupMerger.plan(backup, local, remote, BackupImportMode.OVERWRITE, now)
        assertEquals(1, plan.writeCount)
        assertEquals(4, plan.deleteCount)

        val cards = writesByTable(plan)["cards"]!!.map { it as CardRow }.associateBy { it.id }
        assertEquals(null, cards["keep"]!!.deletedAt)
        assertEquals(21L, cards["localOnly"]!!.deletedAt)
        assertEquals(21L, cards["localOnly"]!!.updatedAt)
        assertEquals(41L, cards["cloudOnly"]!!.deletedAt)
        assertEquals(41L, cards["cloudOnly"]!!.updatedAt)

        val checkins = writesByTable(plan)["checkins"]!!.map { it as CheckinRow }.associateBy { it.id }
        assertEquals(31L, checkins["kLocal"]!!.revokedAt)
        assertEquals(31L, checkins["kLocal"]!!.updatedAt)
        assertEquals(51L, checkins["kCloud"]!!.revokedAt)
    }

    @Test
    fun overwrite_skipsTombstonesWhenBothLocalAndCloudAlreadyDeleted() {
        val backup = BackupSnapshot(cards = listOf(card("keep", 10)))
        val local = BackupSnapshot(
            cards = listOf(card("keep", 10), card("gone", 20, deletedAt = 20)),
        )
        val remote = BackupSnapshot(
            cards = listOf(card("keep", 10), card("gone", 30, deletedAt = 30)),
        )
        val plan = BackupMerger.plan(backup, local, remote, BackupImportMode.OVERWRITE, 1000)
        assertEquals(0, plan.deleteCount)
        assertTrue(writesByTable(plan)["cards"]!!.none { (it as CardRow).id == "gone" })
    }

    @Test
    fun overwrite_skipsTombstoneWhenLocalDeletedIsNewerThanCloudActive() {
        val backup = BackupSnapshot(cards = listOf(card("keep", 10)))
        val local = BackupSnapshot(
            cards = listOf(card("keep", 10), card("gone", 50, deletedAt = 50)),
        )
        val remote = BackupSnapshot(
            cards = listOf(card("keep", 10), card("gone", 20)),
        )
        val plan = BackupMerger.plan(backup, local, remote, BackupImportMode.OVERWRITE, 5)
        assertEquals(0, plan.deleteCount)
        assertTrue(writesByTable(plan)["cards"]!!.none { (it as CardRow).id == "gone" })
    }

    @Test
    fun overwrite_writesTombstoneWhenCloudNewerVersionIsActive_usingNewerFields() {
        val backup = BackupSnapshot(cards = listOf(card("keep", 10)))
        val local = BackupSnapshot(
            cards = listOf(
                card("keep", 10),
                card("gone", 20, name = "本机旧名", deletedAt = 20),
            ),
        )
        val remote = BackupSnapshot(
            cards = listOf(
                card("keep", 10),
                card("gone", 50, name = "云端新名"),
            ),
        )
        val plan = BackupMerger.plan(backup, local, remote, BackupImportMode.OVERWRITE, 5)
        assertEquals(1, plan.deleteCount)
        val gone = writesByTable(plan)["cards"]!!.map { it as CardRow }.single { it.id == "gone" }
        assertEquals("云端新名", gone.name)
        assertEquals(51L, gone.deletedAt)
        assertEquals(51L, gone.updatedAt)
    }

    @Test
    fun overwrite_skipsAlreadyRevokedCheckin_andUsesNewerActiveForTombstone() {
        val backup = BackupSnapshot(checkins = listOf(checkin("keep", updatedAt = 10)))
        val local = BackupSnapshot(
            checkins = listOf(
                checkin("keep", updatedAt = 10),
                checkin("revoked", updatedAt = 40, revokedAt = 40),
                checkin("restored", updatedAt = 20, revokedAt = 20),
            ),
        )
        val remote = BackupSnapshot(
            checkins = listOf(
                checkin("keep", updatedAt = 10),
                checkin("revoked", updatedAt = 30, revokedAt = 30),
                checkin("restored", updatedAt = 60, revokedAt = null),
            ),
        )
        val plan = BackupMerger.plan(backup, local, remote, BackupImportMode.OVERWRITE, 5)
        assertEquals(1, plan.deleteCount)
        val rows = writesByTable(plan)["checkins"]!!.map { it as CheckinRow }.associateBy { it.id }
        assertTrue(rows["revoked"] == null)
        assertEquals(61L, rows["restored"]!!.revokedAt)
        assertEquals(61L, rows["restored"]!!.updatedAt)
    }

    @Test
    fun overwrite_v1LeavesExpensesUntouched() {
        val backup = BackupSnapshot(cards = listOf(card("c1", 10)), expenses = listOf(expense("eBackup", 10)))
        val local = BackupSnapshot(expenses = listOf(expense("eLocal", 20)))
        val remote = BackupSnapshot(expenses = listOf(expense("eCloud", 30)))
        val plan = BackupMerger.plan(
            backup, local, remote, BackupImportMode.OVERWRITE, 1000, includeExpenses = false,
        )
        assertTrue(writesByTable(plan)["expenses"].isNullOrEmpty())
        assertEquals(1, plan.writeCount)
        assertEquals(0, plan.deleteCount)
    }
}
