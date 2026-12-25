package io.github.wzc666.esimkeeper.data.sync

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/** 历史归档/软删/撤销记录的一次性回填：本地 tombstone 语义优先，其余字段取远端较新值。 */
class TombstoneBackfillTest {

    private val now = 1_000L

    @Test
    fun archivedCard_keepsArchiveStateAndRemoteFields() {
        val local = CardEntity(
            id = "c1", name = "local", note = "old",
            status = CardStatus.ARCHIVED.name, archivedAt = 90L, updatedAt = 100L,
        )
        val remote = CardRow(id = "c1", name = "remote", note = "new", status = "ACTIVE", updatedAt = 200L)

        val merged = local.backfilledTombstone(remote, now)

        assertEquals("remote", merged.name)
        assertEquals("new", merged.note)
        assertEquals(CardStatus.ARCHIVED.name, merged.status)
        assertEquals(90L, merged.archivedAt)
        assertEquals(now, merged.updatedAt)
    }

    @Test
    fun deletedCard_withoutRemote_keepsLocalAndAdvancesTimestamp() {
        val local = CardEntity(id = "c1", name = "local", deletedAt = 50L, updatedAt = 100L)

        val merged = local.backfilledTombstone(null, now)

        assertEquals("local", merged.name)
        assertEquals(50L, merged.deletedAt)
        assertEquals(now, merged.updatedAt)
    }

    @Test
    fun remoteTimestampAheadOfClock_stillAdvancesPastIt() {
        val local = CardEntity(id = "c1", name = "local", deletedAt = 50L, updatedAt = 100L)
        val remote = CardRow(id = "c1", name = "remote", updatedAt = 5_000L)

        val merged = local.backfilledTombstone(remote, now)

        assertEquals(5_001L, merged.updatedAt)
        assertEquals(50L, merged.deletedAt)
    }

    @Test
    fun deletedRule_keepsTombstoneAndRemoteFields() {
        val local = RuleEntity(
            id = "r1", cardId = "c1", type = "RECHARGE",
            sourceUrl = "local", deletedAt = 80L, updatedAt = 100L,
        )
        val remote = RuleRow(
            id = "r1", cardId = "c1", type = "RECHARGE",
            sourceUrl = "remote", updatedAt = 200L,
        )

        val merged = local.backfilledTombstone(remote, now)

        assertEquals("remote", merged.sourceUrl)
        assertEquals(80L, merged.deletedAt)
        assertEquals(now, merged.updatedAt)
    }

    @Test
    fun revokedCheckin_keepsRevocationAndRemoteFields() {
        val local = CheckinEntity(
            id = "k1", cardId = "c1", kind = "RECHARGE",
            occurredAt = 1L, newBalance = 5.0, revokedAt = 80L, updatedAt = 100L,
        )
        val remote = CheckinRow(
            id = "k1", cardId = "c1", kind = "RECHARGE",
            occurredAt = 1L, newBalance = 9.0, updatedAt = 200L,
        )

        val merged = local.backfilledTombstone(remote, now)

        assertEquals(9.0, merged.newBalance!!, 0.001)
        assertEquals(80L, merged.revokedAt)
        assertEquals(now, merged.updatedAt)
    }
}
