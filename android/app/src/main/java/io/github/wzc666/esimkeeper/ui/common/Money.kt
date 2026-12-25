package io.github.wzc666.esimkeeper.ui.common

import java.util.Locale

object Money {
    /** 金额显示：整数不带小数点，非整数保留两位。 */
    fun amount(v: Double): String =
        if (v % 1.0 == 0.0) v.toLong().toString() else String.format(Locale.US, "%.2f", v)

    /** "50 HKD"；历史费用没有币种时显示 "50 未设置"。 */
    fun format(v: Double, currency: String?): String = "${amount(v)} ${currency ?: "未设置"}"
}
