package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.data.sync.requestSyncSafely
import io.github.wzc666.esimkeeper.domain.Currencies
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomExpenseRepository @Inject constructor(
    private val db: EsimDatabase,
    private val syncTrigger: io.github.wzc666.esimkeeper.data.sync.SyncTrigger = io.github.wzc666.esimkeeper.data.sync.NoopSyncTrigger,
) : ExpenseRepository {

    override suspend fun all(): List<ExpenseEntity> = withContext(Dispatchers.IO) {
        db.expenseDao().allActive()
    }

    override suspend fun forCard(cardId: String): List<ExpenseEntity> = withContext(Dispatchers.IO) {
        db.expenseDao().byCard(cardId)
    }

    override suspend fun cardsForPicker(): List<CardEntity> = withContext(Dispatchers.IO) {
        db.cardDao().listAllCards()
    }

    override suspend fun add(
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
    ): String = withContext(Dispatchers.IO) {
        require(amount > 0.0) { "amount must be > 0" }
        val code = Currencies.normalize(currency) ?: throw IllegalArgumentException("currency")
        val id = UUID.randomUUID().toString()
        val t = System.currentTimeMillis()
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
    ) = withContext(Dispatchers.IO) {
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
                updatedAt = System.currentTimeMillis(),
            ),
        )
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        db.expenseDao().softDelete(id, System.currentTimeMillis())
        syncTrigger.requestSyncSafely()
        Unit
    }
}
