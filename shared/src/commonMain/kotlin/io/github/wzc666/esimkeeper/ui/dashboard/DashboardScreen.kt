package io.github.wzc666.esimkeeper.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import io.github.wzc666.esimkeeper.ui.LocalPlatformUi
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.wzc666.esimkeeper.ui.dashboardViewModel
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.domain.Risk
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.ui.common.CardHeadlineKind
import io.github.wzc666.esimkeeper.ui.common.CardStatusText
import io.github.wzc666.esimkeeper.ui.common.Labels
import io.github.wzc666.esimkeeper.ui.common.QuickCheckinDialog
import io.github.wzc666.esimkeeper.ui.common.RechargeDialog
import io.github.wzc666.esimkeeper.ui.common.SectionTitle
import io.github.wzc666.esimkeeper.ui.common.TaskAction
import io.github.wzc666.esimkeeper.ui.expenses.ExpenseDialog
import io.github.wzc666.esimkeeper.ui.theme.CockpitColors
import io.github.wzc666.esimkeeper.ui.theme.riskColor
import androidx.compose.material3.Surface
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    onOpenCard: (String) -> Unit,
    onAdd: () -> Unit,
    onOpenSim: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenExpenses: () -> Unit,
    vm: DashboardViewModel = dashboardViewModel(),
) {
    val ui by vm.ui.collectAsState()
    val refreshing by vm.refreshing.collectAsState()
    var filter by remember { mutableStateOf(DashFilter.ALL) }
    var searching by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var checkinTask by remember { mutableStateOf<CardTask?>(null) }
    var rechargeTask by remember { mutableStateOf<CardTask?>(null) }
    var expenseTask by remember { mutableStateOf<CardTask?>(null) }
    var activateTask by remember { mutableStateOf<CardTask?>(null) }

    LaunchedEffect(Unit) { vm.refresh() }
    LaunchedEffect(searching) { if (searching) searchFocus.requestFocus() }

    // 紧凑顶栏弃 LargeTopAppBar——首屏直接见到任务卡
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    if (searching) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("搜索卡名 / 号码 / 运营商") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = CockpitColors.CardHigh,
                                unfocusedContainerColor = CockpitColors.CardHigh,
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                cursorColor = CockpitColors.Text,
                            ),
                            modifier = Modifier.fillMaxWidth().height(52.dp).focusRequester(searchFocus),
                        )
                    } else {
                        Text("eSIM 管家", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    if (searching) {
                        IconButton(onClick = { searching = false; query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "关闭搜索")
                        }
                    } else {
                        IconButton(onClick = { searching = true }) {
                            Icon(Icons.Filled.Search, contentDescription = "搜索")
                        }
                        IconButton(onClick = onOpenExpenses) {
                            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = "费用")
                        }
                        Box {
                            IconButton(onClick = { moreMenu = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "更多")
                            }
                            DropdownMenu(
                                expanded = moreMenu,
                                onDismissRequest = { moreMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("SIM 实况") },
                                    leadingIcon = { Icon(Icons.Filled.SimCard, contentDescription = null) },
                                    onClick = { moreMenu = false; onOpenSim() },
                                )
                                DropdownMenuItem(
                                    text = { Text("设置") },
                                    leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                    onClick = { moreMenu = false; onOpenSettings() },
                                )
                            }
                        }
                    }
                },
            )
        },
        // UI v3：圆形主蓝 FAB。停靠在底栏内，避免浮层遮挡列表右侧倒计时/徽章
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(88.dp),
                    contentAlignment = Alignment.BottomEnd,
                ) {
                    FloatingActionButton(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = CircleShape,
                        onClick = onAdd,
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "录入")
                    }
                }
            }
        },
    ) { padding ->
        when {
            ui == null -> Box(
                Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) { Text("加载中…", color = MaterialTheme.colorScheme.onSurfaceVariant) }

            ui!!.rows.isEmpty() -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { vm.pullRefresh() },
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                // 空态用单 item LazyColumn 承载：既可下拉刷新，又保持整页垂直居中
                LazyColumn(Modifier.fillMaxSize()) {
                    item {
                        EmptyDashboard(
                            modifier = Modifier.fillParentMaxSize(),
                            onAdd = onAdd,
                            onSeedDemo = { vm.seedDemo() },
                        )
                    }
                }
            }

            else -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { vm.pullRefresh() },
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                DashboardList(
                    ui = ui!!,
                    filter = filter,
                    onFilter = { filter = it },
                    modifier = Modifier.fillMaxSize(),
                    onOpenCard = onOpenCard,
                    onOpenSettings = onOpenSettings,
                    query = query,
                    onTaskAction = { task ->
                        when (task.action) {
                            TaskAction.CHECKIN -> checkinTask = task
                            TaskAction.RECHARGE -> rechargeTask = task
                            TaskAction.EXPENSE -> expenseTask = task
                            TaskAction.ACTIVATE -> activateTask = task
                            TaskAction.FIX -> onOpenCard(task.row.card.id)
                        }
                    },
                )
            }
        }
    }

    checkinTask?.let { task ->
        QuickCheckinDialog(
            onConfirm = { date ->
                checkinTask = null
                vm.quickCheckin(task.row.card.id, task.ruleId, date) { ok ->
                    if (ok) scope.launch { snackbar.showSnackbar("已打卡，倒计时已更新") }
                }
            },
            onDismiss = { checkinTask = null },
        )
    }

    rechargeTask?.let { task ->
        val rule = task.row.evaluation.statuses
            .firstOrNull { it.rule.id == task.ruleId }?.rule
            ?: task.row.evaluation.statuses.firstOrNull { it.rule.type == RuleType.RECHARGE }?.rule
        RechargeDialog(
            card = task.row.card,
            tiers = rule?.tiers.orEmpty(),
            onConfirm = { amount, expiry, balance, currency ->
                rechargeTask = null
                vm.recharge(task.row.card.id, amount, expiry, balance, currency) { ok ->
                    if (ok) scope.launch { snackbar.showSnackbar("充值已记录") }
                }
            },
            onDismiss = { rechargeTask = null },
        )
    }

    expenseTask?.let { task ->
        ExpenseDialog(
            initial = null,
            presetCardId = task.row.card.id,
            cards = ui?.rows?.map { it.card }?.distinctBy { it.id }.orEmpty(),
            presetCategory = ExpenseCategory.PURCHASE,
            onSave = { _, cardId, category, amount, currency, occurredAt, note ->
                expenseTask = null
                vm.addExpense(cardId, category, amount, currency, occurredAt, note) { ok ->
                    if (ok) scope.launch { snackbar.showSnackbar("费用已记账") }
                }
            },
            onDelete = {},
            onDismiss = { expenseTask = null },
        )
    }

    activateTask?.let { task ->
        AlertDialog(
            onDismissRequest = { activateTask = null },
            title = { Text("记录首次激活？") },
            text = { Text("将完成「启用截止」规则，卡进入正常保活。") },
            confirmButton = {
                TextButton(onClick = {
                    activateTask = null
                    vm.activate(task.row.card.id, task.ruleId) { ok ->
                        if (ok) scope.launch { snackbar.showSnackbar("已记录首次激活") }
                    }
                }) { Text("确认") }
            },
            dismissButton = { TextButton(onClick = { activateTask = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun EmptyDashboard(modifier: Modifier, onAdd: () -> Unit, onSeedDemo: () -> Unit) {
    val debuggable = LocalPlatformUi.current.isDebugBuild()
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.SimCard, contentDescription = null,
                modifier = Modifier.size(36.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text("还没有号码档案", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(
            "看板以档案库为唯一来源——不插在手机里的卡也在这里管理。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 10.dp),
        )
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("录入第一张卡")
        }
        if (debuggable) {
            TextButton(onClick = onSeedDemo, modifier = Modifier.fillMaxWidth()) {
                Text("插入演示数据")
            }
        }
    }
}

@Composable
private fun DashboardList(
    ui: DashboardUi,
    filter: DashFilter,
    onFilter: (DashFilter) -> Unit,
    modifier: Modifier,
    onOpenCard: (String) -> Unit,
    onOpenSettings: () -> Unit,
    query: String,
    onTaskAction: (CardTask) -> Unit,
) {
    val view = DashboardViewBuilder.build(ui, filter, query)
    val tasks = view.tasks
    val setupRows = view.setupRows
    val filteredRows = view.rows

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- 提醒未启用（仅正式卡存在时提醒配置；草稿不打扰） ----
        if (ui.reminderSetupNeeded && ui.rows.any { it.card.status != CardStatus.DRAFT.name }) {
            item { ReminderSetupBanner(onOpenSettings) }
        }

        // ---- 筛选 ----
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DashFilter.entries.forEach { f ->
                    val count = when (f) {
                        DashFilter.ALL -> ui.rows.size
                        DashFilter.ACTION -> ui.actionCount
                        DashFilter.DRAFT -> ui.draftCount
                    }
                    FilterChip(
                        selected = filter == f,
                        onClick = { onFilter(f) },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(f.label)
                                Spacer(Modifier.size(6.dp))
                                Text(
                                    "$count",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (filter == f) {
                                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = filter == f,
                            borderColor = MaterialTheme.colorScheme.outlineVariant,
                            selectedBorderColor = MaterialTheme.colorScheme.primary,
                        ),
                    )
                }
            }
        }

        // ---- 接下来 30 天：就地完成 ----
        if (tasks.isNotEmpty()) {
            item { SectionTitle("接下来 30 天") }
            items(tasks, key = { "task-${it.row.card.id}" }) { task ->
                TaskRow(
                    task = task,
                    onOpen = { onOpenCard(task.row.card.id) },
                    onAction = { onTaskAction(task) },
                )
            }
        }

        // ---- 待补录：GRAY / 无规则 ----
        if (setupRows.isNotEmpty()) {
            item { SectionTitle("待补录") }
            items(setupRows, key = { "setup-${it.card.id}" }) { row ->
                SetupRow(row, onOpen = { onOpenCard(row.card.id) })
            }
        }

        // ---- 完整列表（已在分区展示的卡不重复列） ----
        if (filteredRows.isNotEmpty()) {
            items(filteredRows, key = { it.card.id }) { row ->
                Box(Modifier.animateItem()) {
                    DashboardRowCard(row, onClick = { onOpenCard(row.card.id) })
                }
            }
        }
        view.emptyText?.let { text ->
            item {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun TaskRow(task: CardTask, onOpen: () -> Unit, onAction: () -> Unit) {
    val row = task.row
    val risk = row.evaluation.overall
    Card(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CockpitColors.CardHigh)
                    .border(1.dp, CockpitColors.Border, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    leadIconOf(ruleOfTask(row, task)?.rule?.type), contentDescription = null,
                    modifier = Modifier.size(18.dp), tint = riskColor(risk),
                )
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    row.card.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(regionNumberLine(row), taskRuleSummary(row, task))
                        .filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(start = 8.dp),
            ) {
                Text(
                    task.daysLeft?.let { CardStatusText.daysLeftText(it) } ?: CardStatusText.BALANCE_LOW_TEXT,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = riskColor(risk),
                )
                Button(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.padding(top = 4.dp).heightIn(min = 48.dp),
                ) {
                    Text(actionLabel(task.action), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun SetupRow(row: DashboardRow, onOpen: () -> Unit) {
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CockpitColors.Card,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(row.card.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    "基线未知 · 补录一次活动或到期日",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

private fun actionLabel(action: TaskAction): String = when (action) {
    TaskAction.CHECKIN -> "打卡"
    TaskAction.RECHARGE -> "充值"
    TaskAction.EXPENSE -> "记费用"
    TaskAction.ACTIVATE -> "已激活"
    TaskAction.FIX -> "补录"
}

@Composable
private fun ReminderSetupBanner(onOpenSettings: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "提醒还没启用",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onOpenSettings) { Text("去设置") }
            }
            // 副标题独占整行：大字号下不会被按钮挤成窄列
            Text(
                "配置同步后，云端才会在到期前提醒你",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

/** 主规则类型 → 语义图标（UI v3.1：弃千篇一律 SIM 图标） */
private fun leadIconOf(row: DashboardRow) = leadIconOf(row.evaluation.statuses.firstOrNull()?.rule?.type)

private fun leadIconOf(type: RuleType?) = when (type) {
    RuleType.RECHARGE -> Icons.Filled.CreditCard
    RuleType.ACTIVITY -> Icons.Filled.Bolt
    RuleType.ACTIVATE_BY -> Icons.Filled.PowerSettingsNew
    RuleType.BALANCE_MIN -> Icons.Filled.AccountBalanceWallet
    RuleType.ONE_TIME -> Icons.Filled.Event
    else -> Icons.Filled.SimCard
}

@Composable
private fun DashboardRowCard(row: DashboardRow, onClick: () -> Unit) {
    val risk = row.evaluation.overall
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = CockpitColors.Card),
        border = BorderStroke(1.dp, CockpitColors.Border),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // iOS Settings 风格彩色图标方块：风险色实底 + 语义图标；34dp 紧凑
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CockpitColors.CardHigh)
                    .border(1.dp, CockpitColors.Border, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    leadIconOf(row), contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = riskColor(risk),
                )
            }

            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    row.card.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (row.badge == SimBadge.ENABLED) {
                        Box(
                            Modifier.size(6.dp).clip(CircleShape)
                                .background(riskColor(Risk.GREEN)),
                        )
                        Spacer(Modifier.size(4.dp))
                    }
                    val line = regionNumberLine(row)
                    if (line.isNotEmpty()) {
                        Text(
                            line,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Text(
                    ruleSummary(row),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(horizontalAlignment = Alignment.End) {
                val headline = CardStatusText.headline(row.evaluation)
                if (headline.kind == CardHeadlineKind.PENDING) {
                    // 基线未知降权：灰常规字重，不抢卡名层级
                    Text(
                        headline.text,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        headline.text,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = when (headline.kind) {
                            CardHeadlineKind.BALANCE_OK -> riskColor(Risk.GREEN)
                            CardHeadlineKind.BALANCE_LOW -> riskColor(Risk.RED)
                            else -> riskColor(risk)
                        },
                    )
                }
            }

            Icon(
                Icons.Filled.KeyboardArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

private fun ruleSummary(row: DashboardRow): String {
    val names = row.evaluation.statuses.map { Labels.ruleType(it.rule.type) }.distinct()
    val carrier = row.card.carrier?.takeIf { it.isNotBlank() && it != row.card.name }
    return listOfNotNull(
        carrier,
        if (names.isEmpty()) "无规则" else names.joinToString(" / "),
    ).joinToString(" · ")
}

/** 任务行副标题：只展示 task.ruleId 对应的那条规则，与动作同源 */
private fun taskRuleSummary(row: DashboardRow, task: CardTask): String {
    val label = ruleOfTask(row, task)?.let { Labels.ruleType(it.rule.type) } ?: "无规则"
    val carrier = row.card.carrier?.takeIf { it.isNotBlank() && it != row.card.name }
    return listOfNotNull(carrier, label).joinToString(" · ")
}

/** 卡类型 · 地区 · 号码（未填则省略，全空时返回空串由调用方跳过） */
private fun regionNumberLine(row: DashboardRow): String = listOfNotNull(
    row.card.cardKind?.let { Labels.cardKind(it) },
    io.github.wzc666.esimkeeper.domain.parser.RegionTable.byIso(row.card.regionIso)?.displayName,
    row.card.number?.takeIf { it.isNotBlank() },
).joinToString(" · ")
