package io.github.wzc666.esimkeeper.ui.common

import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import kotlinx.datetime.Instant
import kotlinx.datetime.toLocalDateTime

/** 打卡时间展示：按卡所属运营商时区还原日期（与入库口径一致）。 */
object CheckinTime {
    fun formatDay(occurredAtMillis: Long, regionIso: String?): String =
        Instant.fromEpochMilliseconds(occurredAtMillis)
            .toLocalDateTime(RegionTable.zoneOfIso(regionIso))
            .date
            .toString()
}
