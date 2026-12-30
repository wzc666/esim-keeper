package io.github.wzc666.esimkeeper.domain.parser

import kotlinx.datetime.TimeZone

/**
 * ICCID 前缀 → 地区映射（ITU/E.164 国家码口径：ICCID 第 3 位起 1-3 位）。
 * 表不全时返回 null，由用户手选地区——不猜。
 */
data class RegionInfo(val iso: String, val displayName: String, val zoneId: String)

object RegionTable {
    // ITU 国家码（ICCID 中跟在 89 之后）：852=香港、86=大陆、44=英国、1=美国
    private val table: Map<String, RegionInfo> = mapOf(
        "852" to RegionInfo("HK", "香港", "Asia/Hong_Kong"),
        "86" to RegionInfo("CN", "中国大陆", "Asia/Shanghai"),
        "44" to RegionInfo("GB", "英国", "Europe/London"),
        "1" to RegionInfo("US", "美国", "America/New_York"),
        "81" to RegionInfo("JP", "日本", "Asia/Tokyo"),
        "65" to RegionInfo("SG", "新加坡", "Asia/Singapore"),
        "853" to RegionInfo("MO", "澳门", "Asia/Macau"),
        "886" to RegionInfo("TW", "台湾", "Asia/Taipei"),
        "63" to RegionInfo("PH", "菲律宾", "Asia/Manila"),
        "61" to RegionInfo("AU", "澳大利亚", "Australia/Sydney"),
        "49" to RegionInfo("DE", "德国", "Europe/Berlin"),
        "33" to RegionInfo("FR", "法国", "Europe/Paris"),
    )

    fun byIccidCountryCode(code: String): RegionInfo? = table[code]

    /** ISO 反查（卡档案存 regionIso） */
    fun byIso(iso: String?): RegionInfo? = iso?.let { i -> table.values.firstOrNull { it.iso == i } }

    /** 到期判断用的运营商时区；未知地区回退设备时区 */
    fun zoneOfIso(iso: String?): TimeZone =
        byIso(iso)?.zoneId?.let { TimeZone.of(it) } ?: TimeZone.currentSystemDefault()

    /** 长码优先的匹配长度顺序（IccidParser 用） */
    val supportedLengths: List<Int> = listOf(3, 2, 1)

    /** 全部已知地区（录入下拉用） */
    fun allRegions(): List<RegionInfo> = table.values.toList()
}
