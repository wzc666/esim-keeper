package io.github.wzc666.esimkeeper.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.CheckinRepository
import io.github.wzc666.esimkeeper.data.DeviceSimReader
import io.github.wzc666.esimkeeper.data.ExpenseRepository
import io.github.wzc666.esimkeeper.data.sync.SyncPrefs
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.domain.RechargeMath
import io.github.wzc666.esimkeeper.domain.RechargeValidation
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.TimeMath
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import io.github.wzc666.esimkeeper.ui.common.Labels
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val repo: CardRepository,
    private val checkins: CheckinRepository,
    private val expenses: ExpenseRepository,
    private val simReader: DeviceSimReader,
    private val prefs: SyncPrefs,
) : ViewModel() {

    private val _ui = MutableStateFlow<DashboardUi?>(null)
    val ui: StateFlow<DashboardUi?> = _ui

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing

    /** 首屏/进入时的静默加载：不显示下拉指示器 */
    fun refresh() {
        viewModelScope.launch { load() }
    }

    /** 下拉刷新：本次加载期间保持指示器，重复下拉忽略 */
    fun pullRefresh() {
        if (_refreshing.value) return
        viewModelScope.launch {
            _refreshing.value = true
            try {
                load()
            } finally {
                _refreshing.value = false
            }
        }
    }

    // ---- 就地动作（看板任务区） ----

    fun quickCheckin(cardId: String, ruleId: String, dateText: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val card = repo.dashboardInputs().cards.firstOrNull { it.id == cardId }
            val occurredAt = dateText.takeIf { it.isNotBlank() }
                ?.let { Labels.parseEpochDay(it) }
                ?.let { day ->
                    LocalDate.ofEpochDay(day)
                        .atStartOfDay(RegionTable.zoneOfIso(card?.regionIso))
                        .toInstant().toEpochMilli()
                }
            val ok = runCatching {
                checkins.activityCheckin(cardId, ruleId.takeIf { it.isNotBlank() }, occurredAt = occurredAt)
            }.isSuccess
            if (ok) load()
            onDone(ok)
        }
    }

    fun activate(cardId: String, ruleId: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = runCatching { checkins.activityCheckin(cardId, ruleId) }.isSuccess
            if (ok) load()
            onDone(ok)
        }
    }

    fun recharge(
        cardId: String,
        amount: Double?,
        manualExpiryText: String,
        balance: Double?,
        currency: String,
        onDone: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val inputs = repo.dashboardInputs()
            val card = inputs.cards.firstOrNull { it.id == cardId }
            if (card == null) {
                onDone(false)
                return@launch
            }
            val today = TimeMath.todayEpochDay(Instant.now(), RegionTable.zoneOfIso(card.regionIso))
            val tiers = inputs.rulesByCard[cardId]
                ?.firstOrNull { it.type == RuleType.RECHARGE }
                ?.tiers.orEmpty()
            val newExpiry = RechargeMath.newExpiry(
                amount = amount,
                tiers = tiers,
                todayEpochDay = today,
                manualEpochDay = Labels.parseEpochDay(manualExpiryText),
            )
            if (!RechargeValidation.canSave(newExpiry, balance)) {
                onDone(false)
                return@launch
            }
            val ok = runCatching {
                checkins.rechargeCheckin(cardId, amount, newExpiry, balance, currency = currency)
            }.isSuccess
            if (ok) load()
            onDone(ok)
        }
    }

    fun addExpense(
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAtMillis: Long,
        note: String,
        onDone: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val ok = runCatching {
                expenses.add(cardId, category, amount, currency, occurredAtMillis, note)
            }.isSuccess
            if (ok) load()
            onDone(ok)
        }
    }

    private suspend fun load() {
        val inputs = repo.dashboardInputs()
        val ui = DashboardComposer.compose(
            now = Instant.now(),
            cards = inputs.cards,
            rulesByCard = inputs.rulesByCard,
            states = inputs.states,
            links = inputs.links,
            sims = simReader.sims(),
            reminderSetupNeeded = !prefs.config().ready,
        )
        _ui.value = ui
    }

    /** 演示数据（仅 debug 空库时；N10 验收前移除） */
    fun seedDemo() {
        viewModelScope.launch {
            repo.seedDemoIfEmpty()
            refresh()
        }
    }
}
