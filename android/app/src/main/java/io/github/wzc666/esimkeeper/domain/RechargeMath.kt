package io.github.wzc666.esimkeeper.domain

/**
 * 充值打卡后新到期日计算。
 * 语义：分档表自充值日重算（SoSIM 口径），不加旧到期日。
 */
object RechargeMath {

    /**
     * @param amount 充值金额（分档命中则自动算）
     * @param manualEpochDay 用户手填的新到期日，优先级最高
     * @param todayEpochDay 运营商时区口径的今天
     * @return 新到期日；无法确定时 null（表单要求手填）
     */
    fun newExpiry(
        amount: Double?,
        tiers: List<Tier>,
        todayEpochDay: Long,
        manualEpochDay: Long? = null,
    ): Long? {
        manualEpochDay?.let { return it }
        amount ?: return null
        val days = RuleEngine.applyTiers(amount, tiers) ?: return null
        return todayEpochDay + days
    }
}
