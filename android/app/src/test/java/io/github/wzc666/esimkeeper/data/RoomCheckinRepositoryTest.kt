package io.github.wzc666.esimkeeper.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.RuleEngine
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
import java.time.LocalDate
import java.time.ZoneId

/** N6 门禁：打卡重置语义（活动重置倒计时 / 充值推规则到期日 / 撤销恢复 / 激活判定）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomCheckinRepositoryTest {

    private lateinit var db: EsimDatabase
    private lateinit var repo: RoomCheckinRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, EsimDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = RoomCheckinRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun card(id: String) = CardEntity(
        id = id, name = "卡$id", regionIso = "HK", status = CardStatus.ACTIVE.name,
        updatedAt = 1, deviceId = "test",
    )

    @Test
    fun activityCheckin_resetsActivityCountdown() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "r1", cardId = "a", type = RuleType.ACTIVITY.name,
                    cycleDays = 30, windowDays = 30, baselineUnknown = true, updatedAt = 1,
                )
            )
        )
        // 打卡前：基线未知 → GRAY
        var detail = repo.detail("a")!!
        assertEquals(true, detail.evaluation.statuses.none { it.daysLeft != null })

        // 活动打卡 → 倒计时可计算
        repo.activityCheckin("a", ruleId = "r1")
        detail = repo.detail("a")!!
        val daysLeft = detail.evaluation.statuses.first { it.rule.type == RuleType.ACTIVITY }.daysLeft
        assertEquals(30L, daysLeft)
        assertTrue(db.expenseDao().allForSync().isEmpty())
    }

    @Test
    fun activityCheckin_backfillsHistoricalDate() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "r1", cardId = "a", type = RuleType.ACTIVITY.name,
                    cycleDays = 30, windowDays = 30, updatedAt = 1,
                )
            )
        )
        // 10 天前的历史活动日补录 → 30 天周期剩余 20 天（而不是虚记今天的 30 天）
        val zone = ZoneId.of("Asia/Hong_Kong")
        val tenDaysAgo = LocalDate.now(zone).minusDays(10)
        repo.activityCheckin(
            "a", ruleId = "r1",
            occurredAt = tenDaysAgo.atStartOfDay(zone).toInstant().toEpochMilli(),
        )
        val detail = repo.detail("a")!!
        val daysLeft = detail.evaluation.statuses.first { it.rule.type == RuleType.ACTIVITY }.daysLeft
        assertEquals(20L, daysLeft)
    }

    @Test
    fun rechargeCheckin_pushesRuleExpiry_andRecordsBalance() = runBlocking {
        val today = LocalDate.now().toEpochDay()
        db.cardDao().upsert(card("a"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "r1", cardId = "a", type = RuleType.RECHARGE.name,
                    expiryEpochDay = today + 5, windowDays = 365, updatedAt = 1,
                    tiers = TiersCodec.encode(listOf(Tier(50.0, 180))),
                )
            )
        )
        // 充 50 → 新到期 = 今天 + 180
        val cid = repo.rechargeCheckin(
            "a", amount = 50.0, newExpiryEpochDay = today + 180, newBalance = 60.0, currency = "HKD",
        )

        val detail = repo.detail("a")!!
        val st = detail.evaluation.statuses.first { it.rule.type == RuleType.RECHARGE }
        assertEquals(today + 180, st.dueEpochDay)
        assertEquals(60.0, detail.state.balance!!, 0.001)
        assertEquals(180L, st.daysLeft)

        val expense = db.expenseDao().bySourceCheckin(cid)!!
        assertEquals("RECHARGE", expense.category)
        assertEquals(50.0, expense.amount, 0.001)
        assertEquals("HKD", expense.currency)
        assertNull(expense.deletedAt)
    }

    @Test
    fun rechargeRevoke_restoresRuleExpiryToPrev() = runBlocking {
        val today = LocalDate.now().toEpochDay()
        db.cardDao().upsert(card("a"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "r1", cardId = "a", type = RuleType.RECHARGE.name,
                    expiryEpochDay = today + 4, windowDays = 30, updatedAt = 1,
                )
            )
        )
        // 充值推到 30 天
        val cid = repo.rechargeCheckin("a", amount = 50.0, newExpiryEpochDay = today + 30, newBalance = 60.0)
        assertEquals(today + 30, db.ruleDao().byCard("a").first().expiryEpochDay)

        // 撤销 → 回滚到充值前的 4 天
        repo.revoke(cid)
        assertEquals(today + 4, db.ruleDao().byCard("a").first().expiryEpochDay)

        // 历史保留（含已撤销记录）；对应自动费用软删
        assertEquals(1, db.checkinDao().history("a").size)
        assertNotNull(db.checkinDao().history("a").first().revokedAt)
        assertNotNull(db.expenseDao().bySourceCheckin(cid)!!.deletedAt)
    }

    @Test
    fun revokeRestores_previousCountdown() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "r1", cardId = "a", type = RuleType.ACTIVITY.name,
                    cycleDays = 10, windowDays = 10, updatedAt = 1,
                )
            )
        )
        val early = System.currentTimeMillis() - 5_000_000
        db.checkinDao().insert(
            io.github.wzc666.esimkeeper.data.db.CheckinEntity(
                id = "c1", cardId = "a", kind = "ACTIVITY", occurredAt = early, deviceId = "test", updatedAt = 1,
            )
        )
        // 再打一条更晚的，然后撤销它 → 倒计时回到 early
        val lateId = repo.activityCheckin("a", ruleId = "r1")
        repo.revoke(lateId)

        val detail = repo.detail("a")!!
        val expected = java.time.Instant.ofEpochMilli(early)
            .atZone(java.time.ZoneId.of("Asia/Hong_Kong")).toLocalDate().toEpochDay() + 10
        val due = detail.evaluation.statuses.first { it.rule.type == RuleType.ACTIVITY }.dueEpochDay
        // 到期日回到 early + 周期（daysLeft 是剩余天数，随 today 变化，不作固定断言）
        assertEquals(expected, due)
    }

    @Test
    fun activateCheckin_marksActivateByCompleted() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "r1", cardId = "a", type = RuleType.ACTIVATE_BY.name,
                    activateDeadlineEpochDay = LocalDate.now().toEpochDay() + 30, updatedAt = 1,
                )
            )
        )
        var detail = repo.detail("a")!!
        assertTrue(detail.evaluation.statuses.first { it.rule.type == RuleType.ACTIVATE_BY }.let { !it.completed })

        repo.activityCheckin("a", ruleId = "r1")
        detail = repo.detail("a")!!
        assertTrue(detail.evaluation.statuses.first { it.rule.type == RuleType.ACTIVATE_BY }.completed)
    }

    @Test
    fun rechargeZeroBalance_setsZeroBalanceSince() = runBlocking {
        val today = LocalDate.now().toEpochDay()
        db.cardDao().upsert(card("a"))
        repo.rechargeCheckin("a", amount = 10.0, newExpiryEpochDay = today + 30, newBalance = 0.0)
        val c = db.cardDao().getById("a")
        assertNotNull(c)
        assertEquals(today, c!!.zeroBalanceSinceEpochDay)
    }

    @Test
    fun detailOfMissingCard_isNull() = runBlocking {
        assertNull(repo.detail("nope"))
    }
}
