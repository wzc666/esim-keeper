package io.github.wzc666.esimkeeper.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.data.sync.SyncTrigger
import io.github.wzc666.esimkeeper.domain.BindingStatus
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 本地写操作完成后都触发同步；addSimLink / seedDemo 不触发；触发异常不影响写入。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalWriteSyncTriggerTest {

    private lateinit var ctx: Context
    private lateinit var db: EsimDatabase
    private lateinit var trigger: CountingTrigger

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(ctx, EsimDatabase::class.java)
            .allowMainThreadQueries().build()
        trigger = CountingTrigger()
    }

    @After
    fun tearDown() = db.close()

    private fun cardRepo() = RoomCardRepository(db, DeviceIdProvider(ctx), trigger)
    private fun checkinRepo() = RoomCheckinRepository(db, trigger)
    private fun expenseRepo() = RoomExpenseRepository(db, trigger)

    @Test
    fun cardWrites_eachTriggerSync() = runBlocking {
        val repo = cardRepo()
        val id = repo.createCard(
            "卡A", cardKind = null, number = null, carrier = null,
            regionIso = "HK", tolerance = "MID", ussdCode = null, rules = emptyList(),
        )
        assertEquals("createCard", 1, trigger.calls)

        repo.updateCard(CardEntity(id = id, name = "卡A2", updatedAt = 1))
        assertEquals("updateCard", 2, trigger.calls)

        repo.addRule(id, RuleEntity(id = "r0", cardId = id, type = "RECHARGE", updatedAt = 1))
        assertEquals("addRule", 3, trigger.calls)

        val rule = db.ruleDao().byCard(id).single()
        repo.updateRule(rule.copy(windowDays = 30))
        assertEquals("updateRule", 4, trigger.calls)

        repo.deleteRule(rule.id)
        assertEquals("deleteRule", 5, trigger.calls)

        val bindingId = repo.addBinding(id, "银行", "尾号1")
        assertEquals("addBinding", 6, trigger.calls)

        repo.updateBindingStatus(bindingId, BindingStatus.REBOUND)
        assertEquals("updateBindingStatus", 7, trigger.calls)

        repo.deleteBinding(bindingId)
        assertEquals("deleteBinding", 8, trigger.calls)

        repo.archiveCard(id)
        assertEquals("archiveCard", 9, trigger.calls)

        repo.restoreCard(id)
        assertEquals("restoreCard", 10, trigger.calls)
    }

    @Test
    fun addSimLink_and_seedDemo_doNotTriggerSync() = runBlocking {
        val repo = cardRepo()
        repo.seedDemoIfEmpty()
        assertEquals(0, trigger.calls)

        db.cardDao().upsert(
            CardEntity(id = "c1", name = "卡", status = CardStatus.ACTIVE.name, updatedAt = 1),
        )
        repo.addSimLink(1, 0, "CSL", "hk", "c1")
        assertEquals(0, trigger.calls)
    }

    @Test
    fun checkinWrites_eachTriggerSync() = runBlocking {
        val repo = checkinRepo()
        db.cardDao().upsert(
            CardEntity(id = "c1", name = "卡", status = CardStatus.ACTIVE.name, updatedAt = 1),
        )
        val id = repo.activityCheckin("c1")
        assertEquals("activityCheckin", 1, trigger.calls)

        val rechargeId = repo.rechargeCheckin("c1", 20.0, newExpiryEpochDay = 100, newBalance = 20.0, currency = "HKD")
        assertEquals("rechargeCheckin", 2, trigger.calls)

        repo.revoke(rechargeId)
        assertEquals("revoke", 3, trigger.calls)
        assertNotNull(id)
    }

    @Test
    fun expenseWrites_eachTriggerSync() = runBlocking {
        val repo = expenseRepo()
        val id = repo.add(null, ExpenseCategory.PURCHASE, 10.0, "HKD", 1000L, "")
        assertEquals("add", 1, trigger.calls)

        repo.update(id, null, ExpenseCategory.PURCHASE, 12.0, "HKD", 1000L, "")
        assertEquals("update", 2, trigger.calls)

        repo.delete(id)
        assertEquals("delete", 3, trigger.calls)
    }

    @Test
    fun triggerThrows_localWritesStillSucceed() = runBlocking {
        trigger = CountingTrigger(fail = true)
        val cards = cardRepo()
        val id = cards.createCard(
            "卡B", cardKind = null, number = null, carrier = null,
            regionIso = "HK", tolerance = "MID", ussdCode = null, rules = emptyList(),
        )
        assertNotNull(db.cardDao().getById(id))
        assertEquals(1, trigger.calls)

        val checkins = checkinRepo()
        checkins.activityCheckin(id)
        assertEquals(2, trigger.calls)

        val expenses = expenseRepo()
        val expenseId = expenses.add(id, ExpenseCategory.RECHARGE, 5.0, "HKD", 1000L, "")
        assertNotNull(db.expenseDao().byId(expenseId))
        assertEquals(3, trigger.calls)
    }
}

private class CountingTrigger(private val fail: Boolean = false) : SyncTrigger {
    var calls = 0
    override fun requestSync() {
        calls++
        if (fail) error("sync trigger failed")
    }
}
