package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.db.BindingEntity
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.CardEvaluation
import io.github.wzc666.esimkeeper.domain.CardState
import io.github.wzc666.esimkeeper.domain.Rule

/** 卡详情聚合（详情页/打卡动作的原料） */
data class CardDetail(
    val card: CardEntity,
    val rules: List<Rule>,
    val ruleEntities: List<RuleEntity>,
    val state: CardState,
    val evaluation: CardEvaluation,
    val bindings: List<BindingEntity>,
    val history: List<CheckinEntity>,
    /** 设备 SIM 关联（纯本地）；跳系统设置时用于精确到对应卡 */
    val linkedSubscriptionId: Int?,
)

interface CheckinRepository {
    suspend fun detail(cardId: String): CardDetail?

    /** 活动打卡：重置 ACTIVITY 倒计时；occurredAt 传历史毫秒即补录（null=现在）；ruleId 非空时兼作激活打卡（ACTIVATE_BY） */
    suspend fun activityCheckin(cardId: String, ruleId: String? = null, note: String = "", occurredAt: Long? = null): String

    /**
     * 充值打卡：写记录并把 RECHARGE 规则到期日推到 newExpiryEpochDay；
     * newBalance 同步卡档案零余额起算。
     */
    suspend fun rechargeCheckin(
        cardId: String,
        amount: Double?,
        newExpiryEpochDay: Long?,
        newBalance: Double?,
        note: String = "",
        currency: String? = null,
    ): String

    /** 撤销打卡（软删，历史保留） */
    suspend fun revoke(checkinId: String)
}
