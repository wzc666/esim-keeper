package io.github.wzc666.esimkeeper.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.domain.BindingStatus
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

/** 档案维护：归档/恢复（同步依赖 updatedAt 推进）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RoomCardRepositoryTest {

    private lateinit var db: EsimDatabase
    private lateinit var repo: RoomCardRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, EsimDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = RoomCardRepository(db, DeviceIdProvider(ctx))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun archive_thenRestore_movesCardBetweenLists() = runBlocking {
        val id = repo.createCard(
            "卡A", cardKind = null, number = null, carrier = null,
            regionIso = "HK", tolerance = "MID", ussdCode = null, rules = emptyList(),
        )
        repo.archiveCard(id)

        assertEquals(emptyList<String>(), repo.dashboardInputs().cards.map { it.id })
        assertEquals(listOf(id), repo.archivedCards().map { it.id })
        val archived = repo.archivedCards().single()
        assertNotNull(archived.archivedAt)

        repo.restoreCard(id)

        assertEquals(listOf(id), repo.dashboardInputs().cards.map { it.id })
        assertTrue(repo.archivedCards().isEmpty())
        val restored = db.cardDao().getById(id)!!
        assertEquals(CardStatus.ACTIVE.name, restored.status)
        assertNull(restored.archivedAt)
        assertTrue(restored.updatedAt >= archived.updatedAt)
    }

    @Test
    fun binding_updateStatusAndSoftDelete() = runBlocking {
        val cardId = repo.createCard(
            "卡C", cardKind = null, number = null, carrier = null,
            regionIso = "HK", tolerance = "MID", ussdCode = null, rules = emptyList(),
        )
        val bindingId = repo.addBinding(cardId, "汇丰", "尾号1234")

        repo.updateBindingStatus(bindingId, BindingStatus.CLEARED)

        val after = db.bindingDao().byCard(cardId).single()
        assertEquals("CLEARED", after.status)
        assertNotNull(after.handledAt)

        repo.deleteBinding(bindingId)
        assertTrue(db.bindingDao().byCard(cardId).isEmpty())
        assertNotNull(db.bindingDao().byId(bindingId)!!.deletedAt)
    }

    @Test
    fun card_noteOnCreate_andToleranceNoteOnUpdate() = runBlocking {
        val id = repo.createCard(
            "卡D", cardKind = null, number = null, carrier = null,
            regionIso = "HK", tolerance = "MID", ussdCode = null, rules = emptyList(),
            note = "备用机",
        )
        assertEquals("备用机", db.cardDao().getById(id)!!.note)

        repo.updateCard(
            db.cardDao().getById(id)!!.copy(tolerance = "EXTREME_LOW", note = "换绑后停用"),
        )

        val updated = db.cardDao().getById(id)!!
        assertEquals("EXTREME_LOW", updated.tolerance)
        assertEquals("换绑后停用", updated.note)
    }
}
