package io.github.wzc666.esimkeeper.domain

import java.util.Locale

/** 费用币种：只做格式规范化，不做汇率换算。 */
object Currencies {
    val common = listOf("CNY", "HKD", "USD", "JPY", "EUR", "GBP")

    /** trim + uppercase；匹配 ^[A-Z]{3}$ 返回规范化值，否则 null。 */
    fun normalize(raw: String?): String? {
        val value = raw?.trim()?.uppercase(Locale.US) ?: return null
        return value.takeIf { it.matches(Regex("^[A-Z]{3}$")) }
    }
}
