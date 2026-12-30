package io.github.wzc666.esimkeeper.ui.dashboard

import io.github.wzc666.esimkeeper.data.DeviceSim
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.SimLinkEntity
import io.github.wzc666.esimkeeper.domain.CardState
import io.github.wzc666.esimkeeper.domain.Rule
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.ui.common.TaskAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

/** DashboardComposer 纯函数单测。 */
class DashboardComposerTest {

    private val now: Instant = Instant.parse("2026-11-21T16:30:00Z") // 香港已是 11-22 00:30
    private val today: Long = LocalDate.parse("2026-11-22").toEpochDays().toLong() // HK 口径

    private fun card(
        id: String,
        status: CardStatus = CardStatus.ACTIVE,
        region: String = "HK",
    ) = CardEntity(
        id = id, name = "卡$id", regionIso = region, status = status.name,
        updatedAt = 1, deviceId = "test",
    )

    private fun rechargeRule(cardId: String, dueInDays: Long) = Rule(
        RuleType.RECHARGE, expiryEpochDay = today + dueInDays, windowDays = 30,
    )

    // ---------- 排序 ----------

    @Test
    fun sort_riskFirst_redYellowGreen_thenGray_thenDraft() {
        val all = listOf(
            card("red") to rechargeRule("red", -2),      // 红（逾期）
            card("yellow") to rechargeRule("yellow", 10),// 黄（窗口30起点15，10<=15）
            card("greenCard") to rechargeRule("greenCard", 28), // 绿
            card("gray") to null,                        // 无到期 → GRAY
            card("draft", status = CardStatus.DRAFT) to null,
        )
        val ui = DashboardComposer.compose(
            now, all.map { it.first },
            all.mapNotNull { (c, r) -> r?.let { c.id to listOf(it) } }.toMap(),
            emptyMap(), emptyList(), emptyList(),
        )
        // UI v3 契约：紧急可见优先——红>黄>绿>灰>草稿
        assertEquals(listOf("red", "yellow", "greenCard", "gray", "draft"), ui.rows.map { it.card.id })
    }

    @Test
    fun sort_withinSameRisk_daysLeftAscending() {
        val cards = listOf(card("b"), card("a"))
        val rules = mapOf(
            "b" to listOf(rechargeRule("b", -5)),
            "a" to listOf(rechargeRule("a", -1)),
        )
        val ui = DashboardComposer.compose(now, cards, rules, emptyMap(), emptyList(), emptyList())
        assertEquals(listOf("b", "a"), ui.rows.map { it.card.id }) // 升序：-5 排在 -1 前
    }

    // ---------- 任务 ----------

    @Test
    fun tasks_includeOverdueAndWithin30_exclude31AndDraft() {
        val cases = listOf("over" to -1L, "today" to 0L, "d30" to 30L, "d31" to 31L)
        val cards = cases.map { card(it.first, region = "CN") } +
            card("draft", status = CardStatus.DRAFT, region = "CN")
        val rules = cases.associate { (id, d) ->
            id to listOf(Rule(RuleType.RECHARGE, expiryEpochDay = today + d, windowDays = 30))
        } + ("draft" to listOf(rechargeRule("draft", 0)))
        val ui = DashboardComposer.compose(now, cards, rules, emptyMap(), emptyList(), emptyList())
        assertEquals(listOf("over", "today", "d30"), ui.tasks.map { it.row.card.id })
        assertEquals(1, ui.draftCount)
    }

    @Test
    fun tasks_grayOrNoRule_goToSetup_notTasks() {
        val cards = listOf(card("gray"), card("empty"), card("draft", status = CardStatus.DRAFT))
        val rules = mapOf("gray" to listOf(Rule(RuleType.RECHARGE, baselineUnknown = true)))
        val ui = DashboardComposer.compose(now, cards, rules, emptyMap(), emptyList(), emptyList())
        assertTrue(ui.tasks.isEmpty())
        assertEquals(setOf("gray", "empty"), ui.setupRows.map { it.card.id }.toSet())
        assertEquals(1, ui.draftCount)
    }

    @Test
    fun tasks_actionMappingPerRuleType() {
        val cards = listOf(
            card("act"), card("rec"), card("one"), card("activate"), card("bal"),
        )
        val rules = mapOf(
            "act" to listOf(
                Rule(RuleType.ACTIVITY, cycleDays = 30, expiryEpochDay = today - 10, windowDays = 30),
            ),
            "rec" to listOf(Rule(RuleType.RECHARGE, expiryEpochDay = today + 5, windowDays = 30)),
            "one" to listOf(Rule(RuleType.ONE_TIME, expiryEpochDay = today + 10)),
            "activate" to listOf(Rule(RuleType.ACTIVATE_BY, activateDeadlineEpochDay = today + 3)),
            "bal" to listOf(Rule(RuleType.BALANCE_MIN, balanceMin = 20.0)),
        )
        val states = mapOf("bal" to CardState(balance = 10.0))
        val ui = DashboardComposer.compose(now, cards, rules, states, emptyList(), emptyList())
        val byId = ui.tasks.associate { it.row.card.id to it.action }
        assertEquals(TaskAction.CHECKIN, byId["act"])
        assertEquals(TaskAction.RECHARGE, byId["rec"])
        assertEquals(TaskAction.EXPENSE, byId["one"])
        assertEquals(TaskAction.ACTIVATE, byId["activate"])
        assertEquals(TaskAction.RECHARGE, byId["bal"])
    }

    @Test
    fun tasks_lowBalanceRed_withoutDue_isTask() {
        val ui = DashboardComposer.compose(
            now,
            listOf(card("bal")),
            mapOf("bal" to listOf(Rule(RuleType.BALANCE_MIN, balanceMin = 20.0))),
            mapOf("bal" to CardState(balance = 10.0)),
            emptyList(), emptyList(),
        )
        assertEquals(listOf("bal"), ui.tasks.map { it.row.card.id })
        assertNull(ui.tasks.single().daysLeft)
    }

    @Test
    fun filtered_actionIncludesTasksAndSetup() {
        val cards = listOf(
            card("due"), card("green"), card("gray"), card("draft", status = CardStatus.DRAFT),
        )
        val rules = mapOf(
            "due" to listOf(rechargeRule("due", 5)),
            "green" to listOf(rechargeRule("green", 60)),
            "draft" to listOf(rechargeRule("draft", 5)),
        )
        val ui = DashboardComposer.compose(now, cards, rules, emptyMap(), emptyList(), emptyList())
        assertEquals(setOf("due", "gray"), ui.filtered(DashFilter.ACTION).map { it.card.id }.toSet())
        assertEquals(setOf("draft"), ui.filtered(DashFilter.DRAFT).map { it.card.id }.toSet())
        assertEquals(4, ui.filtered(DashFilter.ALL).size)
    }

    // ---------- 待补录按规则级判断 ----------

    @Test
    fun setup_mixedGreenAndGray_includesCard() {
        val ui = DashboardComposer.compose(
            now,
            listOf(card("mixed")),
            mapOf(
                "mixed" to listOf(
                    rechargeRule("mixed", 60), // GREEN
                    Rule(RuleType.ACTIVITY, cycleDays = 30), // 无基线 → GRAY
                ),
            ),
            emptyMap(), emptyList(), emptyList(),
        )
        assertEquals(listOf("mixed"), ui.setupRows.map { it.card.id })
        assertTrue(ui.tasks.isEmpty())
    }

    @Test
    fun setup_onlyCompletedActivateBy_notSetup() {
        val ui = DashboardComposer.compose(
            now,
            listOf(card("activated")),
            mapOf(
                "activated" to listOf(
                    Rule(RuleType.ACTIVATE_BY, activateDeadlineEpochDay = today + 2),
                ),
            ),
            mapOf("activated" to CardState(activated = true)),
            emptyList(), emptyList(),
        )
        assertTrue(ui.setupRows.isEmpty())
        assertTrue(ui.tasks.isEmpty())
    }

    @Test
    fun setup_noRules_goesToSetup() {
        val ui = DashboardComposer.compose(
            now, listOf(card("empty")), emptyMap(), emptyMap(), emptyList(), emptyList(),
        )
        assertEquals(listOf("empty"), ui.setupRows.map { it.card.id })
    }

    // ---------- 任务选规则：风险优先于天数 ----------

    @Test
    fun tasks_redBeatsSoonerNonRedActivity() {
        val ui = DashboardComposer.compose(
            now,
            listOf(card("multi")),
            mapOf(
                "multi" to listOf(
                    Rule(
                        RuleType.ACTIVITY, cycleDays = 30, expiryEpochDay = today - 10, windowDays = 30,
                    ),
                    Rule(RuleType.BALANCE_MIN, balanceMin = 20.0),
                ),
            ),
            mapOf("multi" to CardState(balance = 5.0)),
            emptyList(), emptyList(),
        )
        val task = ui.tasks.single()
        assertEquals(TaskAction.RECHARGE, task.action)
        assertNull(task.daysLeft)
    }

    @Test
    fun tasks_oneTimeDoesNotBlockOtherRule() {
        val ui = DashboardComposer.compose(
            now,
            listOf(card("onePlusRec")),
            mapOf(
                "onePlusRec" to listOf(
                    Rule(RuleType.ONE_TIME, expiryEpochDay = today + 5),
                    Rule(RuleType.RECHARGE, expiryEpochDay = today + 10, windowDays = 30),
                ),
            ),
            emptyMap(), emptyList(), emptyList(),
        )
        val task = ui.tasks.single()
        assertEquals(TaskAction.RECHARGE, task.action)
        assertEquals(10L, task.daysLeft)
    }

    // ---------- 任务区与待补录区重叠 ----------

    @Test
    fun actionCount_dedupesCardInTaskAndSetup_matchesFilteredAction() {
        val ui = DashboardComposer.compose(
            now,
            listOf(card("both"), card("otherGreen")),
            mapOf(
                "both" to listOf(
                    rechargeRule("both", 10), // YELLOW，进任务区
                    Rule(RuleType.ACTIVITY, cycleDays = 30), // GRAY，进待补录
                ),
                "otherGreen" to listOf(rechargeRule("otherGreen", 60)),
            ),
            emptyMap(), emptyList(), emptyList(),
        )
        assertEquals(listOf("both"), ui.tasks.map { it.row.card.id })
        assertEquals(listOf("both"), ui.setupRows.map { it.card.id })
        assertEquals(1, ui.actionCount)
        assertEquals(1, ui.filtered(DashFilter.ACTION).size)
        assertEquals(listOf("both"), ui.filtered(DashFilter.ACTION).map { it.card.id })
    }

    // ---------- 搜索过滤 ----------

    @Test
    fun search_filteredView_matchesQueries() {
        val cards = listOf(
            card("task").copy(name = "ClubSIM 主号"),
            card("setup").copy(name = "3HK 储值", carrier = "3HK"),
            card("plain").copy(name = "日本旅行", regionIso = "JP"),
        )
        val rules = mapOf(
            "task" to listOf(rechargeRule("task", 10)),
            "setup" to listOf(Rule(RuleType.ACTIVITY, cycleDays = 30)),
            "plain" to listOf(rechargeRule("plain", 60)),
        )
        val ui = DashboardComposer.compose(now, cards, rules, emptyMap(), emptyList(), emptyList())

        val club = DashboardViewBuilder.build(ui, DashFilter.ALL, "clubs")
        assertEquals(listOf("task"), club.tasks.map { it.row.card.id })
        assertTrue(club.setupRows.isEmpty())
        assertTrue(club.rows.isEmpty())

        val carrier = DashboardViewBuilder.build(ui, DashFilter.ALL, "3hk")
        assertTrue(carrier.tasks.isEmpty())
        assertEquals(listOf("setup"), carrier.setupRows.map { it.card.id })
        assertTrue(carrier.rows.isEmpty())

        val region = DashboardViewBuilder.build(ui, DashFilter.ALL, "日本")
        assertTrue(region.tasks.isEmpty())
        assertTrue(region.setupRows.isEmpty())
        assertEquals(listOf("plain"), region.rows.map { it.card.id })
    }

    // ---------- B4: ONE_TIME 进入任务区 ----------

    private fun oneTimeTask(daysLeft: Long): DashboardUi = DashboardComposer.compose(
        now,
        listOf(card("one")),
        mapOf("one" to listOf(Rule(RuleType.ONE_TIME, expiryEpochDay = today + daysLeft))),
        emptyMap(), emptyList(), emptyList(),
    )

    @Test
    fun tasks_oneTime_entersWithin0To30Days_andExpiredLeaves() {
        for (d in listOf(30L, 0L)) {
            val ui = oneTimeTask(d)
            val task = ui.tasks.single()
            assertEquals("d=$d", TaskAction.EXPENSE, task.action)
            assertEquals("d=$d", d, task.daysLeft)
        }
        assertTrue("31 天不进任务区", oneTimeTask(31).tasks.isEmpty())
        assertTrue("逾期移出任务区", oneTimeTask(-1).tasks.isEmpty())
    }

    @Test
    fun tasks_oneTimeWithRecharge_prefersRecharge() {
        val ui = DashboardComposer.compose(
            now,
            listOf(card("mix")),
            mapOf(
                "mix" to listOf(
                    Rule(RuleType.ONE_TIME, expiryEpochDay = today + 20),
                    Rule(RuleType.RECHARGE, expiryEpochDay = today + 10, windowDays = 30),
                ),
            ),
            emptyMap(), emptyList(), emptyList(),
        )
        assertEquals(TaskAction.RECHARGE, ui.tasks.single().action)
    }

    @Test
    fun tasks_afterRechargeRenewal_staysForOneTime() {
        // 充值续期到 60 天后（不再是候选），ONE_TIME 仍剩 20 天 → 任务区保留记费用
        val ui = DashboardComposer.compose(
            now,
            listOf(card("mix")),
            mapOf(
                "mix" to listOf(
                    Rule(RuleType.ONE_TIME, expiryEpochDay = today + 20),
                    Rule(RuleType.RECHARGE, expiryEpochDay = today + 60, windowDays = 30),
                ),
            ),
            emptyMap(), emptyList(), emptyList(),
        )
        assertEquals(TaskAction.EXPENSE, ui.tasks.single().action)
    }

    // ---------- F2: 筛选 + 搜索纯函数 ----------

    private fun viewUi(): DashboardUi {
        val cards = listOf(
            card("due").copy(name = "Alpha 到期"),
            card("setup").copy(name = "Beta 未知"),
            card("plain").copy(name = "Gamma 普通"),
            card("draft", status = CardStatus.DRAFT).copy(name = "Delta 草稿"),
        )
        val rules = mapOf(
            "due" to listOf(rechargeRule("due", 10)),
            "setup" to listOf(Rule(RuleType.ACTIVITY, cycleDays = 30)),
            "plain" to listOf(rechargeRule("plain", 60)),
            "draft" to listOf(rechargeRule("draft", 10)),
        )
        return DashboardComposer.compose(now, cards, rules, emptyMap(), emptyList(), emptyList())
    }

    @Test
    fun view_noSearch_filterMatrix() {
        val ui = viewUi()

        val all = DashboardViewBuilder.build(ui, DashFilter.ALL, "")
        assertEquals(listOf("due"), all.tasks.map { it.row.card.id })
        assertEquals(listOf("setup"), all.setupRows.map { it.card.id })
        assertEquals(setOf("plain", "draft"), all.rows.map { it.card.id }.toSet())
        assertNull(all.emptyText)

        val action = DashboardViewBuilder.build(ui, DashFilter.ACTION, "")
        assertEquals(listOf("due"), action.tasks.map { it.row.card.id })
        assertEquals(listOf("setup"), action.setupRows.map { it.card.id })
        assertTrue(action.rows.isEmpty())
        assertNull(action.emptyText)

        val draft = DashboardViewBuilder.build(ui, DashFilter.DRAFT, "")
        assertTrue(draft.tasks.isEmpty())
        assertTrue(draft.setupRows.isEmpty())
        assertEquals(listOf("draft"), draft.rows.map { it.card.id })
        assertNull(draft.emptyText)
    }

    @Test
    fun view_search_allFilters_showAllMatchesWithoutDuplicates() {
        val ui = viewUi()
        DashFilter.entries.forEach { f ->
            val v = DashboardViewBuilder.build(ui, f, "a") // 四张卡名都含 a
            assertEquals("filter=$f tasks", listOf("due"), v.tasks.map { it.row.card.id })
            assertEquals("filter=$f setup", listOf("setup"), v.setupRows.map { it.card.id })
            val shownRows = v.rows.map { it.card.id }
            assertEquals("filter=$f rows", setOf("plain", "draft"), shownRows.toSet())
            val allIds = v.tasks.map { it.row.card.id } + v.setupRows.map { it.card.id } + shownRows
            assertEquals("filter=$f no duplicates", allIds.size, allIds.toSet().size)
            assertNull(v.emptyText)
        }
    }

    @Test
    fun view_searchOnlyNonTaskCard_visibleUnderActionAndDraft() {
        val ui = viewUi()
        listOf(DashFilter.ACTION, DashFilter.DRAFT).forEach { f ->
            val v = DashboardViewBuilder.build(ui, f, "Gamma")
            assertTrue(v.tasks.isEmpty())
            assertTrue(v.setupRows.isEmpty())
            assertEquals(listOf("plain"), v.rows.map { it.card.id })
        }
    }

    @Test
    fun view_searchNoMatch_usesSearchEmptyText() {
        val ui = viewUi()
        DashFilter.entries.forEach { f ->
            val v = DashboardViewBuilder.build(ui, f, "zzz")
            assertTrue(v.tasks.isEmpty())
            assertTrue(v.setupRows.isEmpty())
            assertTrue(v.rows.isEmpty())
            assertEquals("没有匹配的卡", v.emptyText)
        }
    }

    @Test
    fun view_noSearchEmptyTexts() {
        val greenOnly = DashboardComposer.compose(
            now,
            listOf(card("green")),
            mapOf("green" to listOf(rechargeRule("green", 60))),
            emptyMap(), emptyList(), emptyList(),
        )
        assertEquals("没有需要处理的卡", DashboardViewBuilder.build(greenOnly, DashFilter.ACTION, "").emptyText)

        val empty = DashboardComposer.compose(now, emptyList(), emptyMap(), emptyMap(), emptyList(), emptyList())
        assertEquals("该筛选下暂无卡片", DashboardViewBuilder.build(empty, DashFilter.ALL, "").emptyText)
        assertEquals("该筛选下暂无卡片", DashboardViewBuilder.build(empty, DashFilter.DRAFT, "").emptyText)
    }

    // ---------- F3: 任务规则与详情主按钮同源 ----------

    @Test
    fun task_ruleIdMatchesSelectedRule_andSubtitleSource() {
        val ui = DashboardComposer.compose(
            now,
            listOf(card("multi")),
            mapOf(
                "multi" to listOf(
                    Rule(
                        RuleType.ACTIVITY, cycleDays = 30, expiryEpochDay = today - 10,
                        windowDays = 30, id = "r-act",
                    ),
                    Rule(RuleType.BALANCE_MIN, balanceMin = 20.0, id = "r-bal"),
                ),
            ),
            mapOf("multi" to CardState(balance = 5.0)),
            emptyList(), emptyList(),
        )
        val task = ui.tasks.single()
        assertEquals(TaskAction.RECHARGE, task.action)
        assertEquals("r-bal", task.ruleId)
        val st = ruleOfTask(task.row, task)
        assertEquals("r-bal", st!!.rule.id)
        assertEquals(RuleType.BALANCE_MIN, st.rule.type)
    }

    // ---------- 徽章 ----------

    @Test
    fun badge_noLink_isNotInstalled() {
        val b = DashboardComposer.badgeOf("c1", emptyList(), listOf(DeviceSim(1, 0, "CSL", null)))
        assertEquals(SimBadge.NOT_INSTALLED, b)
    }

    @Test
    fun badge_linkedAndActive_isEnabled() {
        val links = listOf(SimLinkEntity(subscriptionId = 7, deviceId = "d", simSlot = 0, cardId = "c1"))
        val sims = listOf(DeviceSim(7, 0, "CSL", null))
        assertEquals(SimBadge.ENABLED, DashboardComposer.badgeOf("c1", links, sims))
    }

    @Test
    fun badge_linkedButMissing_isDisabled() {
        val links = listOf(SimLinkEntity(subscriptionId = 7, deviceId = "d", simSlot = 0, cardId = "c1"))
        assertEquals(SimBadge.DISABLED, DashboardComposer.badgeOf("c1", links, emptyList()))
    }

    // ---------- 时区口径 ----------

    @Test
    fun perCardTimeZone_hkCardJudgedByHkDay() {
        // 同一时刻：UTC 还是 11-21，HK 已是 11-22。
        // HK 卡到期日=11-21（epochDay），HK 口径剩余 0 → 今日到期；UTC 口径会误判剩 1 天。
        val hkExpiry = LocalDate.parse("2026-11-21").toEpochDays().toLong()
        val ui = DashboardComposer.compose(
            now,
            listOf(card("hk")),
            mapOf("hk" to listOf(Rule(RuleType.RECHARGE, expiryEpochDay = hkExpiry, windowDays = 30))),
            emptyMap(), emptyList(), emptyList(),
        )
        assertEquals(1, ui.tasks.size)
        assertEquals(-1L, ui.tasks.single().daysLeft) // HK 口径已逾期 1 天（UTC 口径会误判为 0）
    }

    // ---------- 提醒配置状态 ----------

    @Test
    fun reminderSetup_neededFlagPropagates_defaultsFalse() {
        val empty = DashboardComposer.compose(now, emptyList(), emptyMap(), emptyMap(), emptyList(), emptyList())
        assertEquals(false, empty.reminderSetupNeeded)

        val setup = DashboardComposer.compose(
            now, emptyList(), emptyMap(), emptyMap(), emptyList(), emptyList(),
            reminderSetupNeeded = true,
        )
        assertEquals(true, setup.reminderSetupNeeded)
    }
}
