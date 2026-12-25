package io.github.wzc666.esimkeeper.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 时间口径：到期一律按运营商时区的日历日计算。 */
object TimeMath {
    /** 指定时区「现在」的 epochDay */
    fun todayEpochDay(now: Instant, zone: ZoneId): Long =
        // 不用 LocalDate.ofInstant（Java 9+，Android API 34 才提供）；minSdk 29 会 NoSuchMethodError
        now.atZone(zone).toLocalDate().toEpochDay()

    /** 运营商时区当天 23:59 的绝对时刻（用于 AlarmManager 精确闹钟） */
    fun endOfDayMillis(epochDay: Long, zone: ZoneId): Long =
        LocalDate.ofEpochDay(epochDay).atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
}
