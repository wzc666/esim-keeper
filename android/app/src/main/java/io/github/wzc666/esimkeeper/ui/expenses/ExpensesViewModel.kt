package io.github.wzc666.esimkeeper.ui.expenses

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.wzc666.esimkeeper.data.ExpenseRepository
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.domain.ExpensePeriod
import io.github.wzc666.esimkeeper.domain.ExpenseStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

sealed interface ExpenseCardFilter {
    data object All : ExpenseCardFilter
    data object Unbound : ExpenseCardFilter
    data class Card(val id: String) : ExpenseCardFilter
}

data class ExpensesUi(
    val all: List<ExpenseEntity> = emptyList(),
    val cards: List<CardEntity> = emptyList(),
    val period: ExpensePeriod = ExpensePeriod.THIS_MONTH,
    val cardFilter: ExpenseCardFilter = ExpenseCardFilter.All,
    val filtered: List<ExpenseEntity> = emptyList(),
    val summary: io.github.wzc666.esimkeeper.domain.ExpenseSummary? = null,
    val loaded: Boolean = false,
)

@HiltViewModel
class ExpensesViewModel @Inject constructor(
    private val repo: ExpenseRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow(ExpensesUi())
    val ui: StateFlow<ExpensesUi> = _ui

    fun load(initialCardId: String?, initialPeriod: ExpensePeriod) {
        viewModelScope.launch {
            val all = repo.all()
            val cards = repo.cardsForPicker()
            val filter = initialCardId?.let { ExpenseCardFilter.Card(it) } ?: ExpenseCardFilter.All
            _ui.value = _ui.value.copy(
                all = all,
                cards = cards,
                period = initialPeriod,
                cardFilter = filter,
                loaded = true,
            )
            recompute()
        }
    }

    fun setPeriod(period: ExpensePeriod) {
        _ui.value = _ui.value.copy(period = period)
        recompute()
    }

    fun setCardFilter(filter: ExpenseCardFilter) {
        _ui.value = _ui.value.copy(cardFilter = filter)
        recompute()
    }

    fun save(
        existingId: String?,
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
        onDone: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val ok = try {
                if (existingId == null) {
                    repo.add(cardId, category, amount, currency, occurredAt, note)
                } else {
                    repo.update(existingId, cardId, category, amount, currency, occurredAt, note)
                }
                true
            } catch (e: Exception) {
                false
            }
            if (ok) reloadData()
            onDone(ok)
        }
    }

    fun delete(id: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = try {
                repo.delete(id)
                true
            } catch (e: Exception) {
                false
            }
            if (ok) reloadData()
            onDone(ok)
        }
    }

    private fun reloadData() {
        viewModelScope.launch {
            val all = repo.all()
            val cards = repo.cardsForPicker()
            _ui.value = _ui.value.copy(all = all, cards = cards, loaded = true)
            recompute()
        }
    }

    private fun recompute() {
        val s = _ui.value
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val scoped = when (val filter = s.cardFilter) {
            ExpenseCardFilter.All -> s.all
            ExpenseCardFilter.Unbound -> s.all.filter { it.cardId == null }
            is ExpenseCardFilter.Card -> s.all.filter { it.cardId == filter.id }
        }
        val filtered = ExpenseStats.inPeriod(scoped, s.period, now, zone)
        val summary = ExpenseStats.summarize(
            expenses = scoped,
            cardsById = s.cards.associateBy { it.id },
            period = s.period,
            now = now,
            zone = zone,
        )
        _ui.value = s.copy(filtered = filtered, summary = summary)
    }
}
