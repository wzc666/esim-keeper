package io.github.wzc666.esimkeeper.ui.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import io.github.wzc666.esimkeeper.ui.LocalPlatformUi
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wzc666.esimkeeper.ui.detailViewModel
import io.github.wzc666.esimkeeper.data.CardDetail
import io.github.wzc666.esimkeeper.data.db.BindingEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.domain.BindingStatus
import io.github.wzc666.esimkeeper.domain.CardKind
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.domain.ExpensePeriod
import io.github.wzc666.esimkeeper.domain.ExpenseStats
import io.github.wzc666.esimkeeper.domain.RechargeMath
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.TimeMath
import io.github.wzc666.esimkeeper.domain.Tolerance
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.ui.common.CardHeadlineKind
import io.github.wzc666.esimkeeper.ui.common.CardStatusText
import io.github.wzc666.esimkeeper.ui.common.CheckinTime
import io.github.wzc666.esimkeeper.ui.common.QuickCheckinDialog
import io.github.wzc666.esimkeeper.ui.common.RechargeDialog
import io.github.wzc666.esimkeeper.ui.common.Labels
import io.github.wzc666.esimkeeper.ui.common.SectionTitle
import io.github.wzc666.esimkeeper.ui.common.Money
import io.github.wzc666.esimkeeper.ui.common.TaskAction
import io.github.wzc666.esimkeeper.ui.entry.DatePickerField
import io.github.wzc666.esimkeeper.ui.theme.CockpitColors
import io.github.wzc666.esimkeeper.ui.expenses.ExpenseDialog
import io.github.wzc666.esimkeeper.ui.expenses.categoryOf
import io.github.wzc666.esimkeeper.ui.theme.riskColor
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    cardId: String,
    onBack: () -> Unit,
    onArchived: () -> Unit,
    onOpenExpenses: (String, Boolean, ExpensePeriod) -> Unit,
    vm: DetailViewModel = detailViewModel(),
) {
    val detail by vm.detail.collectAsState()
    val missing by vm.missing.collectAsState()
    val cardExpenses by vm.cardExpenses.collectAsState()
    val platform = LocalPlatformUi.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(cardId) { vm.load(cardId) }

    var rechargeDialog by remember { mutableStateOf(false) }
    var bindingDialog by remember { mutableStateOf(false) }
    var bindingEdit by remember { mutableStateOf<BindingEntity?>(null) }
    var archiveConfirm by remember { mutableStateOf(false) }
    var checkinError by remember { mutableStateOf<String?>(null) }
    var addRuleDialog by remember { mutableStateOf(false) }
    var activityDialog by remember { mutableStateOf(false) }
    var editRuleDialog by remember { mutableStateOf<io.github.wzc666.esimkeeper.data.db.RuleEntity?>(null) }
    var cardEditDialog by remember { mutableStateOf(false) }
    var expenseDialog by remember { mutableStateOf(false) }
    var activateConfirm by remember { mutableStateOf(false) }
    var showAllHistory by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var rechargeRuleId by remember { mutableStateOf<String?>(null) }
    var activityRuleId by remember { mutableStateOf<String?>(null) }
    var activateRuleId by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text(detail?.card?.name ?: "卡详情", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { cardEditDialog = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = "编辑卡信息")
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            val archivedCard = detail?.card?.status == CardStatus.ARCHIVED.name
                            if (archivedCard) {
                                DropdownMenuItem(
                                    text = { Text("恢复到看板") },
                                    onClick = {
                                        menuOpen = false
                                        vm.restore { ok ->
                                            scope.launch {
                                                snackbar.showSnackbar(if (ok) "已恢复到看板" else "恢复失败")
                                            }
                                        }
                                    },
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("归档此卡") },
                                    onClick = { menuOpen = false; archiveConfirm = true },
                                )
                            }
                        }
                    }
                },
            )
        },
    ) { padding ->
        val d = detail
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (d == null) {
                if (missing) {
                    Text("卡片不存在或已归档", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onBack) { Text("返回") }
                } else {
                    Text("加载中…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                return@Column
            }

            // ---- 状态横幅（唯一总倒计时叙述位） ----
            // 邮件草稿：唯一动作是转充值打卡/丢弃，其余打卡/规则/历史无意义
            if (isEmailDraft(d)) {
                EmailDraftPanel(d, vm, snackbar, onDone = onArchived)
                return@Column
            }

            val archived = d.card.status == CardStatus.ARCHIVED.name
            StatusBanner(d)

            val primary = remember(d) { DetailActions.primary(d.evaluation) }
            val primaryAction = DetailActions.actionOf(primary)
            if (!archived && primaryAction != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            when (primaryAction) {
                                TaskAction.CHECKIN -> {
                                    activityRuleId = primary?.rule?.id
                                    activityDialog = true
                                }
                                TaskAction.RECHARGE -> {
                                    rechargeRuleId = primary?.rule?.id
                                    rechargeDialog = true
                                }
                                TaskAction.EXPENSE -> expenseDialog = true
                                TaskAction.ACTIVATE -> {
                                    activateRuleId = primary?.rule?.id
                                    activateConfirm = true
                                }
                                TaskAction.FIX -> Unit
                            }
                        },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) { Text(primaryActionLabel(primaryAction), fontWeight = FontWeight.SemiBold) }
                    if (primaryAction != TaskAction.EXPENSE) {
                        OutlinedButton(
                            onClick = { expenseDialog = true },
                            modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("记费用")
                        }
                    }
                }
            }
            checkinError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            // ---- 规则（配置摘要，不再重复倒计时） ----
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionTitle("保号规则")
                TextButton(onClick = { addRuleDialog = true }) { Text("添加规则") }
            }
            val seenActionTypes = mutableSetOf<RuleType>()
            d.evaluation.statuses.forEachIndexed { idx, st ->
                val entity = d.ruleEntities.getOrNull(idx)
                RuleCard(
                    st = st,
                    archived = archived,
                    showAction = seenActionTypes.add(st.rule.type),
                    onEdit = { if (entity != null) editRuleDialog = entity },
                    onAction = { action ->
                        when (action) {
                            TaskAction.CHECKIN -> { activityRuleId = st.rule.id; activityDialog = true }
                            TaskAction.RECHARGE -> { rechargeRuleId = st.rule.id; rechargeDialog = true }
                            TaskAction.ACTIVATE -> { activateRuleId = st.rule.id; activateConfirm = true }
                            else -> Unit
                        }
                    },
                )
            }

            // ---- 快捷动作（仅活动保活规则需要） ----
            val hasActivityRule = d.evaluation.statuses.any {
                it.rule.type == RuleType.ACTIVITY && !it.completed
            }
            if (hasActivityRule) {
            SectionTitle("保活动作", Modifier.padding(top = 16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                d.card.ussdCode?.let { code ->
                    AssistChip(
                        onClick = {
                            platform.dial(code)
                        },
                        label = { Text("拨 $code") },
                        leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null, Modifier.width(16.dp)) },
                    )
                }
                d.card.number?.let { n ->
                    AssistChip(
                        onClick = { platform.sendSms(n) },
                        label = { Text("发短信") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, Modifier.width(16.dp)) },
                    )
                }
                AssistChip(
                    onClick = { platform.openMobileNetwork(d.linkedSubscriptionId) },
                    label = { Text("切数据/漫游设置") },
                    leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null, Modifier.width(16.dp)) },
                )
            }
            }

            // ---- 费用（入口在顶部主/次按钮，区块内不再重复） ----
            SectionTitle("费用", Modifier.padding(top = 16.dp))
            val cardTotals = remember(cardExpenses) { ExpenseStats.totals(cardExpenses) }
            if (cardTotals.isEmpty()) {
                Text(
                    "还没有费用记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                cardTotals.forEach { total ->
                    Text(
                        Money.format(total.total, total.currency),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                cardExpenses.take(3).forEach { e ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            Labels.expenseCategory(categoryOf(e.category)) + " · " + expenseDate(e.occurredAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(Money.format(e.amount, e.currency), style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (cardExpenses.size > 3) {
                    TextButton(onClick = { onOpenExpenses(cardId, false, ExpensePeriod.ALL) }) {
                        Text("查看全部 ${cardExpenses.size} 笔")
                    }
                }
            }

            // ---- 绑定关系 ----
            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                SectionTitle("绑定关系")
                if (!archived && d.bindings.isNotEmpty()) {
                    TextButton(onClick = { bindingDialog = true }) { Text("添加") }
                }
            }
            if (d.bindings.isEmpty()) {
                Surface(
                    onClick = { if (!archived) bindingDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "无",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (!archived) {
                            Text(
                                "添加",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            d.bindings.forEach { b ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = { bindingEdit = b },
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(b.service, style = MaterialTheme.typography.bodyMedium)
                            b.accountHint.takeIf { it.isNotBlank() }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Text(
                            bindingStatusLabel(b.status),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (b.status == BindingStatus.REBOUND.name) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }

            // ---- 打卡历史（空则整段隐藏；默认 2 条） ----
            if (d.history.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionTitle("打卡历史")
                    if (d.history.size > 2) {
                        TextButton(onClick = { showAllHistory = !showAllHistory }) {
                            Text(if (showAllHistory) "收起" else "查看全部（${d.history.size}）")
                        }
                    }
                }
                val shownHistory = if (showAllHistory) d.history else d.history.take(2)
                shownHistory.forEach { h ->
                    HistoryRow(
                        h = h,
                        regionIso = d.card.regionIso,
                        canRevoke = !archived,
                        onRevoke = { vm.revoke(h.id) },
                    )
                }
            }

        }
    }

    if (rechargeDialog) {
        detail?.let { d ->
            RechargeDialog(
                card = d.card,
                tiers = (d.rules.firstOrNull { it.id == rechargeRuleId }
                    ?: d.rules.firstOrNull { it.type == RuleType.RECHARGE })?.tiers.orEmpty(),
                initialCurrency = cardExpenses.firstOrNull()?.currency ?: "CNY",
                onConfirm = { amount, expiry, balance, currency ->
                    checkinError = null
                    vm.rechargeCheckin(amount, expiry, balance, currency) { outcome ->
                        val message = when (outcome) {
                            DetailViewModel.RechargeOutcome.INVALID -> null
                            DetailViewModel.RechargeOutcome.EXPIRY_UPDATED -> "充值已记录，到期日已更新"
                            DetailViewModel.RechargeOutcome.AMOUNT_AND_BALANCE_UPDATED -> "充值已记录，余额已更新"
                            DetailViewModel.RechargeOutcome.BALANCE_UPDATED -> "余额已更新"
                        }
                        if (message != null) {
                            rechargeDialog = false
                            scope.launch { snackbar.showSnackbar(message) }
                        } else {
                            checkinError = "充值无效：金额非数字且未手填到期日"
                        }
                    }
                },
                onDismiss = { rechargeDialog = false },
            )
        }
    }

    if (activityDialog) {
        QuickCheckinDialog(
            onConfirm = { date ->
                activityDialog = false
                vm.activityCheckin(date, activityRuleId)
                scope.launch { snackbar.showSnackbar("已打卡，倒计时已更新") }
            },
            onDismiss = { activityDialog = false },
        )
    }

    if (activateConfirm) {
        AlertDialog(
            onDismissRequest = { activateConfirm = false },
            title = { Text("记录首次激活？") },
            text = { Text("将按今天开始计算激活后的保号周期。") },
            confirmButton = {
                TextButton(onClick = {
                    activateConfirm = false
                    vm.activateCheckin(activateRuleId)
                    scope.launch { snackbar.showSnackbar("已记录首次激活") }
                }) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { activateConfirm = false }) { Text("取消") } },
        )
    }

    if (expenseDialog) {
        detail?.let { d ->
            ExpenseDialog(
                initial = null,
                presetCardId = cardId,
                cards = listOf(d.card),
                presetCategory = ExpenseCategory.PURCHASE,
                onSave = { _, _, cat, amt, cur, at, note ->
                    expenseDialog = false
                    vm.addExpense(cat, amt, cur, at, note) { ok ->
                        scope.launch {
                            snackbar.showSnackbar(if (ok) "费用已记录" else "保存失败：检查金额与币种")
                        }
                    }
                },
                onDelete = {},
                onDismiss = { expenseDialog = false },
            )
        }
    }

    if (bindingDialog) {
        var service by remember { mutableStateOf("") }
        var hint by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { bindingDialog = false },
            title = { Text("添加绑定关系") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(service, { service = it }, label = { Text("服务名（如 汇丰/富途）") }, singleLine = true)
                    OutlinedTextField(hint, { hint = it }, label = { Text("账号提示（不存密码）") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.addBinding(service, hint)
                    bindingDialog = false
                    scope.launch { snackbar.showSnackbar("绑定关系已添加") }
                }) { Text("添加") }
            },
            dismissButton = { TextButton(onClick = { bindingDialog = false }) { Text("取消") } },
        )
    }

    bindingEdit?.let { b ->
        AlertDialog(
            onDismissRequest = { bindingEdit = null },
            title = { Text(b.service) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "当前状态：${bindingStatusLabel(b.status)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (b.accountHint.isNotBlank()) {
                        Text(b.accountHint, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    bindingEdit = null
                    vm.setBindingStatus(b.id, BindingStatus.REBOUND)
                }) { Text("标记已换绑") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        bindingEdit = null
                        vm.setBindingStatus(b.id, BindingStatus.CLEARED)
                    }) { Text("标记已清理") }
                    TextButton(onClick = {
                        bindingEdit = null
                        vm.deleteBinding(b.id)
                    }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                }
            },
        )
    }

    if (archiveConfirm) {
        val d = detail
        AlertDialog(
            onDismissRequest = { archiveConfirm = false },
            title = { Text("归档前确认") },
            text = {
                val bound = d?.bindings?.count { it.status == "BOUND" } ?: 0
                Text(
                    if (bound > 0) "该号码还有 $bound 条未换绑的绑定关系，请先在各服务换绑后再归档。"
                    else "无未换绑关系，确认归档？历史将保留。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    archiveConfirm = false
                    vm.archive { onArchived() }
                }) { Text("确认归档") }
            },
            dismissButton = { TextButton(onClick = { archiveConfirm = false }) { Text("取消") } },
        )
    }

    // ---- 二次编辑：添加规则 ----
    if (addRuleDialog) {
        io.github.wzc666.esimkeeper.ui.entry.RuleDraftDialog(
            draft = io.github.wzc666.esimkeeper.ui.entry.RuleDraft(),
            onConfirm = { draft ->
                vm.addRule(draft) { ok ->
                    if (ok) {
                        addRuleDialog = false
                        scope.launch { snackbar.showSnackbar("规则已添加") }
                    } else {
                        scope.launch { snackbar.showSnackbar("字段缺失：检查天数/日期") }
                    }
                }
            },
            onDismiss = { addRuleDialog = false },
            todayEpochDay = TimeMath.todayEpochDay(
                Clock.System.now(),
                RegionTable.zoneOfIso(detail?.card?.regionIso),
            ),
        )
    }

    // ---- 二次编辑：编辑/删除规则（基线补录入口） ----
    editRuleDialog?.let { entity ->
        io.github.wzc666.esimkeeper.ui.entry.RuleDraftDialog(
            draft = io.github.wzc666.esimkeeper.ui.entry.RuleDraft.fromEntity(entity),
            onConfirm = { draft ->
                vm.updateRule(entity, draft) { ok ->
                    if (ok) {
                        editRuleDialog = null
                        scope.launch { snackbar.showSnackbar("规则已更新") }
                    } else {
                        scope.launch { snackbar.showSnackbar("字段缺失：检查天数/日期") }
                    }
                }
            },
            onDismiss = { editRuleDialog = null },
            isEdit = true,
            todayEpochDay = TimeMath.todayEpochDay(
                Clock.System.now(),
                RegionTable.zoneOfIso(detail?.card?.regionIso),
            ),
            onDelete = {
                editRuleDialog = null
                vm.deleteRule(entity.id)
                scope.launch { snackbar.showSnackbar("规则已删除") }
            },
        )
    }

    // ---- 二次编辑：卡基础信息 ----
    if (cardEditDialog) {
        detail?.card?.let { card ->
            CardEditDialog(
                card = card,
                onSave = { updated ->
                    cardEditDialog = false
                    vm.updateCard(updated)
                },
                onDismiss = { cardEditDialog = false },
            )
        }
    }
}

@Composable
private fun StatusBanner(d: CardDetail) {
    if (d.card.status == CardStatus.ARCHIVED.name) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF26282C), Color(0xFF191A1D))))
                .border(1.dp, CockpitColors.Border, RoundedCornerShape(22.dp))
                .padding(16.dp),
        ) {
            Text("已归档", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "历史与费用仍保留；右上角「更多」可恢复",
                style = MaterialTheme.typography.labelMedium,
                color = CockpitColors.Muted,
            )
        }
        return
    }
    val risk = d.evaluation.overall
    val headline = CardStatusText.headline(d.evaluation)
    val balanceOk = headline.kind == CardHeadlineKind.BALANCE_OK
    val pending = headline.kind == CardHeadlineKind.PENDING
    // 与主按钮、看板任务同一条主规则
    val primary = DetailActions.primary(d.evaluation)
    val reason = DetailActions.primaryReason(primary)
    val days = primary?.daysLeft
    val dueStatus = primary?.takeIf { reason == null && it.dueEpochDay != null && it.risk != Risk.GRAY && !it.completed }
    val cycle = dueStatus?.rule?.cycleDays
    // 只有已知周期才画进度条；ONE_TIME / RECHARGE 没有周期，编一个比例会误导
    val fraction = if (reason == null && days != null && days >= 0 && cycle != null && cycle > 0) {
        (days.toFloat() / cycle).coerceIn(0f, 1f)
    } else {
        null
    }
    val number = when {
        reason != null -> reason
        balanceOk -> CardStatusText.BALANCE_OK_TEXT
        pending || days == null -> "—"
        days < 0 -> "${-days}"
        else -> "$days"
    }
    val unit = when {
        reason != null -> ""
        pending || days == null -> ""
        days < 0 -> "天逾期"
        else -> "天"
    }
    val mainLabel = when {
        reason != null -> "待处理原因"
        balanceOk -> "余额状态"
        else -> "剩余天数"
    }
    val statusText = if (pending) {
        "待补录"
    } else {
        when (risk) {
            Risk.RED -> "需处理"
            Risk.YELLOW -> "临近到期"
            Risk.GREEN -> "保号中"
            Risk.GRAY -> "待补录"
        }
    }
    val statusColor = if (pending) riskColor(Risk.GRAY) else riskColor(risk)
    val baseSub = when {
        reason != null -> "请充值或核对余额"
        balanceOk -> "余额充足，无需处理"
        pending -> "完成或补录一次活动，恢复倒计时"
        dueStatus?.dueEpochDay != null -> "${Labels.formatEpochDay(dueStatus.dueEpochDay)} 前完成对应保活动作"
        else -> "等待补录到期日"
    }
    val secondaryText = DetailActions.secondaryDueText(d.evaluation, primary)
    val sub = listOfNotNull(baseSub, secondaryText).joinToString(" · ")

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF26282C), Color(0xFF191A1D))))
            .border(1.dp, CockpitColors.Border, RoundedCornerShape(22.dp))
            .padding(horizontal = 16.dp, vertical = 15.dp),
    ) {
        Text(mainLabel, style = MaterialTheme.typography.labelSmall, color = CockpitColors.Muted)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                number,
                style = if (reason != null || balanceOk) {
                    MaterialTheme.typography.headlineSmall.copy(fontSize = 30.sp, lineHeight = 36.sp)
                } else {
                    MaterialTheme.typography.displaySmall.copy(fontSize = 60.sp, lineHeight = 60.sp)
                },
                fontWeight = FontWeight.Bold,
            )
            if (unit.isNotEmpty()) {
                Text(
                    unit,
                    style = MaterialTheme.typography.labelMedium,
                    color = CockpitColors.Muted,
                    modifier = Modifier.padding(start = 7.dp, bottom = 8.dp),
                )
            }
        }
        Text(sub, style = MaterialTheme.typography.labelSmall, color = CockpitColors.Muted)
        if (fraction != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(CockpitColors.BorderStrong),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(4.dp)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
        val heroTag = d.card.carrier
            ?.takeIf { it.isNotBlank() && !it.equals(d.card.name, ignoreCase = true) }
            ?: d.card.cardKind?.let { Labels.cardKind(it) }
        Row(
            Modifier.fillMaxWidth().padding(top = if (fraction != null) 9.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (!heroTag.isNullOrBlank()) {
                Text(
                    heroTag,
                    style = MaterialTheme.typography.labelSmall,
                    color = CockpitColors.Muted,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(RoundedCornerShape(3.dp)).background(statusColor))
                Text(
                    statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    modifier = Modifier.padding(start = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun InlineEmptyState(title: String, description: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 规则卡右侧显示配置摘要，不重复倒计时 */
@Composable
private fun RuleCard(
    st: io.github.wzc666.esimkeeper.domain.RuleStatus,
    archived: Boolean,
    showAction: Boolean,
    onEdit: () -> Unit,
    onAction: (TaskAction) -> Unit,
) {
    val action = if (archived || !showAction) null
    else DetailActions.actionOf(st)?.takeIf { it != TaskAction.EXPENSE }
    Card(
        onClick = onEdit,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border),
    ) {
        Row(Modifier.padding(14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(36.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (st.completed) MaterialTheme.colorScheme.outlineVariant
                        else riskColor(st.risk),
                    ),
            )
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    Labels.ruleType(st.rule.type),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    ruleConfigSummary(st),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    DetailActions.ruleDueLine(st),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (st.completed) MaterialTheme.colorScheme.onSurfaceVariant
                    else riskColor(st.risk),
                )
            }
            if (st.completed) {
                Icon(
                    Icons.Filled.Check, contentDescription = "已完成",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                if (action != null) {
                    // 动作按钮本身就是入口；卡片整体点击进入编辑，不再叠编辑铅笔
                    Surface(
                        onClick = { onAction(action) },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Text(
                            ruleActionLabel(action),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                } else {
                    Icon(
                        Icons.Filled.Edit, contentDescription = "编辑规则",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

private fun primaryActionLabel(action: TaskAction): String = when (action) {
    TaskAction.CHECKIN -> "打卡"
    TaskAction.RECHARGE -> "充值"
    TaskAction.EXPENSE -> "记一笔费用"
    TaskAction.ACTIVATE -> "已激活"
    TaskAction.FIX -> "补录"
}

private fun ruleActionLabel(action: TaskAction): String = when (action) {
    TaskAction.CHECKIN -> "打卡"
    TaskAction.RECHARGE -> "充值"
    TaskAction.ACTIVATE -> "已激活"
    else -> "记费用"
}

private fun ruleConfigSummary(st: io.github.wzc666.esimkeeper.domain.RuleStatus): String {
    val r = st.rule
    return when (r.type) {
        RuleType.RECHARGE ->
            if (r.tiers.isEmpty()) "充值后手动更新到期日"
            else "充值 ${r.tiers.size} 档金额对应续期天数"
        RuleType.ACTIVITY -> buildString {
            append("每 ${r.cycleDays ?: "?"} 天需一次有效活动")
            r.expiryEpochDay?.let { append(" · 保守自 ${Labels.formatEpochDay(it)} 起算") }
        }
        RuleType.ONE_TIME -> "起算基准：${if (r.startBasis == io.github.wzc666.esimkeeper.domain.StartBasis.PURCHASE) "购买日" else "激活日"}"
        RuleType.BALANCE_MIN -> buildString {
            r.balanceMin?.let { append("余额低于 $it 警报") }
            r.zeroBalanceMonths?.let { if (isNotEmpty()) append("；"); append("零余额 $it 个月终止") }
        }

        RuleType.ACTIVATE_BY -> "须在 ${Labels.formatEpochDay(r.activateDeadlineEpochDay)} 前首次启用"
    }
}

@Composable
private fun HistoryRow(h: CheckinEntity, regionIso: String?, canRevoke: Boolean, onRevoke: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                when (h.kind) {
                    "RECHARGE" -> buildString {
                        append("充值")
                        h.amount?.let { append(" ").append(it) }
                        h.newExpiryEpochDay?.let { append(" → 至 ").append(Labels.formatEpochDay(it)) }
                    }
                    else -> "活动打卡"
                } + (h.newBalance?.let { " · 余额 $it" } ?: "") + (if (h.revokedAt != null) " · 已撤销" else ""),
                style = MaterialTheme.typography.bodyMedium,
                color = if (h.revokedAt != null) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                CheckinTime.formatDay(h.occurredAt, regionIso),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (canRevoke && h.revokedAt == null) {
            TextButton(onClick = onRevoke) { Text("撤销") }
        }
    }
}

/** 卡基础信息编辑（名称/号码/运营商/USSD/卡类型/地区） */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CardEditDialog(
    card: io.github.wzc666.esimkeeper.data.db.CardEntity,
    onSave: (io.github.wzc666.esimkeeper.data.db.CardEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(card.name) }
    var number by remember { mutableStateOf(card.number.orEmpty()) }
    var carrier by remember { mutableStateOf(card.carrier.orEmpty()) }
    var ussd by remember { mutableStateOf(card.ussdCode.orEmpty()) }
    var cardKind by remember { mutableStateOf(card.cardKind) }
    var regionIso by remember { mutableStateOf(card.regionIso) }
    var regionMenu by remember { mutableStateOf(false) }
    var tolerance by remember { mutableStateOf(card.tolerance) }
    var note by remember { mutableStateOf(card.note) }
    var nameError by remember { mutableStateOf(false) }
    val regions = remember {
        listOf(null to "其他 / 手动选择") +
            io.github.wzc666.esimkeeper.domain.parser.RegionTable.allRegions().map { it.iso to it.displayName }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑卡信息") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    name, { name = it; nameError = false },
                    label = { Text("卡名") },
                    isError = nameError,
                    supportingText = if (nameError) { { Text("不能为空") } } else null,
                    singleLine = true,
                )
                OutlinedTextField(
                    number, { number = it },
                    label = { Text("号码") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone,
                    ),
                    singleLine = true,
                )
                OutlinedTextField(carrier, { carrier = it }, label = { Text("运营商") }, singleLine = true)
                OutlinedTextField(
                    ussd, { ussd = it },
                    label = { Text("USSD 查询码") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone,
                    ),
                    singleLine = true,
                )
                Text("卡类型", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val options = listOf(
                        null,
                        CardKind.ESIM.name,
                        CardKind.SIM.name,
                        CardKind.OTHER.name,
                    )
                    options.forEach { value ->
                        FilterChip(
                            selected = cardKind == value,
                            onClick = { cardKind = value },
                            label = { Text(value?.let { Labels.cardKind(it) } ?: "未分类") },
                        )
                    }
                }
                Text("休眠容忍度", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    Tolerance.entries.forEachIndexed { idx, t ->
                        SegmentedButton(
                            selected = tolerance == t.name,
                            onClick = { tolerance = t.name },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = Tolerance.entries.size),
                        ) { Text(Labels.tolerance(t)) }
                    }
                }
                OutlinedTextField(
                    note, { note = it },
                    label = { Text("备注") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ExposedDropdownMenuBox(expanded = regionMenu, onExpandedChange = { regionMenu = it }) {
                    OutlinedTextField(
                        value = regions.firstOrNull { it.first == regionIso }?.second ?: "其他 / 手动选择",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("地区（定到期时区）") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = regionMenu) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    androidx.compose.material3.DropdownMenu(expanded = regionMenu, onDismissRequest = { regionMenu = false }) {
                        regions.forEach { (iso, label) ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(if (iso == regionIso) "$label ✓" else label) },
                                onClick = { regionIso = iso; regionMenu = false },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                nameError = name.isBlank()
                if (nameError) return@TextButton
                onSave(
                    card.copy(
                        name = name.trim(),
                        number = number.takeIf { it.isNotBlank() },
                        carrier = carrier.takeIf { it.isNotBlank() },
                        ussdCode = ussd.takeIf { it.isNotBlank() },
                        regionIso = regionIso,
                        cardKind = cardKind,
                        tolerance = tolerance,
                        note = note.trim(),
                    )
                )
            }) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

// ---- 邮件草稿（邮件录入 → 一键转充值打卡闭环） ----

private fun isEmailDraft(d: CardDetail): Boolean =
    d.card.status == io.github.wzc666.esimkeeper.data.db.CardStatus.DRAFT.name &&
        d.card.note.startsWith("ICCID")

internal data class EmailDraftParts(
    val iccid: String?,
    val dates: List<String>,
    val amounts: List<String>,
)

/** note 格式（worker email handler）：`ICCID x · 日期 a,b · 金额 HKD 15,20 · 来自邮件「…」` */
internal fun parseEmailDraft(note: String): EmailDraftParts {
    val m = Regex("ICCID ([0-9]+) · 日期 ([^·]*) · 金额 ([^·]*)").find(note) ?: return EmailDraftParts(null, emptyList(), emptyList())
    val (iccid, datesRaw, amountsRaw) = m.destructured
    return EmailDraftParts(
        iccid = iccid.takeIf { it.isNotBlank() },
        dates = datesRaw.split(",").map(String::trim).filter(String::isNotEmpty),
        amounts = amountsRaw.split(",").map(String::trim).filter(String::isNotEmpty),
    )
}

@Composable
private fun EmailDraftPanel(
    d: CardDetail,
    vm: DetailViewModel,
    snackbar: SnackbarHostState,
    onDone: () -> Unit,
) {
    val parts = remember(d) { parseEmailDraft(d.card.note) }
    val targets by vm.targets.collectAsState()
    var attachDialog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("来自邮件的续费草稿", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("ICCID ${parts.iccid ?: "未识别"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                parts.dates.firstOrNull()?.let {
                    Text("到期日 $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                parts.amounts.firstOrNull()?.let {
                    Text("金额 $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                d.card.regionIso?.let { iso ->
                    io.github.wzc666.esimkeeper.domain.parser.RegionTable.byIso(iso)?.let { r ->
                        Text("地区 ${r.displayName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        if (targets.isEmpty()) {
            Text(
                "还没有可挂靠的卡：先在目标卡上建「充值续期」规则，再回来转换",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Button(
                onClick = { attachDialog = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("转为充值打卡") }
        }
        OutlinedButton(
            onClick = {
                vm.deleteDraft { onDone() }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("丢弃草稿") }
    }

    if (attachDialog) {
        DraftAttachDialog(
            targets = targets,
            prefillAmount = parts.amounts.firstOrNull()?.let { a -> Regex("[0-9]+(?:[.][0-9]+)?").find(a)?.value } ?: "",
            prefillDate = parts.dates.firstOrNull() ?: "",
            onDismiss = { attachDialog = false },
            onConfirm = { target, amount, expiry, currency ->
                vm.attachDraftToCard(target, amount, expiry, currency) { ok ->
                    attachDialog = false
                    if (ok) {
                        scope.launch { snackbar.showSnackbar("已挂到「${target.card.name}」，到期日已更新") }
                        onDone()
                    } else {
                        scope.launch { snackbar.showSnackbar("转换无效：金额非数字且未填到期日") }
                    }
                }
            },
        )
    }
}

@Composable
private fun DraftAttachDialog(
    targets: List<DetailViewModel.RechargeTarget>,
    prefillAmount: String,
    prefillDate: String,
    onDismiss: () -> Unit,
    onConfirm: (DetailViewModel.RechargeTarget, Double?, String?, String?) -> Unit,
) {
    var selected by remember { mutableStateOf<DetailViewModel.RechargeTarget?>(targets.firstOrNull()) }
    var amount by remember { mutableStateOf(prefillAmount) }
    var expiry by remember { mutableStateOf(prefillDate) }
    var currency by remember { mutableStateOf("CNY") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("挂到哪张卡") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                targets.forEach { t ->
                    if (t == selected) {
                        Button(onClick = { selected = t }, modifier = Modifier.fillMaxWidth()) { Text(t.card.name) }
                    } else {
                        OutlinedButton(onClick = { selected = t }, modifier = Modifier.fillMaxWidth()) { Text(t.card.name) }
                    }
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it },
                    label = { Text("金额（如 50）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = currency,
                    onValueChange = { currency = it.uppercase() },
                    label = { Text("币种（3 位代码，如 HKD）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                DatePickerField(expiry, "新到期日（可改）", { expiry = it }, Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected != null,
                onClick = { selected?.let { onConfirm(it, amount.toDoubleOrNull(), expiry.ifBlank { null }, currency) } },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

private fun expenseDate(millis: Long): String = Labels.formatEpochDay(
    Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).date.toEpochDays().toLong(),
)

private fun bindingStatusLabel(status: String): String = when (status) {
    BindingStatus.REBOUND.name -> "已换绑"
    BindingStatus.CLEARED.name -> "已清理"
    else -> "未换绑"
}
