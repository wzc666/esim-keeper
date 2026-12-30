package io.github.wzc666.esimkeeper.domain.parser

/**
 * ICCID 解析：89 + ITU 国家码 + 运营商标识 + 校验位，共 19-20 位。
 * 允许空格/横线分隔；不合法返回 null，绝不抛异常。
 */
data class IccidInfo(val iccid: String, val region: RegionInfo?)

object IccidParser {

    private val ALLOWED_LENGTHS = setOf(19, 20)

    fun parse(raw: String): IccidInfo? {
        val digits = raw.filter { it.isDigit() }
        if (digits.length !in ALLOWED_LENGTHS) return null
        if (!digits.startsWith("89")) return null

        // 地区不在表内 → region 为 null，ICCID 本身有效仍可建档，地区走手选
        return IccidInfo(digits, resolveRegion(digits))
    }

    /** 长码优先回退匹配：3 位 → 2 位 → 1 位（852=香港、86=大陆、44=英国、1=美国） */
    private fun resolveRegion(digits: String): RegionInfo? {
        for (len in RegionTable.supportedLengths) {
            if (digits.length < 2 + len) continue
            val cc = digits.substring(2, 2 + len)
            RegionTable.byIccidCountryCode(cc)?.let { return it }
        }
        return null
    }
}
