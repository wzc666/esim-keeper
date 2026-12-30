package io.github.wzc666.esimkeeper.data.sync

import io.github.wzc666.esimkeeper.data.db.BindingEntity
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.data.db.RuleEntity

// ---- 实体 ↔ 行 ----

fun CardEntity.toRow(deviceId: String) = CardRow(
    id, name, number, carrier, ussdCode, regionIso, tolerance, note, status,
    archivedAt, zeroBalanceSinceEpochDay, updatedAt, deviceId, deletedAt, cardKind,
)

fun CardRow.toEntity() = CardEntity(
    id, name, number, carrier, ussdCode, regionIso, tolerance, note, status,
    archivedAt, zeroBalanceSinceEpochDay, updatedAt, deviceId, deletedAt, cardKind,
)

fun RuleEntity.toRow(deviceId: String) = RuleRow(
    id, cardId, type, effectiveActivity, cycleDays, expiryEpochDay, startBasis,
    activateDeadlineEpochDay, tiers, balanceMin, zeroBalanceMonths, windowDays,
    if (baselineUnknown) 1 else 0, remindStartOverrideDays, sourceUrl, verifiedAt,
    updatedAt, deviceId, deletedAt,
)

fun RuleRow.toEntity() = RuleEntity(
    id, cardId, type, effectiveActivity, cycleDays, expiryEpochDay, startBasis,
    activateDeadlineEpochDay, tiers, balanceMin, zeroBalanceMonths, windowDays,
    baselineUnknown != 0, remindStartOverrideDays, sourceUrl, verifiedAt,
    updatedAt, deviceId, deletedAt,
)

fun CheckinEntity.toRow(deviceId: String) = CheckinRow(
    id, cardId, ruleId, kind, occurredAt, amount, newExpiryEpochDay, prevExpiryEpochDay,
    newBalance, note, revokedAt, deviceId, updatedAt,
)

fun CheckinRow.toEntity() = CheckinEntity(
    id, cardId, ruleId, kind, occurredAt, amount, newExpiryEpochDay, prevExpiryEpochDay,
    newBalance, note, revokedAt, deviceId, updatedAt,
)

fun BindingEntity.toRow(deviceId: String) = BindingRow(
    id, cardId, service, accountHint, status, handledAt, updatedAt, deviceId, deletedAt,
)

fun BindingRow.toEntity() = BindingEntity(
    id, cardId, service, accountHint, status, handledAt, updatedAt, deviceId, deletedAt,
)

fun ExpenseEntity.toRow(deviceId: String) = ExpenseRow(
    id, cardId, category, amount, currency, occurredAt, note, sourceCheckinId,
    updatedAt, deviceId, deletedAt,
)

fun ExpenseRow.toEntity() = ExpenseEntity(
    id, cardId, category, amount, currency, occurredAt, note, sourceCheckinId,
    updatedAt, deviceId, deletedAt,
)
