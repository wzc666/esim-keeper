package io.github.wzc666.esimkeeper.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class MoneyTest {

    @Test
    fun amount_roundsDecimalHalfUp_likeOldFormatter() {
        assertEquals("0.13", Money.amount(0.125))
        assertEquals("1.01", Money.amount(1.005))
        assertEquals("12.35", Money.amount(12.345))
        assertEquals("10.00", Money.amount(9.995))
    }

    @Test
    fun amount_negativeValues_roundHalfUp() {
        assertEquals("-0.13", Money.amount(-0.125))
        assertEquals("-1.01", Money.amount(-1.005))
        assertEquals("-12.35", Money.amount(-12.345))
        assertEquals("-10.00", Money.amount(-9.995))
    }

    @Test
    fun amount_integers_keepOldShortFormat() {
        assertEquals("0", Money.amount(0.0))
        assertEquals("10", Money.amount(10.0))
        assertEquals("-10", Money.amount(-10.0))
        assertEquals("2.68", Money.amount(2.675))
    }

    @Test
    fun amount_tinyNegative_keepsOldSignedZero() {
        assertEquals("-0.00", Money.amount(-0.004))
        assertEquals("0.00", Money.amount(0.004))
    }
}
