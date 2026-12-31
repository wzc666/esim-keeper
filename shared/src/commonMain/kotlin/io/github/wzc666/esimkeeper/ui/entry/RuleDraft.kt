package io.github.wzc666.esimkeeper.ui.entry

import io.github.wzc666.esimkeeper.data.TiersCodec
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.ui.common.Labels

/**
 * 规则表单草稿（新建与编辑共用）。
 * 全部字符串字段；保存时校验转实体。编辑模式经 [fromEntity] 回填，
 * [toUpdatedEntity] 只覆盖表单覆盖的字段，保留 id/cardId/分档表/有效活动方式。
 */
data class RuleDraft(
    /** 编辑模式：目标实体 id（null = 新建） */
    val editingId: String? = null,
    val type: RuleType = RuleType.RECHARGE,
    /** ACTIVITY：周期天数 */
    val cycleDays: String = "",
    /** ONE_TIME/RECHARGE：到期日 yyyy-MM-dd */
    val expiryDate: String = "",
    /** ONE_TIME：true=按天数（起算日+有效天数），false=指定到期日 */
    val oneTimeByDays: Boolean = true,
    /** ONE_TIME 按天数：起算日 yyyy-MM-dd */
    val startDate: String = "",
    /** ONE_TIME 按天数：有效天数（1..MAX_ONE_TIME_DAYS） */
    val validDays: String = "",
    /** ACTIVATE_BY：截止日 yyyy-MM-dd */
    val activateDeadline: String = "",
    /** BALANCE_MIN */
    val balanceMin: String = "",
    val zeroBalanceMonths: String = "",
    /** 提醒窗口（默认 180） */
    val windowDays: String = "",
    /** 手动覆盖提醒起点（天，可空） */
    val remindStartOverride: String = "",
    /** 充值分档（金额=天数，分号/逗号/换行分隔；仅 RECHARGE 用） */
    val tiersText: String = "",
    /** 规则来源 URL（年度复核用） */
    val sourceUrl: String = "",
    val baselineUnknown: Boolean = false,
    /** 编辑模式保留原分档表编码 */
    private val preservedTiers: String? = null,
) {
    /** ONE_TIME 按天数：由起算日 + 有效天数算出的到期日；未启用或输入非法返回 null */
    fun computedExpiryEpochDay(): Long? {
        if (type != RuleType.ONE_TIME || !oneTimeByDays) return null
        val days = validDays.toIntOrNull()?.takeIf { it in 1..MAX_ONE_TIME_DAYS } ?: return null
        val start = Labels.parseEpochDay(startDate) ?: return null
        return start + days
    }

    /** 校验并转换；缺必填返回 null（表单提示） */
    fun toEntity(): RuleEntity? {
        val encodedTiers: String? = if (type == RuleType.RECHARGE) {
            if (tiersText.isBlank()) null   // 明确清空分档，回退为手填到期日
            else TiersCodec.encode(TiersCodec.parseStrict(tiersText) ?: return null)
        } else preservedTiers

        val base = RuleEntity(
            id = "", cardId = "", type = type.name,
            baselineUnknown = baselineUnknown,
            windowDays = cycleDays.toIntOrNull() ?: windowDays.toIntOrNull(),
            remindStartOverrideDays = remindStartOverride.toIntOrNull(),
            sourceUrl = sourceUrl.trim().takeIf { it.isNotBlank() },
            tiers = encodedTiers,
        )
        return when (type) {
            RuleType.RECHARGE -> {
                // 基线未知（预设/未查到期日）：允许空日期建档，引擎按 GRAY 处理，待办提醒补录
                val d = Labels.parseEpochDay(expiryDate)
                if (d == null && !baselineUnknown) return null
                base.copy(expiryEpochDay = d)
            }

            RuleType.ONE_TIME -> {
                if (oneTimeByDays) {
                    val due = computedExpiryEpochDay() ?: return null
                    base.copy(
                        expiryEpochDay = due,
                        baselineUnknown = false,
                        windowDays = windowDays.toIntOrNull()?.takeIf { it > 0 }
                            ?: validDays.toInt(),
                    )
                } else {
                    val d = Labels.parseEpochDay(expiryDate)
                    if (d == null && !baselineUnknown) return null
                    base.copy(expiryEpochDay = d)
                }
            }

            RuleType.ACTIVITY -> {
                val c = cycleDays.toIntOrNull()?.takeIf { it > 0 } ?: return null
                // 起算日（可选）：最近确知活跃日，与打卡基线取较新
                base.copy(cycleDays = c, windowDays = c, expiryEpochDay = Labels.parseEpochDay(expiryDate))
            }

            RuleType.BALANCE_MIN -> {
                val b = balanceMin.toDoubleOrNull()
                if (b == null && zeroBalanceMonths.isBlank()) return null
                base.copy(balanceMin = b, zeroBalanceMonths = zeroBalanceMonths.toIntOrNull())
            }

            RuleType.ACTIVATE_BY -> {
                val d = Labels.parseEpochDay(activateDeadline) ?: return null
                base.copy(activateDeadlineEpochDay = d)
            }
        }
    }

    /** 编辑模式：只覆盖表单字段，保留 id/cardId/分档表/有效活动方式/核查日期 */
    fun toUpdatedEntity(base: RuleEntity): RuleEntity? {
        val fresh = toEntity() ?: return null
        return base.copy(
            type = fresh.type,
            cycleDays = fresh.cycleDays,
            expiryEpochDay = fresh.expiryEpochDay,
            activateDeadlineEpochDay = fresh.activateDeadlineEpochDay,
            balanceMin = fresh.balanceMin,
            zeroBalanceMonths = fresh.zeroBalanceMonths,
            windowDays = fresh.windowDays,
            baselineUnknown = fresh.baselineUnknown,
            remindStartOverrideDays = fresh.remindStartOverrideDays,
            sourceUrl = fresh.sourceUrl,
            // 分档表：toEntity 已合并 tiersText（未填时回退 preservedTiers）
            tiers = fresh.tiers,
            updatedAt = System.currentTimeMillis(),
        )
    }

    /** 表单里显示的一行摘要 */
    fun summary(): String {
        val label = Labels.ruleType(type)
        return when (type) {
            RuleType.RECHARGE -> "$label · 至 ${expiryDate.ifBlank { "?" }}"
            RuleType.ONE_TIME -> if (oneTimeByDays) {
                val due = computedExpiryEpochDay()
                "$label · ${validDays.ifBlank { "?" }} 天" +
                    (due?.let { " · 至 ${Labels.formatEpochDay(it)}" } ?: "")
            } else {
                "$label · 至 ${expiryDate.ifBlank { "?" }}"
            }
            RuleType.ACTIVITY -> "$label · ${cycleDays.ifBlank { "?" }} 天周期" +
                expiryDate.takeIf { it.isNotBlank() }?.let { " · 自 $it 起算" }.orEmpty()
            RuleType.BALANCE_MIN -> "$label · 下限 ${balanceMin.ifBlank { "?" }}"
            RuleType.ACTIVATE_BY -> "$label · ${activateDeadline.ifBlank { "?" }} 前"
        } + if (baselineUnknown) " · 基线未知" else ""
    }

    companion object {
        /** 从实体回填表单（编辑模式入口） */
        fun fromEntity(e: RuleEntity): RuleDraft = RuleDraft(
            editingId = e.id,
            type = runCatching { RuleType.valueOf(e.type) }.getOrDefault(RuleType.RECHARGE),
            cycleDays = e.cycleDays?.toString().orEmpty(),
            expiryDate = e.expiryEpochDay?.let { Labels.formatEpochDay(it) }.orEmpty(),
            oneTimeByDays = false,
            activateDeadline = e.activateDeadlineEpochDay?.let { Labels.formatEpochDay(it) }.orEmpty(),
            balanceMin = e.balanceMin?.let { it.toString() } ?: "",
            zeroBalanceMonths = e.zeroBalanceMonths?.toString().orEmpty(),
            windowDays = e.windowDays?.toString().orEmpty(),
            remindStartOverride = e.remindStartOverrideDays?.toString().orEmpty(),
            tiersText = TiersCodec.pretty(e.tiers),
            sourceUrl = e.sourceUrl.orEmpty(),
            baselineUnknown = e.baselineUnknown,
            preservedTiers = e.tiers,
        )

        internal fun toCodecDto(draft: RuleDraft): RuleDraftDto = RuleDraftDto(
            editingId = draft.editingId,
            type = draft.type.name,
            cycleDays = draft.cycleDays,
            expiryDate = draft.expiryDate,
            oneTimeByDays = draft.oneTimeByDays,
            startDate = draft.startDate,
            validDays = draft.validDays,
            activateDeadline = draft.activateDeadline,
            balanceMin = draft.balanceMin,
            zeroBalanceMonths = draft.zeroBalanceMonths,
            windowDays = draft.windowDays,
            remindStartOverride = draft.remindStartOverride,
            tiersText = draft.tiersText,
            sourceUrl = draft.sourceUrl,
            baselineUnknown = draft.baselineUnknown,
            preservedTiers = draft.preservedTiers,
        )

        internal fun fromCodecDto(dto: RuleDraftDto): RuleDraft? = runCatching {
            RuleDraft(
                editingId = dto.editingId,
                type = RuleType.valueOf(dto.type),
                cycleDays = dto.cycleDays,
                expiryDate = dto.expiryDate,
                oneTimeByDays = dto.oneTimeByDays,
                startDate = dto.startDate,
                validDays = dto.validDays,
                activateDeadline = dto.activateDeadline,
                balanceMin = dto.balanceMin,
                zeroBalanceMonths = dto.zeroBalanceMonths,
                windowDays = dto.windowDays,
                remindStartOverride = dto.remindStartOverride,
                tiersText = dto.tiersText,
                sourceUrl = dto.sourceUrl,
                baselineUnknown = dto.baselineUnknown,
                preservedTiers = dto.preservedTiers,
            )
        }.getOrNull()

        const val MAX_ONE_TIME_DAYS = 36500
    }
}
