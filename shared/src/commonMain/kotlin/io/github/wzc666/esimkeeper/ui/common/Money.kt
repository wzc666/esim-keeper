package io.github.wzc666.esimkeeper.ui.common

object Money {
    /** 金额显示：整数不带小数点，非整数保留两位。 */
    fun amount(v: Double): String {
        if (v % 1.0 == 0.0) return v.toLong().toString()
        return formatFixed2HalfUp(v)
    }

    /**
     * 与旧版 `String.format(Locale.US, "%.2f", v)` 一致：
     * 按 Double 的最短十进制表示做 HALF_UP（0.125→0.13、1.005→1.01、9.995→10.00），
     * 负数保留旧版的 `-0.00` 输出。
     */
    private fun formatFixed2HalfUp(v: Double): String {
        val raw = v.toString()
        val negative = raw.startsWith("-")
        val unsigned = raw.removePrefix("-")
        val expIndex = unsigned.indexOfFirst { it == 'E' || it == 'e' }
        val mantissa = if (expIndex >= 0) unsigned.substring(0, expIndex) else unsigned
        val exponent = if (expIndex >= 0) unsigned.substring(expIndex + 1).toInt() else 0

        val dot = mantissa.indexOf('.')
        val intPart = if (dot >= 0) mantissa.substring(0, dot) else mantissa
        val fracPart = if (dot >= 0) mantissa.substring(dot + 1) else ""

        // digits 表示的有效数字；decimalPos 是小数点在 digits 中的位置。
        val combined = intPart + fracPart
        var decimalPos = intPart.length + exponent
        var digits = combined
        var leadingZeros = 0
        while (leadingZeros < digits.length - 1 && digits[leadingZeros] == '0') leadingZeros++
        if (leadingZeros > 0) {
            digits = digits.substring(leadingZeros)
            decimalPos -= leadingZeros
        }

        // 目标：abs(v) * 100 四舍五入到整数分。
        val shift = decimalPos - digits.length + 2
        val cents = if (shift >= 0) {
            digits + "0".repeat(shift)
        } else {
            val drop = -shift
            if (drop > digits.length) {
                "0"
            } else {
                val kept = digits.dropLast(drop).ifEmpty { "0" }
                val firstDropped = digits[digits.length - drop]
                if (firstDropped >= '5') addOne(kept) else kept
            }
        }

        val normalized = cents.trimStart('0').ifEmpty { "0" }.padStart(3, '0')
        val whole = normalized.dropLast(2)
        val frac = normalized.takeLast(2)
        val sign = if (negative) "-" else ""
        return "$sign$whole.$frac"
    }

    private fun addOne(digits: String): String {
        val chars = digits.toCharArray()
        var i = chars.lastIndex
        while (i >= 0) {
            if (chars[i] < '9') {
                chars[i] = chars[i] + 1
                return chars.concatToString()
            }
            chars[i] = '0'
            i--
        }
        return "1" + chars.concatToString()
    }

    /** "50 HKD"；历史费用没有币种时显示 "50 未设置"。 */
    fun format(v: Double, currency: String?): String = "${amount(v)} ${currency ?: "未设置"}"
}
