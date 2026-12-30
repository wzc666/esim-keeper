package io.github.wzc666.esimkeeper.ui.expenses

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.wzc666.esimkeeper.ui.expensesViewModel
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.domain.Currencies
import io.github.wzc666.esimkeeper.domain.CurrencyTotal
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.domain.ExpensePeriod
import io.github.wzc666.esimkeeper.domain.ExpenseStats
import io.github.wzc666.esimkeeper.ui.common.Labels
import io.github.wzc666.esimkeeper.ui.common.Money
import io.github.wzc666.esimkeeper.ui.entry.DatePickerField
import kotlinx.coroutines.launch
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

private sealed interface ExpenseDialogState {
    data object New : ExpenseDialogState
    data class Edit(val expense: ExpenseEntity) : ExpenseDialogState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    initialCardId: String?,
    initialPeriod: ExpensePeriod,
    startAdd: Boolean,
    onBack: () -> Unit,
    vm: ExpensesViewModel = expensesViewModel(),
) {
    val ui by vm.ui.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<ExpenseDialogState?>(null) }
    var autoOpened by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.load(initialCardId, initialPeriod) }
    LaunchedEffect(ui.loaded) {
        if (startAdd && ui.loaded && !autoOpened) {
            dialog = ExpenseDialogState.New
            autoOpened = true
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("费用", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        // 与看板同一停靠方式：圆形 FAB 进底栏，避免浮层遮挡列表右侧金额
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
                        onClick = { dialog = ExpenseDialogState.New },
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "记一笔费用")
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExpensePeriod.entries.forEach { p ->
                        FilterChip(
                            selected = ui.period == p,
                            onClick = { vm.setPeriod(p) },
                            label = { Text(Labels.expensePeriod(p)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }
            }

            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CardFilterChip(
                        filter = ui.cardFilter,
                        cards = ui.cards,
                        onSelect = { vm.setCardFilter(it) },
                    )
                }
            }

            item { SummaryCard(ui.summary) }

            if (ui.loaded && ui.filtered.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            if (ui.all.isEmpty()) "还没有费用记录" else "当前筛选没有记录",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            "购买、充值、月租、漫游都能记在这里",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            ui.summary?.let { summary ->
                if (summary.byCategory.isNotEmpty()) {
                    item {
                        Breakdown(
                            title = "按类别",
                            rows = summary.byCategory.map {
                                BreakdownRow(Labels.expenseCategory(it.category), it.totals)
                            },
                        )
                    }
                }
                if (summary.byCardKind.isNotEmpty()) {
                    item {
                        Breakdown(
                            title = "按卡类型",
                            rows = summary.byCardKind.map {
                                BreakdownRow(Labels.cardKind(it.cardKind), it.totals)
                            },
                        )
                    }
                }
                if (summary.byCard.isNotEmpty()) {
                    item {
                        Breakdown(
                            title = "按卡片",
                            rows = summary.byCard.map {
                                BreakdownRow(
                                    label = it.cardName,
                                    totals = it.totals,
                                    onClick = {
                                        val cardId = it.cardId
                                        vm.setCardFilter(
                                            if (cardId == null) ExpenseCardFilter.Unbound
                                            else ExpenseCardFilter.Card(cardId)
                                        )
                                    },
                                )
                            },
                        )
                    }
                }
            }

            if (ui.filtered.isNotEmpty()) {
                item {
                    Text(
                        "明细",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(ui.filtered, key = { it.id }) { e ->
                    ExpenseRow(
                        expense = e,
                        cardName = ui.cards.firstOrNull { it.id == e.cardId }?.name
                            ?: if (e.cardId == null) "未绑定" else "已删除卡片",
                        onClick = { dialog = ExpenseDialogState.Edit(e) },
                    )
                }
            }
        }
    }

    dialog?.let { state ->
        ExpenseDialog(
            initial = (state as? ExpenseDialogState.Edit)?.expense,
            presetCardId = initialCardId,
            cards = ui.cards,
            onSave = { id, cardId, category, amount, currency, occurredAt, note ->
                vm.save(id, cardId, category, amount, currency, occurredAt, note) { ok ->
                    if (ok) {
                        dialog = null
                        scope.launch { snackbar.showSnackbar("已保存") }
                    } else {
                        scope.launch { snackbar.showSnackbar("保存失败：检查金额与币种") }
                    }
                }
            },
            onDelete = { id ->
                vm.delete(id) { ok ->
                    if (ok) {
                        dialog = null
                        scope.launch { snackbar.showSnackbar("已删除") }
                    } else {
                        scope.launch { snackbar.showSnackbar("删除失败") }
                    }
                }
            },
            onDismiss = { dialog = null },
        )
    }
}

@Composable
private fun CardFilterChip(
    filter: ExpenseCardFilter,
    cards: List<CardEntity>,
    onSelect: (ExpenseCardFilter) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = when (filter) {
        ExpenseCardFilter.All -> "全部卡片"
        ExpenseCardFilter.Unbound -> "未绑定卡片"
        is ExpenseCardFilter.Card ->
            cards.firstOrNull { it.id == filter.id }?.let { cardLabel(it) } ?: "已删除卡片"
    }
    Box {
        FilterChip(
            selected = filter != ExpenseCardFilter.All,
            onClick = { expanded = true },
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label)
                    Icon(
                        Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MaterialTheme.colorScheme.primary,
                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            ),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text("全部卡片") },
                onClick = { onSelect(ExpenseCardFilter.All); expanded = false },
            )
            DropdownMenuItem(
                text = { Text("未绑定卡片") },
                onClick = { onSelect(ExpenseCardFilter.Unbound); expanded = false },
            )
            cards.forEach { c ->
                DropdownMenuItem(
                    text = { Text(cardLabel(c)) },
                    onClick = { onSelect(ExpenseCardFilter.Card(c.id)); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun SummaryCard(summary: io.github.wzc666.esimkeeper.domain.ExpenseSummary?) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "本期支出",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (summary == null || summary.totals.isEmpty()) {
                Text("本期还没有费用记录", style = MaterialTheme.typography.bodyMedium)
            } else {
                summary.totals.forEach { t ->
                    Text(
                        Money.format(t.total, t.currency),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    "共 ${summary.count} 笔",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class BreakdownRow(
    val label: String,
    val totals: List<CurrencyTotal>,
    val onClick: (() -> Unit)? = null,
)

@Composable
private fun Breakdown(title: String, rows: List<BreakdownRow>) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            rows.forEach { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        row.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                    Text(
                        moneyLine(row.totals),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = if (row.onClick != null) {
                            Modifier.clickable { row.onClick.invoke() }
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }
    }
}

private fun moneyLine(totals: List<CurrencyTotal>): String =
    totals.joinToString(" · ") { Money.format(it.total, it.currency) }

@Composable
private fun ExpenseRow(expense: ExpenseEntity, cardName: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${Labels.expenseCategory(categoryOf(expense.category))} · $cardName",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    dateText(expense.occurredAt) + expense.note.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                Money.format(expense.amount, expense.currency),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private fun dateText(millis: Long): String =
    Labels.formatEpochDay(
        Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).date.toEpochDays().toLong(),
    )
