package io.github.wzc666.esimkeeper.domain

/** 规则类型 */
enum class RuleType { ONE_TIME, ACTIVITY, RECHARGE, BALANCE_MIN, ACTIVATE_BY }

/** 卡类型：实体 SIM / eSIM / 其他；历史数据未分类时不写值 */
enum class CardKind { ESIM, SIM, OTHER }

/** 有效活动方式：决定卡详情页展示哪些动作按钮 */
enum class EffectiveActivity { CALL, SMS, DATA, RECHARGE_ONLY, ANY }

/** 休眠容忍度：影响默认提醒起点（EXTREME_LOW → 窗口 25% 起提醒） */
enum class Tolerance { LOW, MID, HIGH, EXTREME_LOW }

/** 风险色：GRAY 仅表示基线未知（不可计算），不代表低危 */
enum class Risk { RED, YELLOW, GREEN, GRAY }

/** 绑定关系处理状态（销号前换绑确认用） */
enum class BindingStatus { BOUND, REBOUND, CLEARED }

/** 充值分档：金额区间 → 延长天数（如 SoSIM 六档） */
data class Tier(val minAmount: Double, val days: Int)

enum class StartBasis { PURCHASE, ACTIVATION }

data class Rule(
    val type: RuleType,
    /** ACTIVITY：周期天数 */
    val cycleDays: Int? = null,
    /**
     * ONE_TIME/RECHARGE：当前到期日；
     * ACTIVITY：保守起算日（最近确知活跃日，如激活/购卡日）——基线未知时按它最坏情况倒计时，
     * 与最近活动打卡取较新者。epochDay，运营商时区口径。
     */
    val expiryEpochDay: Long? = null,
    /** ONE_TIME：起算基准 */
    val startBasis: StartBasis = StartBasis.ACTIVATION,
    /** ACTIVATE_BY：启用截止日 */
    val activateDeadlineEpochDay: Long? = null,
    /** RECHARGE：充值分档表（空 = 手填新到期日） */
    val tiers: List<Tier> = emptyList(),
    /** BALANCE_MIN：余额阈值 */
    val balanceMin: Double? = null,
    /** BALANCE_MIN：零余额连续 N 个月即终止 */
    val zeroBalanceMonths: Int? = null,
    /** 官方窗口总长（天数），仅用于计算默认提醒起点；空 = 180 */
    val windowDays: Int? = null,
    /** 基线未知：置灰引导补录 */
    val baselineUnknown: Boolean = false,
    /** 手动覆盖提醒起点（天） */
    val remindStartOverrideDays: Int? = null,
    /** 官方条款链接（详情页展示、年度复核用；不参与计算） */
    val sourceUrl: String? = null,
    /** 规则实体 id（打卡归属/动作定位；测试可留空） */
    val id: String = "",
)

/** 评估输入：由打卡/档案派生 */
data class CardState(
    val lastActivityEpochDay: Long? = null,
    val balance: Double? = null,
    val zeroBalanceSinceEpochDay: Long? = null,
    /** ACTIVATE_BY 是否已完成首次激活打卡 */
    val activated: Boolean = false,
    val tolerance: Tolerance = Tolerance.MID,
)

data class RuleStatus(
    val rule: Rule,
    /** null = 该规则无到期概念或不可计算 */
    val dueEpochDay: Long? = null,
    val daysLeft: Long? = null,
    val risk: Risk,
    /** ACTIVATE_BY 完成后为 true */
    val completed: Boolean = false,
)

data class CardEvaluation(
    val statuses: List<RuleStatus>,
    /** 严重度聚合：RED > YELLOW > GREEN；全部不可计算 → GRAY */
    val overall: Risk,
    /** 各可计算规则中最近到期的剩余天数 */
    val daysLeft: Long? = null,
)
