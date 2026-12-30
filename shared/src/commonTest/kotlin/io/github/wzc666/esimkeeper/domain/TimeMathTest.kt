package io.github.wzc666.esimkeeper.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** 到期口径按运营商时区：设备/人所在地不改变判定。 */
class TimeMathTest {

    private val hongKong: TimeZone = TimeZone.of("Asia/Hong_Kong")
    private val utc: TimeZone = TimeZone.of("UTC")

    @Test
    fun sameInstant_hkDateAheadOfUtc_crossingMidnight() {
        // 2026-11-22T00:30 香港时间 = 2026-11-21T16:30 UTC
        val instant = Instant.parse("2026-11-21T16:30:00Z")
        assertEquals(LocalDate.parse("2026-11-22").toEpochDays().toLong(), TimeMath.todayEpochDay(instant, hongKong))
        assertEquals(LocalDate.parse("2026-11-21").toEpochDays().toLong(), TimeMath.todayEpochDay(instant, utc))
    }

    @Test
    fun hkDayEnd_is1559Utc() {
        val epochDay = LocalDate.parse("2026-11-21").toEpochDays().toLong()
        assertEquals(Instant.parse("2026-11-21T15:59:00Z").toEpochMilliseconds(), TimeMath.endOfDayMillis(epochDay, hongKong))
    }

    @Test
    fun usEastern_lateEvening_isStillPreviousLocalDay() {
        // 2026-11-22T04:30Z = 纽约 2026-11-21 23:30（EST, UTC-5）
        val instant = Instant.parse("2026-11-22T04:30:00Z")
        val newYork = TimeZone.of("America/New_York")
        assertEquals(LocalDate.parse("2026-11-21").toEpochDays().toLong(), TimeMath.todayEpochDay(instant, newYork))
    }
}
