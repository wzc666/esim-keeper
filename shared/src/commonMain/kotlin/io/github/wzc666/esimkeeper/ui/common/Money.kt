package io.github.wzc666.esimkeeper.ui.common

import kotlin.math.abs
import kotlin.math.round

object Money {
    /** 金额显示：整数不带小数点，非整数保留两位。 */
    fun amount(v: Double): String {
        if (v % 1.0 == 0.0) return v.toLong().toString()
        val cents = round(v * 100).toLong()
        val sign = if (cents < 0) "-" else ""
        val absCents = abs(cents)
        return "$sign${absCents / 100}.${(absCents % 100).toString().padStart(2, '0')}"
    }

    /** "50 HKD"；历史费用没有币种时显示 "50 未设置"。 */
    fun format(v: Double, currency: String?): String = "${amount(v)} ${currency ?: "未设置"}"
}
