package io.github.wzc666.esimkeeper.ui.common

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlinx.datetime.Instant

class CheckinTimeTest {

    // 2026-11-20T16:00:00Z = 香港 11-21 00:00，纽约 11-20 11:00
    private val ms = Instant.parse("2026-11-20T16:00:00Z").toEpochMilliseconds()

    @Test
    fun hkCard_formatsByHkDay() = assertEquals("2026-11-21", CheckinTime.formatDay(ms, "HK"))

    @Test
    fun usCard_formatsByUsDay() = assertEquals("2026-11-20", CheckinTime.formatDay(ms, "US"))
}
