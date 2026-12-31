package io.github.wzc666.esimkeeper.ui.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.wzc666.esimkeeper.data.CardDetail
import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.CheckinRepository
import io.github.wzc666.esimkeeper.data.ExpenseRepository
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.domain.BindingStatus
import io.github.wzc666.esimkeeper.domain.RechargeMath
import io.github.wzc666.esimkeeper.domain.RechargeValidation
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.TimeMath
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import io.github.wzc666.esimkeeper.ui.common.Labels
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.atStartOfDayIn
class DetailViewModel(
    private val checkins: CheckinRepository,
    private val cards: CardRepository,
    private val expenses: ExpenseRepository,
    private val syncGate: io.github.wzc666.esimkeeper.data.sync.SyncGate,
) : ViewModel() {

    private val _detail = MutableStateFlow<CardDetail?>(null)
    val detail: StateFlow<CardDetail?> = _detail
    /** 加载完成但卡不存在（已删除/数据被替换）：UI 不能停在“加载中” */
    private val _missing = MutableStateFlow(false)
    val missing: StateFlow<Boolean> = _missing

    private val _cardExpenses = MutableStateFlow<List<ExpenseEntity>>(emptyList())
    val cardExpenses: StateFlow<List<ExpenseEntity>> = _cardExpenses
    private val _targets = MutableStateFlow<List<RechargeTarget>>(emptyList())
    /** 邮件草稿「转为充值打卡」的目标卡（有 RECHARGE 规则的 ACTIVE 卡） */
    val targets: StateFlow<List<RechargeTarget>> = _targets
    private var cardId: String = ""
    private var loadSeq = 0
    private var loadJob: Job? = null

    companion object {
        /** 深链等待同步上限 */
        const val SYNC_WAIT_TIMEOUT_MS = 15_000L
    }

    data class RechargeTarget(
        val card: io.github.wzc666.esimkeeper.data.db.CardEntity,
        val rule: io.github.wzc666.esimkeeper.domain.Rule?,
    )

    /** 充值写入结果：依据本次实际算出的 newExpiry 与实际写入字段决定提示。 */
    enum class RechargeOutcome {
        INVALID,
        EXPIRY_UPDATED,
        AMOUNT_AND_BALANCE_UPDATED,
        BALANCE_UPDATED,
    }

    fun load(id: String) {
        if (cardId != id) {
            // 切卡先回到加载态，避免继续显示上一张卡
            _detail.value = null
            _missing.value = false
        }
        cardId = id
        reload()
    }

    fun reload() {
        val requestedId = cardId
        val seq = ++loadSeq
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val d = checkins.detail(requestedId)
            if (seq != loadSeq) return@launch
            if (d != null) {
                applyLoaded(d)
                return@launch
            }
            if (!syncGate.configured()) {
                _detail.value = null
                _missing.value = true
                return@launch
            }
            // 深链竞态：通知先到、卡片尚未同步 → 保持加载态，等一次同步落库后再查。
            // 同步放独立协程，阻塞网络调用也保证 UI 等待上限 ~15 秒，超时后取消。
            _detail.value = null
            _missing.value = false
            val syncDone = CompletableDeferred<Boolean>()
            val syncJob = viewModelScope.launch {
                val ok = try {
                    syncGate.syncNow()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
                syncDone.complete(ok)
            }
            val syncedOk = withTimeoutOrNull(SYNC_WAIT_TIMEOUT_MS) { syncDone.await() }
            if (syncedOk == null) syncJob.cancel()
            if (seq != loadSeq) return@launch
            val synced = checkins.detail(requestedId)
            if (seq != loadSeq) return@launch
            if (synced != null) {
                applyLoaded(synced)
            } else {
                _detail.value = null
                _missing.value = true
            }
        }
    }

    private suspend fun applyLoaded(d: CardDetail) {
        _detail.value = d
        _missing.value = false
        _cardExpenses.value = expenses.forCard(d.card.id)
        if (d.card.status == io.github.wzc666.esimkeeper.data.db.CardStatus.DRAFT.name) {
            val inputs = cards.dashboardInputs()
            _targets.value = inputs.cards
                .filter { it.status == io.github.wzc666.esimkeeper.data.db.CardStatus.ACTIVE.name }
                .map { c ->
                    RechargeTarget(c, inputs.rulesByCard[c.id]?.firstOrNull { it.type == RuleType.RECHARGE })
                }
                .filter { it.rule != null }
        }
    }

    /** 活动打卡：优先关联 ACTIVITY 规则；dateText 传历史 yyyy-MM-dd 即补录（留空=现在） */
    fun activityCheckin(dateText: String? = null, ruleId: String? = null) {
        viewModelScope.launch {
            val targetRuleId = ruleId ?: _detail.value?.ruleEntities
                ?.firstOrNull { it.type == RuleType.ACTIVITY.name }?.id
            // 补录日按卡地区时区当日 0 点落库，Mappers 换算回同一天
            val occurredAt = dateText?.takeIf { it.isNotBlank() }
                ?.let { Labels.parseEpochDay(it) }
                ?.let { day ->
                    _detail.value?.card?.let { c ->
                        kotlinx.datetime.LocalDate.fromEpochDays(day.toInt())
                            .atStartOfDayIn(RegionTable.zoneOfIso(c.regionIso))
                            .toEpochMilliseconds()
                    }
                }
            checkins.activityCheckin(cardId, targetRuleId, occurredAt = occurredAt)
            reload()
        }
    }

    fun setBindingStatus(bindingId: String, status: BindingStatus) {
        viewModelScope.launch {
            cards.updateBindingStatus(bindingId, status)
            reload()
        }
    }

    fun deleteBinding(bindingId: String) {
        viewModelScope.launch {
            cards.deleteBinding(bindingId)
            reload()
        }
    }

    /** ACTIVATE_BY 激活打卡 */
    fun activateCheckin(ruleId: String? = null) {
        viewModelScope.launch {
            val target = ruleId ?: _detail.value?.ruleEntities
                ?.firstOrNull { it.type == RuleType.ACTIVATE_BY.name }?.id
            if (target != null) checkins.activityCheckin(cardId, target)
            reload()
        }
    }

    fun addExpense(
        category: io.github.wzc666.esimkeeper.domain.ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
        onDone: (Boolean) -> Unit,
    ) {
        viewModelScope.launch {
            val ok = runCatching {
                expenses.add(cardId, category, amount, currency, occurredAt, note)
            }.isSuccess
            if (ok) reload()
            onDone(ok)
        }
    }

    /** 已归档卡：恢复到看板 */
    fun restore(onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = runCatching { cards.restoreCard(cardId) }.isSuccess
            if (ok) reload()
            onDone(ok)
        }
    }

    /**
     * 充值打卡：分档表自动算新到期日（自充值日重算），手填优先。
     * 回调告知实际写入结果，界面据此选择提示文案（不重算 newExpiry）。
     */
    fun rechargeCheckin(
        amount: Double?,
        manualExpiryText: String?,
        newBalance: Double?,
        currency: String?,
        onDone: (RechargeOutcome) -> Unit,
    ) {
        val d = _detail.value
        if (d == null) {
            onDone(RechargeOutcome.INVALID)
            return
        }
        val today = TimeMath.todayEpochDay(Clock.System.now(), RegionTable.zoneOfIso(d.card.regionIso))
        val manual = Labels.parseEpochDay(manualExpiryText.orEmpty())
        val tiers = d.rules.firstOrNull { it.type == RuleType.RECHARGE }?.tiers.orEmpty()
        val newExpiry = RechargeMath.newExpiry(amount, tiers, today, manual)
        if (!RechargeValidation.canSave(newExpiry, newBalance)) {
            onDone(RechargeOutcome.INVALID)
            return
        }
        val outcome = when {
            newExpiry != null -> RechargeOutcome.EXPIRY_UPDATED
            amount != null && newBalance != null -> RechargeOutcome.AMOUNT_AND_BALANCE_UPDATED
            else -> RechargeOutcome.BALANCE_UPDATED
        }
        viewModelScope.launch {
            checkins.rechargeCheckin(cardId, amount, newExpiry, newBalance, currency = currency)
            reload()
            onDone(outcome)
        }
    }

    fun revoke(checkinId: String) {
        viewModelScope.launch {
            checkins.revoke(checkinId)
            reload()
        }
    }

    fun addBinding(service: String, accountHint: String) {
        viewModelScope.launch {
            if (service.isNotBlank()) cards.addBinding(cardId, service.trim(), accountHint.trim())
            reload()
        }
    }

    // ---- 二次编辑 ----

    fun updateCard(card: io.github.wzc666.esimkeeper.data.db.CardEntity) {
        viewModelScope.launch {
            cards.updateCard(card)
            reload()
        }
    }

    fun addRule(draft: io.github.wzc666.esimkeeper.ui.entry.RuleDraft, onDone: (Boolean) -> Unit) {
        val entity = draft.toEntity()
        if (entity == null) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            cards.addRule(cardId, entity)
            reload()
            onDone(true)
        }
    }

    fun updateRule(base: io.github.wzc666.esimkeeper.data.db.RuleEntity, draft: io.github.wzc666.esimkeeper.ui.entry.RuleDraft, onDone: (Boolean) -> Unit) {
        val entity = draft.toUpdatedEntity(base)
        if (entity == null) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            cards.updateRule(entity)
            reload()
            onDone(true)
        }
    }

    fun deleteRule(ruleId: String) {
        viewModelScope.launch {
            cards.deleteRule(ruleId)
            reload()
        }
    }

    /** 归档：调用前 UI 已过绑定关系确认 */
    fun archive(onDone: () -> Unit) {
        viewModelScope.launch {
            cards.archiveCard(cardId)
            onDone()
        }
    }

    /** 邮件草稿 → 目标卡充值打卡，草稿随删（archive 软删，数据保留） */
    fun attachDraftToCard(
        target: RechargeTarget,
        amount: Double?,
        manualExpiryText: String?,
        currency: String?,
        onDone: (Boolean) -> Unit,
    ) {
        val today = TimeMath.todayEpochDay(Clock.System.now(), RegionTable.zoneOfIso(target.card.regionIso))
        val manual = Labels.parseEpochDay(manualExpiryText.orEmpty())
        val newExpiry = RechargeMath.newExpiry(amount, target.rule?.tiers.orEmpty(), today, manual)
        if (newExpiry == null) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            checkins.rechargeCheckin(target.card.id, amount, newExpiry, null, note = "邮件转入", currency = currency)
            cards.archiveCard(cardId)
            onDone(true)
        }
    }

    /** 直接丢弃邮件草稿 */
    fun deleteDraft(onDone: () -> Unit) {
        viewModelScope.launch {
            cards.archiveCard(cardId)
            onDone()
        }
    }
}
