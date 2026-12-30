package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.CardState
import io.github.wzc666.esimkeeper.domain.Rule
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.StartBasis
import io.github.wzc666.esimkeeper.domain.Tier
import io.github.wzc666.esimkeeper.domain.Tolerance
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** 分档表列编码："20.0=30;33.0=60"（无聊可读，避免引序列化插件） */
object TiersCodec {
    fun encode(tiers: List<Tier>): String =
        tiers.joinToString(";") { "${it.minAmount}=${it.days}" }

    /** 中文 IME 默认输出全角符号/数字：统一成 ASCII 再解析 */
    private fun normalize(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            append(
                when {
                    c == '＝' -> '='
                    c == '，' || c == '、' -> ','
                    c == '；' -> ';'
                    c == '．' || c == '。' -> '.'
                    c.code in 0xFF10..0xFF19 -> '0' + (c.code - 0xFF10)
                    c.code == 0x3000 -> ' '
                    else -> c
                },
            )
        }
    }

    fun decode(raw: String?): List<Tier> {
        if (raw.isNullOrBlank()) return emptyList()
        return normalize(raw).split(';', ',', '\n').mapNotNull { part ->
            val bits = part.split('=')
            if (bits.size != 2) return@mapNotNull null
            runCatching { Tier(bits[0].trim().toDouble(), bits[1].trim().toInt()) }.getOrNull()
        }
    }

    /**
     * 表单严格解析：任一条目非法、金额为负或天数非正 → null。
     * 不静默丢弃坏条目（用户输入 "20=30;abc" 时必须报错，而不是只存半张表）。
     */
    fun parseStrict(raw: String): List<Tier>? {
        val parts = normalize(raw).split(';', ',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        return parts.map { part ->
            val bits = part.split('=')
            if (bits.size != 2) return null
            val amount = bits[0].trim().toDoubleOrNull() ?: return null
            val days = bits[1].trim().toIntOrNull() ?: return null
            if (amount < 0 || days <= 0) return null
            Tier(amount, days)
        }
    }

    /** 编辑框回填：统一成 "20=30; 33=60" */
    fun pretty(raw: String?): String =
        decode(raw).joinToString("; ") { tier ->
            val amount = if (tier.minAmount % 1.0 == 0.0) tier.minAmount.toLong().toString()
            else tier.minAmount.toString()
            "$amount=${tier.days}"
        }
}

fun RuleEntity.toDomain(): Rule = Rule(
    id = id,
    type = RuleType.valueOf(type),
    cycleDays = cycleDays,
    expiryEpochDay = expiryEpochDay,
    startBasis = startBasis?.let { StartBasis.valueOf(it) } ?: StartBasis.ACTIVATION,
    activateDeadlineEpochDay = activateDeadlineEpochDay,
    tiers = TiersCodec.decode(tiers),
    remindStartOverrideDays = remindStartOverrideDays,
    sourceUrl = sourceUrl,
    zeroBalanceMonths = zeroBalanceMonths,
    balanceMin = balanceMin,
    windowDays = windowDays,
    baselineUnknown = baselineUnknown,
)

/**
 * 由打卡/档案派生 CardState（RuleEngine 的评估输入）。
 * 纯查询逻辑，Robolectric 可测。
 */
suspend fun EsimDatabase.stateFor(card: CardEntity): CardState {
    val zone: TimeZone = RegionTable.zoneOfIso(card.regionIso)
    val lastMs = checkinDao().latestActivityAt(card.id)
    val lastActivityDay = lastMs?.let {
        Instant.fromEpochMilliseconds(it).toLocalDateTime(zone).date.toEpochDays().toLong()
    }
    val balance = checkinDao().latestBalanceCheckin(card.id)?.newBalance
    val activateRules = ruleDao().byCard(card.id)
        .filter { it.type == RuleType.ACTIVATE_BY.name }
    val activated = activateRules.any { checkinDao().countForRule(it.id) > 0 }

    return CardState(
        lastActivityEpochDay = lastActivityDay,
        balance = balance,
        zeroBalanceSinceEpochDay = card.zeroBalanceSinceEpochDay,
        activated = activated,
        tolerance = runCatching { Tolerance.valueOf(card.tolerance) }.getOrDefault(Tolerance.MID),
    )
}
