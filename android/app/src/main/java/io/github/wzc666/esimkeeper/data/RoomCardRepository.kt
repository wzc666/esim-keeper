package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.BindingEntity
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.data.db.SimLinkEntity
import io.github.wzc666.esimkeeper.data.stateFor
import io.github.wzc666.esimkeeper.data.sync.requestSyncSafely
import io.github.wzc666.esimkeeper.data.toDomain
import io.github.wzc666.esimkeeper.domain.BindingStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
class RoomCardRepository(
    private val db: EsimDatabase,
    private val deviceIds: DeviceIdProvider,
    private val syncTrigger: io.github.wzc666.esimkeeper.data.sync.SyncTrigger = io.github.wzc666.esimkeeper.data.sync.NoopSyncTrigger,
) : CardRepository {

    override suspend fun dashboardInputs(): DashboardInputs = withContext(Dispatchers.IO) {
        val cards = db.cardDao().listForDashboard()
        val rules = cards.flatMap { db.ruleDao().byCard(it.id) }
        val rulesByCard = rules.groupBy({ it.cardId }, { it.toDomain() })
        val states = cards.associate { it.id to db.stateFor(it) }
        DashboardInputs(cards, rulesByCard, states, db.simLinkDao().all())
    }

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
    ): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val t = System.currentTimeMillis()
        db.cardDao().upsert(
            CardEntity(
                id = id, name = name, number = number?.takeIf { it.isNotBlank() },
                carrier = carrier?.takeIf { it.isNotBlank() }, regionIso = regionIso,
                tolerance = tolerance, ussdCode = ussdCode?.takeIf { it.isNotBlank() },
                note = note.trim(),
                status = CardStatus.ACTIVE.name,
                updatedAt = t, deviceId = "",
                cardKind = cardKind?.takeIf { it.isNotBlank() },
            )
        )
        db.ruleDao().upsertAll(rules.map { it.copy(id = UUID.randomUUID().toString(), cardId = id, updatedAt = t) })
        syncTrigger.requestSyncSafely()
        id
    }

    override suspend fun addBinding(cardId: String, service: String, accountHint: String): String =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val t = System.currentTimeMillis()
            db.bindingDao().upsert(
                BindingEntity(
                    id = id, cardId = cardId, service = service,
                    accountHint = accountHint, updatedAt = t, deviceId = "",
                )
            )
            syncTrigger.requestSyncSafely()
            id
        }

    override suspend fun updateBindingStatus(bindingId: String, status: BindingStatus) =
        withContext(Dispatchers.IO) {
            db.bindingDao().updateStatus(bindingId, status.name, System.currentTimeMillis())
            syncTrigger.requestSyncSafely()
            Unit
        }

    override suspend fun deleteBinding(bindingId: String) = withContext(Dispatchers.IO) {
        db.bindingDao().softDelete(bindingId, System.currentTimeMillis())
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun archiveCard(cardId: String) = withContext(Dispatchers.IO) {
        db.cardDao().setStatus(cardId, CardStatus.ARCHIVED.name, System.currentTimeMillis())
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun archivedCards(): List<CardEntity> = withContext(Dispatchers.IO) {
        db.cardDao().archived()
    }

    override suspend fun restoreCard(cardId: String) = withContext(Dispatchers.IO) {
        db.cardDao().restore(cardId, System.currentTimeMillis())
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun addSimLink(
        subscriptionId: Int,
        slot: Int,
        carrierName: String?,
        countryIso: String?,
        cardId: String,
    ) = withContext(Dispatchers.IO) {
        db.simLinkDao().upsert(
            SimLinkEntity(
                subscriptionId = subscriptionId,
                deviceId = deviceIds.id,
                simSlot = slot,
                carrierName = carrierName,
                cardId = cardId,
            )
        )
        Unit
    }

    // ---- 二次编辑（保存后可补录规则/改卡信息） ----

    override suspend fun addRule(cardId: String, rule: RuleEntity) = withContext(Dispatchers.IO) {
        db.ruleDao().upsertAll(
            listOf(rule.copy(id = UUID.randomUUID().toString(), cardId = cardId, updatedAt = System.currentTimeMillis())),
        )
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun updateRule(rule: RuleEntity) = withContext(Dispatchers.IO) {
        db.ruleDao().upsertAll(listOf(rule.copy(updatedAt = System.currentTimeMillis())))
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun deleteRule(ruleId: String) = withContext(Dispatchers.IO) {
        db.ruleDao().softDelete(ruleId, System.currentTimeMillis())
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun updateCard(card: CardEntity) = withContext(Dispatchers.IO) {
        db.cardDao().upsert(card.copy(updatedAt = System.currentTimeMillis()))
        syncTrigger.requestSyncSafely()
        Unit
    }

    override suspend fun seedDemoIfEmpty() = withContext(Dispatchers.IO) {
        if (db.cardDao().listForDashboard().isNotEmpty()) return@withContext
        val t = System.currentTimeMillis()
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toEpochDays().toLong()

        fun card(id: String, name: String, region: String, tolerance: String) = CardEntity(
            id = id, name = name, regionIso = region, tolerance = tolerance,
            status = CardStatus.ACTIVE.name, updatedAt = t, deviceId = "seed",
        )

        db.cardDao().upsert(card("demo-clubsim", "ClubSIM 主号", "HK", "LOW"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "demo-r1", cardId = "demo-clubsim", type = "RECHARGE",
                    expiryEpochDay = today + 5, windowDays = 365, effectiveActivity = "RECHARGE_ONLY",
                    updatedAt = t,
                )
            )
        )

        db.cardDao().upsert(card("demo-japan", "日本旅行 eSIM", "JP", "MID"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "demo-r2", cardId = "demo-japan", type = "ONE_TIME",
                    expiryEpochDay = today + 60, startBasis = "ACTIVATION", updatedAt = t,
                )
            )
        )

        db.cardDao().upsert(card("demo-3hk", "3HK 储值", "HK", "MID"))
        db.ruleDao().upsertAll(
            listOf(
                RuleEntity(
                    id = "demo-r3", cardId = "demo-3hk", type = "ACTIVITY",
                    cycleDays = 180, windowDays = 180, baselineUnknown = true, updatedAt = t,
                )
            )
        )

        db.checkinDao().insert(
            CheckinEntity(
                id = "demo-c1", cardId = "demo-clubsim", kind = "RECHARGE", occurredAt = t,
                amount = 15.0, newExpiryEpochDay = today + 5, newBalance = 35.0,
                note = "演示：亚洲24h通行证", deviceId = "seed", updatedAt = t,
            )
        )
    }
}
