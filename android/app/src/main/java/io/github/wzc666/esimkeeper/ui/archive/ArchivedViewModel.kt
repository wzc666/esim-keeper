package io.github.wzc666.esimkeeper.ui.archive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.db.CardEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
class ArchivedViewModel(
    private val repo: CardRepository,
) : ViewModel() {

    private val _cards = MutableStateFlow<List<CardEntity>>(emptyList())
    val cards: StateFlow<List<CardEntity>> = _cards

    fun load() {
        viewModelScope.launch { _cards.value = repo.archivedCards() }
    }

    fun restore(cardId: String) {
        viewModelScope.launch {
            repo.restoreCard(cardId)
            load()
        }
    }
}
