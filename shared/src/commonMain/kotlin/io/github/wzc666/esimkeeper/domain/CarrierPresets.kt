package io.github.wzc666.esimkeeper.domain

import io.github.wzc666.esimkeeper.domain.RuleType

/**
 * 建档快速预设。
 * 事实依据 —— CLUB Sim 官方 FAQ：最后组合到期后 365 日内续任意组合即保号；
 * 3HK 储值卡默认 180 日、余额查询 ##107#；旅行 eSIM 通常无号码，仅一次性有效期。
 */
data class CarrierPreset(
    val label: String,
    val carrier: String,
    val regionIso: String?,
    val ussdCode: String? = null,
    val rule: RulePreset? = null,
)

data class RulePreset(
    val type: RuleType,
    /** Club Sim / 储值卡的到期日在运营商 App 里查，先按基线未知建卡，待办会提醒补录 */
    val baselineUnknown: Boolean = false,
)

object CarrierPresets {
    val CLUB_SIM_HK = CarrierPreset(
        label = "CLUB Sim（香港）",
        carrier = "CLUB Sim",
        regionIso = "HK",
        rule = RulePreset(RuleType.RECHARGE, baselineUnknown = true),
    )
    val THREE_HK = CarrierPreset(
        label = "3HK 储值卡（香港）",
        carrier = "3HK",
        regionIso = "HK",
        ussdCode = "##107#",
        rule = RulePreset(RuleType.RECHARGE, baselineUnknown = true),
    )
    val TRAVEL_ESIM = CarrierPreset(
        label = "旅行 eSIM（一次性）",
        carrier = "",
        regionIso = null,
        rule = RulePreset(RuleType.ONE_TIME),
    )

    val all = listOf(CLUB_SIM_HK, THREE_HK, TRAVEL_ESIM)
}
