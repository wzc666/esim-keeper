package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.data.sync.requestSyncSafely
import io.github.wzc666.esimkeeper.domain.Currencies
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import io.github.wzc666.esimkeeper.platform.ioDispatcher
import io.github.wzc666.esimkeeper.platform.randomUuid
class RoomExpenseRepository(
    private val db: EsimDatabase,
    private val syncTrigger: io.github.wzc666.esimkeeper.data.sync.SyncTrigger = io.github.wzc666.esimkeeper.data.sync.NoopSyncTrigger,
) : ExpenseRepository {

    override suspend fun all(): List<ExpenseEntity> = withContext(ioDispatcher) {
        db.expenseDao().allActive()
    }

    override suspend fun forCard(cardId: String): List<ExpenseEntity> = withContext(ioDispatcher) {
        db.expenseDao().byCard(cardId)
    }

    override suspend fun cardsForPicker(): List<CardEntity> = withContext(ioDispatcher) {
        db.cardDao().listAllCards()
    }

    override suspend fun add(
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
    ): String = withContext(ioDispatcher) {
        require(amount > 0.0) { "amount must be > 0" }
        val code = Currencies.normalize(currency) ?: throw IllegalArgumentException("currency")
        val id = randomUuid()
        val t = Clock.System.now().toEpochMilliseconds()
        db.expenseDao().upsert(
            ExpenseEntity(
                id = id,
                cardId = cardId,
                category = category.name,
                amount = amount,
                currency = code,
                occurredAt = occurredAt,
                note = note,
                updatedAt = t,
                deviceId = "",
            ),
        )
        syncTrigger.requestSyncSafely()
        id
    }

    override suspend fun update(
        id: String,
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
    ) = withContext(ioDispatcher) {
        require(amount > 0.0) { "amount must be > 0" }
        val code = Currencies.normalize(currency) ?: throw IllegalArgumentException("currency")
        val cur = db.expenseDao().byId(id) ?: return@withContext
        db.expenseDao().upsert(
            cur.copy(
                cardId = cardId,
                category = category.name,
                amount = amount,
                currency = code,
                occurredAt = occurredAt,
                note = note,
                updatedAt = Clock.System.now().toEpochMilliseconds(),
            ),
        )
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun delete(id: String) = withContext(ioDispatcher) {
        db.expenseDao().softDelete(id, Clock.System.now().toEpochMilliseconds())
        syncTrigger.requestSyncSafely()
        Unit
    }
}
