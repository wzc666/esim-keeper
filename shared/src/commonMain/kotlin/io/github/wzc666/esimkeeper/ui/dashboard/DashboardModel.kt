package io.github.wzc666.esimkeeper.ui.dashboard

import io.github.wzc666.esimkeeper.data.DeviceSim
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.SimLinkEntity
import io.github.wzc666.esimkeeper.domain.CardEvaluation
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.RuleSelection
import io.github.wzc666.esimkeeper.domain.RuleStatus
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.RuleEngine
import io.github.wzc666.esimkeeper.domain.TimeMath
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import io.github.wzc666.esimkeeper.ui.common.TaskAction
import kotlinx.datetime.Instant

/** 设备实况徽章：档案为准，实况只是对照 */
enum class SimBadge(val label: String) {
    ENABLED("已启用"), DISABLED("未启用"), NOT_INSTALLED("未安装");
}

data class DashboardRow(
    val card: CardEntity,
    val evaluation: CardEvaluation,
    val badge: SimBadge,
)

enum class DashFilter(val label: String) {
    ALL("全部"), ACTION("待处理"), DRAFT("草稿");
}

/** 看板任务：卡片 + 最近规则的下一步动作 */
data class CardTask(
    val row: DashboardRow,
    val action: TaskAction,
    val ruleId: String,
    /** null = 无到期概念（如低余额告警） */
    val daysLeft: Long?,
)

data class DashboardUi(
    /** 排序：危险度 红>黄>绿 → 基线未知灰垫后 → 草稿最后；同级剩余天数升序 */
    val rows: List<DashboardRow>,
    /** 30 天内到期 / 低余额 RED：看板「接下来要做」 */
    val tasks: List<CardTask>,
    /** 无规则 / 基线未知：待补录，不做就地动作 */
    val setupRows: List<DashboardRow>,
    val draftCount: Int,
    /** 云端 Token/地址未配置：App 端收不到任何提醒 */
    val reminderSetupNeeded: Boolean = false,
) {
    /** 去重后的待处理卡数（同一张卡可同时出现在任务区与待补录区） */
    val actionCount: Int get() = (tasks.map { it.row.card.id } + setupRows.map { it.card.id }).toSet().size

    fun filtered(f: DashFilter): List<DashboardRow> = when (f) {
        DashFilter.ALL -> rows
        DashFilter.ACTION -> {
            val ids = (tasks.map { it.row.card.id } + setupRows.map { it.card.id }).toSet()
            rows.filter { it.card.id in ids }
        }
        DashFilter.DRAFT -> rows.filter { it.card.status == CardStatus.DRAFT.name }
    }
}

/** 搜索匹配（过滤逻辑见 [DashboardViewBuilder]） */
object DashboardSearch {
    fun matches(row: DashboardRow, q: String): Boolean {
        val region = RegionTable.byIso(row.card.regionIso)?.displayName
        return listOf(row.card.name, row.card.number, row.card.carrier, region)
            .any { it?.contains(q, ignoreCase = true) == true }
    }
}

/** 筛选 + 搜索 → 实际要显示的三区（不重复） */
data class DashboardView(
    val tasks: List<CardTask>,
    val setupRows: List<DashboardRow>,
    val rows: List<DashboardRow>,
    /** 无任何可展示项时的空态文案；有内容为 null */
    val emptyText: String?,
)

object DashboardViewBuilder {
    /**
     * 搜索时忽略筛选：命中的任务/待补录进各自分区，其余命中的卡进列表；
     * 不搜索时按筛选：ALL/ACTION 显示分区（列表不含已在分区内的卡），DRAFT 只列草稿。
     */
    fun build(ui: DashboardUi, filter: DashFilter, query: String): DashboardView {
        val q = query.trim()
        val searching = q.isNotEmpty()
        val matchedIds = if (searching) {
            ui.rows.filter { DashboardSearch.matches(it, q) }.map { it.card.id }.toSet()
        } else null

        val showSections = searching || filter == DashFilter.ALL || filter == DashFilter.ACTION
        val tasks = if (showSections) {
            ui.tasks.filter { matchedIds == null || it.row.card.id in matchedIds }
        } else emptyList()
        val setupRows = if (showSections) {
            ui.setupRows.filter { matchedIds == null || it.card.id in matchedIds }
        } else emptyList()
        val sectionIds = (tasks.map { it.row.card.id } + setupRows.map { it.card.id }).toSet()

        val rows = when {
            searching -> ui.rows.filter { it.card.id in matchedIds!! && it.card.id !in sectionIds }
            filter == DashFilter.ALL -> ui.rows.filter { it.card.id !in sectionIds }
            filter == DashFilter.ACTION -> emptyList()
            filter == DashFilter.DRAFT -> ui.rows.filter { it.card.status == CardStatus.DRAFT.name }
            else -> emptyList()
        }
        val emptyText = if (tasks.isEmpty() && setupRows.isEmpty() && rows.isEmpty()) {
            when {
                searching -> "没有匹配的卡"
                filter == DashFilter.ACTION -> "没有需要处理的卡"
                else -> "该筛选下暂无卡片"
            }
        } else null
        return DashboardView(tasks, setupRows, rows, emptyText)
    }
}

/** 任务对应的规则状态（副标题/动作与 task.ruleId 保持同一条规则） */
fun ruleOfTask(row: DashboardRow, task: CardTask): RuleStatus? =
    row.evaluation.statuses.firstOrNull { it.rule.id == task.ruleId }

/** 纯函数：档案 + 实况 → 看板行；无 Android 依赖，可 JUnit 直测 */
object DashboardComposer {

    fun compose(
        now: Instant,
        cards: List<CardEntity>,
        rulesByCard: Map<String, List<io.github.wzc666.esimkeeper.domain.Rule>>,
        states: Map<String, io.github.wzc666.esimkeeper.domain.CardState>,
        links: List<SimLinkEntity>,
        sims: List<DeviceSim>,
        reminderSetupNeeded: Boolean = false,
    ): DashboardUi {
        val rows = cards.map { card ->
            val zone = RegionTable.zoneOfIso(card.regionIso)
            val today = TimeMath.todayEpochDay(now, zone)
            val rules = rulesByCard[card.id].orEmpty()
            val state = states[card.id] ?: io.github.wzc666.esimkeeper.domain.CardState()
            val evaluation = RuleEngine.evaluate(rules, state, today)
            DashboardRow(card, evaluation, badgeOf(card.id, links, sims))
        }

        val sorted = rows.sortedWith(
            compareBy<DashboardRow> { severityRank(it.evaluation.overall) }
                .thenBy { it.evaluation.daysLeft ?: Long.MAX_VALUE }
                .thenBy { it.card.status == CardStatus.DRAFT.name }
        )

        val active = sorted.filter { it.card.status != CardStatus.DRAFT.name }
        // 规则级判断：无规则，或存在未完成且 GRAY 的规则；已完成规则不计入待补录
        val setupRows = active.filter { row ->
            val statuses = row.evaluation.statuses
            statuses.isEmpty() || statuses.any { !it.completed && it.risk == Risk.GRAY }
        }
        val tasks = active.mapNotNull { taskOf(it) }.sortedWith(
            compareBy<CardTask> { it.daysLeft ?: Long.MAX_VALUE }
                .thenBy { severityRank(it.row.evaluation.overall) },
        )

        return DashboardUi(
            rows = sorted,
            tasks = tasks,
            setupRows = setupRows,
            draftCount = rows.count { it.card.status == CardStatus.DRAFT.name },
            reminderSetupNeeded = reminderSetupNeeded,
        )
    }

    /** 与详情主按钮共用 [RuleSelection.dashboardTask] 的选规则逻辑 */
    private fun taskOf(row: DashboardRow): CardTask? {
        val chosen = RuleSelection.dashboardTask(row.evaluation.statuses) ?: return null
        val action = actionOf(chosen.rule.type, chosen.completed) ?: return null
        return CardTask(row, action, chosen.rule.id, chosen.daysLeft)
    }

    internal fun actionOf(type: RuleType, completed: Boolean = false): TaskAction? = when {
        completed -> null
        type == RuleType.ACTIVITY -> TaskAction.CHECKIN
        type == RuleType.RECHARGE || type == RuleType.BALANCE_MIN -> TaskAction.RECHARGE
        type == RuleType.ONE_TIME -> TaskAction.EXPENSE
        type == RuleType.ACTIVATE_BY -> TaskAction.ACTIVATE
        else -> null
    }

    /** 红最前(0)，绿最后(3) */
    private fun severityRank(risk: Risk): Int = RuleSelection.riskRank(risk)

    /**
     * 徽章三态：无关联 → 未安装；有关联且当前在启用列表 → 已启用；有关联但设备读不到 → 未启用。
     */
    fun badgeOf(cardId: String, links: List<SimLinkEntity>, sims: List<DeviceSim>): SimBadge {
        val link = links.firstOrNull { it.cardId == cardId } ?: return SimBadge.NOT_INSTALLED
        return if (sims.any { it.subscriptionId == link.subscriptionId }) SimBadge.ENABLED
        else SimBadge.DISABLED
    }
}
