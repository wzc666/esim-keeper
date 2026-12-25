package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.domain.ExpenseCategory

interface ExpenseRepository {
    suspend fun all(): List<ExpenseEntity>

    suspend fun forCard(cardId: String): List<ExpenseEntity>

    /** 含 ARCHIVED，不含 DRAFT / 软删 */
    suspend fun cardsForPicker(): List<CardEntity>

    suspend fun add(
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
    ): String

    suspend fun update(
        id: String,
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
    )

    suspend fun delete(id: String)
}
