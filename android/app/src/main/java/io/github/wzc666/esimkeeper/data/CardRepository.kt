package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.data.db.SimLinkEntity

/** 设备侧当前可读到的 SIM（仅启用中的；未启用 profile 无特权读不到） */
data class DeviceSim(
    val subscriptionId: Int,
    val slot: Int,
    val carrierName: String?,
    /** ISO 国家码（来自 SubscriptionInfo.countryIso，小写） */
    val countryIso: String?,
)

interface DeviceSimReader {
    /** 无 READ_PHONE_STATE 权限时返回空表（实况徽章全部退化为未安装） */
    suspend fun sims(): List<DeviceSim>
}

/** 看板输入：档案 + 规则(领域模型) + sim 关联，Composer 的原料 */
data class DashboardInputs(
    val cards: List<CardEntity>,
    /** cardId → 该卡规则（已转领域模型） */
    val rulesByCard: Map<String, List<io.github.wzc666.esimkeeper.domain.Rule>>,
    val states: Map<String, io.github.wzc666.esimkeeper.domain.CardState>,
    val links: List<SimLinkEntity>,
)

interface CardRepository {
    suspend fun dashboardInputs(): DashboardInputs

    /** 新建档（正式状态） + 规则，返回卡 id */
    suspend fun createCard(
        name: String,
        cardKind: String?,
        number: String?,
        carrier: String?,
        regionIso: String?,
        tolerance: String,
        ussdCode: String?,
        rules: List<RuleEntity>,
        note: String = "",
    ): String

    /** 绑定关系：丢号换绑清单的原料 */
    suspend fun addBinding(cardId: String, service: String, accountHint: String): String

    /** 标记绑定关系处理状态（BOUND/REBOUND/CLEARED） */
    suspend fun updateBindingStatus(bindingId: String, status: io.github.wzc666.esimkeeper.domain.BindingStatus)

    /** 软删绑定关系（保留同步墓碑） */
    suspend fun deleteBinding(bindingId: String)

    /** 归档（保留历史；调用方负责先过换绑确认） */
    suspend fun archiveCard(cardId: String)

    /** 已归档卡（设置页“已归档号码”） */
    suspend fun archivedCards(): List<CardEntity>

    /** 从归档恢复为正式；推进 updatedAt 保证多端同步不被旧 ARCHIVED 覆盖 */
    suspend fun restoreCard(cardId: String)

    /** SIM 实况一键建档后回写设备关联 */
    suspend fun addSimLink(subscriptionId: Int, slot: Int, carrierName: String?, countryIso: String?, cardId: String)

    /** 二次编辑：追加规则 / 更新规则（软删）/ 更新卡基础信息 */
    suspend fun addRule(cardId: String, rule: RuleEntity)
    suspend fun updateRule(rule: RuleEntity)
    suspend fun deleteRule(ruleId: String)
    suspend fun updateCard(card: io.github.wzc666.esimkeeper.data.db.CardEntity)

    /** 演示数据（仅 debug、空库时插入；N10 验收前移除） */
    suspend fun seedDemoIfEmpty()
}
