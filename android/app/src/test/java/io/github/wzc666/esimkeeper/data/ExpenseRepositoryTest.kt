package io.github.wzc666.esimkeeper.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExpenseRepositoryTest {

    private lateinit var db: EsimDatabase
    private lateinit var repo: RoomExpenseRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, EsimDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = RoomExpenseRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun card(id: String, status: CardStatus = CardStatus.ACTIVE) = CardEntity(
        id = id, name = "卡$id", status = status.name, updatedAt = 1L, deviceId = "test",
    )

    @Test
    fun addReadAndForCard() = runBlocking {
        db.cardDao().upsert(card("a"))
        db.cardDao().upsert(card("b"))
        val id = repo.add("a", ExpenseCategory.PURCHASE, 120.0, "hkd", 1000L, "开卡")
        val all = repo.all()
        assertEquals(listOf(id), all.map { it.id })
        assertEquals("HKD", all.first().currency)
        assertEquals(1, repo.forCard("a").size)
        assertTrue(repo.forCard("b").isEmpty())
    }

    @Test
    fun addRejectsBadAmountAndCurrency() = runBlocking {
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.add(null, ExpenseCategory.OTHER, 0.0, "CNY", 1L, "") }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { repo.add(null, ExpenseCategory.OTHER, 1.0, "HK", 1L, "") }
        }
        Unit
    }

    @Test
    fun updatePreservesSourceCheckin() = runBlocking {
        db.expenseDao().upsert(
            ExpenseEntity(
                id = "e1", category = "RECHARGE", amount = 10.0, currency = "HKD",
                occurredAt = 1L, sourceCheckinId = "k1", updatedAt = 1L, deviceId = "test",
            )
        )
        repo.update("e1", null, ExpenseCategory.OTHER, 20.0, "CNY", 2L, "改")
        val e = db.expenseDao().byId("e1")!!
        assertEquals("k1", e.sourceCheckinId)
        assertEquals(20.0, e.amount, 0.001)
        assertEquals("CNY", e.currency)
        assertTrue(e.updatedAt > 1L)
    }

    @Test
    fun deleteIsSoftAndSyncVisible() = runBlocking {
        val id = repo.add(null, ExpenseCategory.OTHER, 5.0, "CNY", 1L, "")
        repo.delete(id)
        assertTrue(repo.all().isEmpty())
        assertEquals(1, db.expenseDao().allForSync().size)
        assertNotNull(db.expenseDao().byId(id)!!.deletedAt)
    }

    @Test
    fun cardsForPickerIncludesArchivedExcludesDraftAndDeleted() = runBlocking {
        db.cardDao().upsert(card("active"))
        db.cardDao().upsert(card("arch", CardStatus.ARCHIVED))
        db.cardDao().upsert(card("draft", CardStatus.DRAFT))
        db.cardDao().upsert(card("deleted").copy(deletedAt = 1L))
        val ids = repo.cardsForPicker().map { it.id }.toSet()
        assertEquals(setOf("active", "arch"), ids)
        assertNull(repo.cardsForPicker().firstOrNull { it.id == "draft" })
    }
}
