package io.github.wzc666.esimkeeper.ui.detail

import io.github.wzc666.esimkeeper.data.CardDetail
import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.CheckinRepository
import io.github.wzc666.esimkeeper.data.DashboardInputs
import io.github.wzc666.esimkeeper.data.ExpenseRepository
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.data.sync.SyncGate
import io.github.wzc666.esimkeeper.domain.BindingStatus
import io.github.wzc666.esimkeeper.domain.CardEvaluation
import io.github.wzc666.esimkeeper.domain.CardState
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.domain.Risk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DetailViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun detail(id: String) = CardDetail(
        card = CardEntity(id = id, name = "卡$id", updatedAt = 1),
        rules = emptyList(),
        ruleEntities = emptyList(),
        state = CardState(),
        evaluation = CardEvaluation(emptyList(), Risk.GRAY, null),
        bindings = emptyList(),
        history = emptyList(),
        linkedSubscriptionId = null,
    )

    @Test
    fun missingCard_withoutSyncConfig_marksMissingImmediately() = runTest {
        val gate = FakeSyncGate(configured = false)
        val vm = DetailViewModel(FakeCheckins(null), FakeCards(), FakeExpenses(), gate)

        vm.load("gone")

        assertTrue(vm.missing.value)
        assertNull(vm.detail.value)
        assertEquals(0, gate.calls)
    }

    @Test
    fun missingCard_syncBringsCard_keepsLoadingThenShowsDetail() = runTest {
        val checkins = FakeCheckins(result = null)
        val gate = FakeSyncGate(configured = true, onSync = { checkins.result = detail("c1") })
        val vm = DetailViewModel(checkins, FakeCards(), FakeExpenses(), gate)

        vm.load("c1")

        assertEquals(1, gate.calls)
        assertFalse(vm.missing.value)
        assertEquals("c1", vm.detail.value?.card?.id)
    }

    @Test
    fun missingCard_syncFails_marksMissing() = runTest {
        val gate = FakeSyncGate(configured = true, result = false)
        val vm = DetailViewModel(FakeCheckins(null), FakeCards(), FakeExpenses(), gate)

        vm.load("gone")

        assertEquals(1, gate.calls)
        assertTrue(vm.missing.value)
        assertNull(vm.detail.value)
    }

    @Test
    fun missingCard_syncSucceedsButStillAbsent_marksMissing() = runTest {
        val gate = FakeSyncGate(configured = true, result = true)
        val vm = DetailViewModel(FakeCheckins(null), FakeCards(), FakeExpenses(), gate)

        vm.load("gone")

        assertEquals(1, gate.calls)
        assertTrue(vm.missing.value)
    }

    @Test
    fun switchCardWhileWaiting_oldSyncResultDoesNotOverwriteNewCard() = runTest {
        val checkins = FakeCheckins(result = null, byId = mapOf("b" to detail("b")))
        val gateStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val gate = FakeSyncGate(
            configured = true,
            onSync = {
                gateStarted.complete(Unit)
                release.await()
                checkins.result = detail("a")
            },
        )
        val vm = DetailViewModel(checkins, FakeCards(), FakeExpenses(), gate)

        vm.load("a")
        assertTrue(gateStarted.isCompleted)
        assertFalse(vm.missing.value) // 等待同步期间保持加载态

        vm.load("b")
        assertEquals("b", vm.detail.value?.card?.id)
        assertFalse(vm.missing.value)

        release.complete(Unit)

        assertEquals("b", vm.detail.value?.card?.id)
        assertFalse(vm.missing.value)
    }

    @Test
    fun syncTimeout_marksMissing() = runTest(dispatcher) {
        val gate = FakeSyncGate(configured = true)
        gate.hang = true
        val vm = DetailViewModel(FakeCheckins(null), FakeCards(), FakeExpenses(), gate)

        vm.load("gone")
        assertFalse(vm.missing.value)

        dispatcher.scheduler.advanceTimeBy(15_500)
        dispatcher.scheduler.runCurrent()

        assertTrue(vm.missing.value)
    }

    @Test
    fun recharge_outcomeFollowsActualNewExpiry() = runTest {
        val checkins = FakeCheckins(result = detail("c1"))
        val vm = DetailViewModel(checkins, FakeCards(), FakeExpenses(), FakeSyncGate(configured = false))
        vm.load("c1")

        var outcome: DetailViewModel.RechargeOutcome? = null
        vm.rechargeCheckin(10.0, "2027-05-01", 5.0, "CNY") { outcome = it }
        assertEquals(DetailViewModel.RechargeOutcome.EXPIRY_UPDATED, outcome)
        assertEquals(LocalDate.parse("2027-05-01").toEpochDays().toLong(), checkins.lastExpiry)
        assertEquals(10.0, checkins.lastAmount)
        assertEquals(5.0, checkins.lastBalance)

        vm.rechargeCheckin(10.0, "", 5.0, "CNY") { outcome = it }
        assertEquals(DetailViewModel.RechargeOutcome.AMOUNT_AND_BALANCE_UPDATED, outcome)
        assertNull(checkins.lastExpiry)
        assertEquals(10.0, checkins.lastAmount)
        assertEquals(5.0, checkins.lastBalance)

        vm.rechargeCheckin(null, "", 5.0, "CNY") { outcome = it }
        assertEquals(DetailViewModel.RechargeOutcome.BALANCE_UPDATED, outcome)
        assertNull(checkins.lastExpiry)
        assertNull(checkins.lastAmount)
        assertEquals(5.0, checkins.lastBalance)

        val callsBefore = checkins.rechargeCalls
        vm.rechargeCheckin(10.0, "", null, "CNY") { outcome = it }
        assertEquals(DetailViewModel.RechargeOutcome.INVALID, outcome)
        assertEquals(callsBefore, checkins.rechargeCalls)
    }
}

private class FakeSyncGate(
    private val configured: Boolean,
    private var result: Boolean = true,
    private val onSync: suspend () -> Unit = {},
) : SyncGate {
    var calls = 0
    var hang = false
    override fun configured(): Boolean = configured
    override suspend fun syncNow(): Boolean {
        calls++
        if (hang) awaitCancellation()
        onSync()
        return result
    }
}

private class FakeCheckins(
    var result: CardDetail?,
    private val byId: Map<String, CardDetail> = emptyMap(),
) : CheckinRepository {
    var rechargeCalls = 0
    var lastAmount: Double? = null
    var lastExpiry: Long? = null
    var lastBalance: Double? = null

    override suspend fun detail(cardId: String): CardDetail? = byId[cardId] ?: result

    override suspend fun activityCheckin(
        cardId: String,
        ruleId: String?,
        note: String,
        occurredAt: Long?,
    ): String = error("unused")

    override suspend fun rechargeCheckin(
        cardId: String,
        amount: Double?,
        newExpiryEpochDay: Long?,
        newBalance: Double?,
        note: String,
        currency: String?,
    ): String {
        rechargeCalls++
        lastAmount = amount
        lastExpiry = newExpiryEpochDay
        lastBalance = newBalance
        return "checkin-1"
    }

    override suspend fun revoke(checkinId: String) = error("unused")
}

private class FakeCards : CardRepository {
    override suspend fun dashboardInputs(): DashboardInputs =
        DashboardInputs(emptyList(), emptyMap(), emptyMap(), emptyList())

    override suspend fun createCard(
        name: String,
        cardKind: String?,
        number: String?,
        carrier: String?,
        regionIso: String?,
        tolerance: String,
        ussdCode: String?,
        rules: List<RuleEntity>,
        note: String,
    ): String = error("unused")

    override suspend fun addBinding(cardId: String, service: String, accountHint: String): String =
        error("unused")

    override suspend fun updateBindingStatus(bindingId: String, status: BindingStatus) =
        error("unused")

    override suspend fun deleteBinding(bindingId: String) = error("unused")

    override suspend fun archiveCard(cardId: String) = error("unused")

    override suspend fun archivedCards(): List<CardEntity> = error("unused")

    override suspend fun restoreCard(cardId: String) = error("unused")

    override suspend fun addSimLink(
        subscriptionId: Int,
        slot: Int,
        carrierName: String?,
        countryIso: String?,
        cardId: String,
    ) = error("unused")

    override suspend fun addRule(cardId: String, rule: RuleEntity) = error("unused")

    override suspend fun updateRule(rule: RuleEntity) = error("unused")

    override suspend fun deleteRule(ruleId: String) = error("unused")

    override suspend fun updateCard(card: CardEntity) = error("unused")

    override suspend fun seedDemoIfEmpty() = error("unused")
}

private class FakeExpenses : ExpenseRepository {
    override suspend fun all(): List<ExpenseEntity> = emptyList()
    override suspend fun forCard(cardId: String): List<ExpenseEntity> = emptyList()
    override suspend fun cardsForPicker(): List<CardEntity> = emptyList()

    override suspend fun add(
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
    ): String = error("unused")

    override suspend fun update(
        id: String,
        cardId: String?,
        category: ExpenseCategory,
        amount: Double,
        currency: String,
        occurredAt: Long,
        note: String,
    ) = error("unused")

    override suspend fun delete(id: String) = error("unused")
}
