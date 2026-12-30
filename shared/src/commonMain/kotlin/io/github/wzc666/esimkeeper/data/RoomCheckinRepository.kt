package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.data.stateFor
import io.github.wzc666.esimkeeper.data.sync.requestSyncSafely
import io.github.wzc666.esimkeeper.data.toDomain
import io.github.wzc666.esimkeeper.domain.Currencies
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.domain.RuleEngine
import io.github.wzc666.esimkeeper.domain.TimeMath
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import io.github.wzc666.esimkeeper.platform.ioDispatcher
import io.github.wzc666.esimkeeper.platform.randomUuid
import kotlinx.datetime.Instant
class RoomCheckinRepository(
    private val db: EsimDatabase,
    private val syncTrigger: io.github.wzc666.esimkeeper.data.sync.SyncTrigger = io.github.wzc666.esimkeeper.data.sync.NoopSyncTrigger,
) : CheckinRepository {

    override suspend fun detail(cardId: String): CardDetail? = withContext(ioDispatcher) {
        val card = db.cardDao().getById(cardId) ?: return@withContext null
        val ruleEntities = db.ruleDao().byCard(cardId)
        val rules = ruleEntities.map { it.toDomain() }
        val state = db.stateFor(card)
        val now = Clock.System.now()
        val today = TimeMath.todayEpochDay(now, RegionTable.zoneOfIso(card.regionIso))
        val evaluation = RuleEngine.evaluate(rules, state, today)
        CardDetail(
            card = card,
            rules = rules,
            ruleEntities = ruleEntities,
            state = state,
            evaluation = evaluation,
            bindings = db.bindingDao().byCard(cardId),
            history = db.checkinDao().history(cardId),
            linkedSubscriptionId = db.simLinkDao().byCard(cardId)?.subscriptionId,
        )
    }

    override suspend fun activityCheckin(cardId: String, ruleId: String?, note: String, occurredAt: Long?): String =
        withContext(ioDispatcher) {
            val id = randomUuid()
            val t = occurredAt ?: Clock.System.now().toEpochMilliseconds()
            db.checkinDao().insert(
                CheckinEntity(
                    id = id, cardId = cardId, ruleId = ruleId, kind = "ACTIVITY",
                    occurredAt = t, note = note, deviceId = "", updatedAt = t,
                )
            )
            syncTrigger.requestSyncSafely()
            id
        }

    override suspend fun rechargeCheckin(
        cardId: String,
        amount: Double?,
        newExpiryEpochDay: Long?,
        newBalance: Double?,
        note: String,
        currency: String?,
    ): String = withContext(ioDispatcher) {
        val id = randomUuid()
        val t = Clock.System.now().toEpochMilliseconds()

        // 记录前值，供撤销回滚
        val prevExpiry = db.ruleDao().byCard(cardId)
            .firstOrNull { it.type == "RECHARGE" }?.expiryEpochDay

        db.checkinDao().insert(
            CheckinEntity(
                id = id, cardId = cardId, kind = "RECHARGE", occurredAt = t,
                amount = amount, newExpiryEpochDay = newExpiryEpochDay,
                prevExpiryEpochDay = prevExpiry, newBalance = newBalance,
                note = note, deviceId = "", updatedAt = t,
            )
        )

        // 费用账本：充值打卡自动生成一笔充值费用，撤销时级联软删
        if (amount != null && amount > 0.0) {
            db.expenseDao().upsert(
                ExpenseEntity(
                    id = "auto-$id",
                    cardId = cardId,
                    category = ExpenseCategory.RECHARGE.name,
                    amount = amount,
                    currency = Currencies.normalize(currency),
                    occurredAt = t,
                    note = note,
                    sourceCheckinId = id,
                    updatedAt = t,
                    deviceId = "",
                )
            )
        }

        // 充值重算：RECHARGE 规则到期日推到新到期日；零余额起算按新余额维护
        if (newExpiryEpochDay != null) {
            db.ruleDao().byCard(cardId)
                .filter { it.type == "RECHARGE" }
                .forEach { r ->
                    db.ruleDao().upsertAll(listOf(r.copy(expiryEpochDay = newExpiryEpochDay, updatedAt = t)))
                }
        }
        if (newBalance != null) {
            updateZeroBalanceSince(cardId, t, newBalance)
        }
        syncTrigger.requestSyncSafely()
        id
    }

    override suspend fun revoke(checkinId: String) = withContext(ioDispatcher) {
        val c = db.checkinDao().byId(checkinId) ?: return@withContext
        val t = Clock.System.now().toEpochMilliseconds()
        db.checkinDao().revoke(checkinId, t)

        // 充值撤销：回滚 RECHARGE 规则到期日到前值，并重算零余额起算
        if (c.kind == "RECHARGE") {
            db.expenseDao().bySourceCheckin(c.id)?.let { db.expenseDao().softDelete(it.id, t) }
            db.ruleDao().byCard(c.cardId)
                .filter { it.type == "RECHARGE" }
                .forEach { r ->
                    db.ruleDao().upsertAll(listOf(r.copy(expiryEpochDay = c.prevExpiryEpochDay, updatedAt = t)))
                }
            val balance = db.checkinDao().latestBalanceCheckin(c.cardId)?.newBalance
            if (balance != null) updateZeroBalanceSince(c.cardId, t, balance)
            else db.cardDao().getById(c.cardId)?.let {
                db.cardDao().upsert(it.copy(zeroBalanceSinceEpochDay = null, updatedAt = t))
            }
        }
        syncTrigger.requestSyncSafely()
        Unit
    }

    private suspend fun updateZeroBalanceSince(cardId: String, now: Long, balance: Double?) {
        val card = db.cardDao().getById(cardId) ?: return
        val zone = RegionTable.zoneOfIso(card.regionIso)
        val today = TimeMath.todayEpochDay(Instant.fromEpochMilliseconds(now), zone)
        val zeroSince = if ((balance ?: 1.0) <= 0.0) today else null
        db.cardDao().upsert(card.copy(zeroBalanceSinceEpochDay = zeroSince, updatedAt = now))
    }
}
