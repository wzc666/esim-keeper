package io.github.wzc666.esimkeeper.domain

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** 时间口径：到期一律按运营商时区的日历日计算。 */
object TimeMath {
    /** 指定时区「现在」的 epochDay */
    fun todayEpochDay(now: Instant, zone: TimeZone): Long =
        now.toLocalDateTime(zone).date.toEpochDays().toLong()

    /** 运营商时区当天 23:59 的绝对时刻 */
    fun endOfDayMillis(epochDay: Long, zone: TimeZone): Long =
        LocalDate.fromEpochDays(epochDay.toInt()).atTime(23, 59).toInstant(zone).toEpochMilliseconds()
}
