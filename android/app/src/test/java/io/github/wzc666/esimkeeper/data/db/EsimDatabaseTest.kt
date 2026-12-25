package io.github.wzc666.esimkeeper.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.wzc666.esimkeeper.data.TiersCodec
import io.github.wzc666.esimkeeper.data.stateFor
import io.github.wzc666.esimkeeper.data.toDomain
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.Tier
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Robolectric 内存库 DAO 测试。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EsimDatabaseTest {

    private lateinit var db: EsimDatabase

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, EsimDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun card(id: String, status: CardStatus = CardStatus.ACTIVE) = CardEntity(
        id = id, name = "卡$id", status = status.name, updatedAt = 1L, deviceId = "test",
    )

    // ---------- 卡片：软删/归档/草稿 ----------

    @Test
    fun dashboard_excludesSoftDeletedAndArchived_includesDraft() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.cardDao().upsert(card("draft", status = CardStatus.DRAFT))
        db.cardDao().upsert(card("arch", status = CardStatus.ARCHIVED))
        db.cardDao().upsert(card("del").copy(deletedAt = 999L))

        val ids = db.cardDao().listForDashboard().map { it.id }.toSet()
        assertEquals(setOf("a", "draft"), ids)
    }

    @Test
    fun getById_afterSoftDelete_isNull() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.cardDao().softDelete("a", ts = 100L)
        assertNull(db.cardDao().getById("a"))
        assertEquals(100L, db.cardDao().allForSync().first().updatedAt)
    }

    @Test
    fun setStatus_archive() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.cardDao().setStatus("a", CardStatus.ARCHIVED.name, ts = 55L)
        val c = db.cardDao().getById("a")!!
        assertTrue(c.status == CardStatus.ARCHIVED.name && c.archivedAt == 55L)
        assertEquals(55L, c.updatedAt)
    }

    // ---------- 规则：软删过滤 + 分档编解码 ----------

    @Test
    fun rules_byCard_excludesSoftDeleted() = runBlocking {
        db.cardDao().upsert(card("a"))
        val keep = RuleEntity(id = "r1", cardId = "a", type = RuleType.RECHARGE.name)
        val dead = RuleEntity(id = "r2", cardId = "a", type = RuleType.ACTIVITY.name)
        db.ruleDao().upsertAll(listOf(keep, dead))
        db.ruleDao().softDelete("r2", ts = 77L)
        assertEquals(listOf("r1"), db.ruleDao().byCard("a").map { it.id })
        assertEquals(77L, db.ruleDao().allForSync().first { it.id == "r2" }.updatedAt)
    }

    @Test
    fun tiersCodec_roundtripThroughRoom() = runBlocking {
        val tiers = listOf(Tier(20.0, 30), Tier(33.0, 60), Tier(500.0, 730))
        db.cardDao().upsert(card("a"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(id = "r1", cardId = "a", type = RuleType.RECHARGE.name, tiers = TiersCodec.encode(tiers))
            )
        )
        val loaded = db.ruleDao().byCard("a").first().toDomain().tiers
        assertEquals(tiers, loaded)
    }

    // ---------- 打卡：最近活动/余额/撤销/激活 ----------

    private fun checkin(id: String, cardId: String, kind: String, at: Long, ruleId: String? = null) =
        CheckinEntity(id = id, cardId = cardId, kind = kind, occurredAt = at, ruleId = ruleId, deviceId = "test")

    @Test
    fun latestActivity_isMax_andIgnoresRevoked() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.checkinDao().insert(checkin("c1", "a", "ACTIVITY", at = 100L))
        db.checkinDao().insert(checkin("c2", "a", "ACTIVITY", at = 300L))
        db.checkinDao().insert(checkin("c3", "a", "RECHARGE", at = 500L)) // 不算活动
        db.checkinDao().insert(checkin("c4", "a", "ACTIVITY", at = 900L))
        db.checkinDao().revoke("c4", ts = 901L)

        assertEquals(300L, db.checkinDao().latestActivityAt("a"))
    }

    @Test
    fun latestBalance_fromNewestRecharge() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.checkinDao().insert(checkin("c1", "a", "RECHARGE", at = 100L).copy(newBalance = 30.0))
        db.checkinDao().insert(checkin("c2", "a", "RECHARGE", at = 400L).copy(newBalance = 12.5))
        val b = db.checkinDao().latestBalanceCheckin("a")
        assertNotNull(b)
        assertEquals(12.5, b!!.newBalance!!, 0.001)
    }

    @Test
    fun activated_countsOnlyUnrevokedForRule() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.ruleDao().upsertAll(listOf(RuleEntity(id = "r1", cardId = "a", type = RuleType.ACTIVATE_BY.name)))
        db.checkinDao().insert(checkin("c1", "a", "ACTIVITY", at = 100L, ruleId = "r1"))
        db.checkinDao().revoke("c1", ts = 200L)
        assertEquals(0, db.checkinDao().countForRule("r1"))
        assertEquals(200L, db.checkinDao().byId("c1")!!.updatedAt)
    }

    @Test
    fun stateFor_derivesActivityBalanceActivated() = runBlocking {
        db.cardDao().upsert(card("a", status = CardStatus.ACTIVE).copy(regionIso = "HK"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(id = "r1", cardId = "a", type = RuleType.ACTIVATE_BY.name),
                RuleEntity(id = "r2", cardId = "a", type = RuleType.RECHARGE.name),
            )
        )
        // 香港时区活动打卡 2026-11-01 00:30 (+08) → epochDay 按 HK 日历
        val at = java.time.Instant.parse("2026-10-31T16:30:00Z").toEpochMilli()
        db.checkinDao().insert(checkin("c1", "a", "ACTIVITY", at = at, ruleId = "r1"))
        db.checkinDao().insert(checkin("c2", "a", "RECHARGE", at = at + 1000).copy(newBalance = 20.0))

        val state = db.stateFor(db.cardDao().getById("a")!!)
        val expectedDay = java.time.LocalDate.parse("2026-11-01").toEpochDay()
        assertEquals(expectedDay, state.lastActivityEpochDay)
        assertEquals(20.0, state.balance!!, 0.001)
        assertTrue(state.activated)
    }
}
