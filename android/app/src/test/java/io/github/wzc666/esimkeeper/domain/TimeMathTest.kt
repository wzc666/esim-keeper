package io.github.wzc666.esimkeeper.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 到期口径按运营商时区：设备/人所在地不改变判定。 */
class TimeMathTest {

    private val hongKong: ZoneId = ZoneId.of("Asia/Hong_Kong")
    private val utc: ZoneId = ZoneId.of("UTC")

    @Test
    fun sameInstant_hkDateAheadOfUtc_crossingMidnight() {
        // 2026-11-22T00:30 香港时间 = 2026-11-21T16:30 UTC
        val instant = Instant.parse("2026-11-21T16:30:00Z")
        assertEquals(LocalDate.parse("2026-11-22").toEpochDay(), TimeMath.todayEpochDay(instant, hongKong))
        assertEquals(LocalDate.parse("2026-11-21").toEpochDay(), TimeMath.todayEpochDay(instant, utc))
    }

    @Test
    fun hkDayEnd_is1559Utc() {
        val epochDay = LocalDate.parse("2026-11-21").toEpochDay()
        assertEquals(Instant.parse("2026-11-21T15:59:00Z").toEpochMilli(), TimeMath.endOfDayMillis(epochDay, hongKong))
    }
}
