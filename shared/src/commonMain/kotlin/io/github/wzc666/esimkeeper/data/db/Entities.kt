package io.github.wzc666.esimkeeper.data.db

import androidx.room3.Entity
import androidx.room3.PrimaryKey

enum class CardStatus { DRAFT, ACTIVE, ARCHIVED }

@Entity(tableName = "cards")
data class CardEntity(
    @PrimaryKey val id: String,
    val name: String,
    val number: String? = null,
    val carrier: String? = null,
    /** 详情页一键拨出（CMHK *111#、3HK/SmarTone *122#） */
    val ussdCode: String? = null,
    /** RegionInfo.iso，如 HK；为空时到期判断用设备时区 */
    val regionIso: String? = null,
    /** Tolerance.name */
    val tolerance: String = "MID",
    val note: String = "",
    /** CardStatus.name */
    val status: String = CardStatus.ACTIVE.name,
    val archivedAt: Long? = null,
    /** 零余额起算日（epochDay，运营商时区口径），BALANCE_MIN 用 */
    val zeroBalanceSinceEpochDay: Long? = null,
    val updatedAt: Long = 0L,
    val deviceId: String = "",
    val deletedAt: Long? = null,
    /** CardKind.name；null = 历史数据未分类 */
    val cardKind: String? = null,
)

@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey val id: String,
    val cardId: String,
    /** RuleType.name */
    val type: String,
    /** EffectiveActivity.name，可空（详见领域模型） */
    val effectiveActivity: String? = null,
    val cycleDays: Int? = null,
    /** ONE_TIME/RECHARGE：当前到期日；ACTIVITY：保守起算日（最近确知活跃日，见 Rule.expiryEpochDay） */
    val expiryEpochDay: Long? = null,
    /** StartBasis.name */
    val startBasis: String? = null,
    val activateDeadlineEpochDay: Long? = null,
    /** 分档表编码 "20.0=30;33.0=60"，见 TiersCodec */
    val tiers: String? = null,
    val balanceMin: Double? = null,
    val zeroBalanceMonths: Int? = null,
    val windowDays: Int? = null,
    val baselineUnknown: Boolean = false,
    val remindStartOverrideDays: Int? = null,
    val sourceUrl: String? = null,
    /** 上次核查日期（epochDay） */
    val verifiedAt: Long? = null,
    val updatedAt: Long = 0L,
    val deviceId: String = "",
    val deletedAt: Long? = null,
)

@Entity(tableName = "checkins")
data class CheckinEntity(
    @PrimaryKey val id: String,
    val cardId: String,
    /** 关联规则（ACTIVITY/ACTIVATE_BY 打卡会带；RECHARGE 可空） */
    val ruleId: String? = null,
    /** ACTIVITY / RECHARGE */
    val kind: String,
    /** epochMillis */
    val occurredAt: Long,
    val amount: Double? = null,
    val newExpiryEpochDay: Long? = null,
    /** 撤销时回滚 RECHARGE 规则到期日用的前值 */
    val prevExpiryEpochDay: Long? = null,
    val newBalance: Double? = null,
    val note: String = "",
    /** 撤销 = 软删，历史保留 */
    val revokedAt: Long? = null,
    val deviceId: String = "",
    val updatedAt: Long = 0L,
)

@Entity(tableName = "expenses")
data class ExpenseEntity(
    @PrimaryKey val id: String,
    val cardId: String? = null,
    /** ExpenseCategory.name */
    val category: String,
    val amount: Double,
    /** ISO-4217 三位大写；null 仅用于迁移来的历史充值 */
    val currency: String? = null,
    /** epochMillis */
    val occurredAt: Long,
    val note: String = "",
    /** 由充值打卡自动生成时记录 checkins.id */
    val sourceCheckinId: String? = null,
    val updatedAt: Long = 0L,
    val deviceId: String = "",
    val deletedAt: Long? = null,
)

@Entity(tableName = "bindings")
data class BindingEntity(
    @PrimaryKey val id: String,
    val cardId: String,
    val service: String,
    val accountHint: String = "",
    /** BOUND / REBOUND / CLEARED */
    val status: String = "BOUND",
    val handledAt: Long? = null,
    val updatedAt: Long = 0L,
    val deviceId: String = "",
    val deletedAt: Long? = null,
)

/** 纯本地表：设备 SIM ↔ 档案卡关联，不参与云同步（subscriptionId 跨设备无意义） */
@Entity(tableName = "sim_links", primaryKeys = ["subscriptionId", "deviceId"])
data class SimLinkEntity(
    val subscriptionId: Int,
    val deviceId: String,
    val simSlot: Int,
    val carrierName: String? = null,
    val cardId: String? = null,
)

/** 提醒水位：每 (卡,阈值,日) 一条，当日去重 */
@Entity(tableName = "notification_log", primaryKeys = ["cardId", "threshold", "day"])
data class NotificationLogEntity(
    val cardId: String,
    val threshold: Int,
    /** 当日（设备时区 epochDay） */
    val day: Long,
    val notifiedAt: Long,
)
