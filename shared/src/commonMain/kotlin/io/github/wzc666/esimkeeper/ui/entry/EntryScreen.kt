package io.github.wzc666.esimkeeper.ui.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.wzc666.esimkeeper.ui.entryViewModel
import io.github.wzc666.esimkeeper.domain.CardKind
import io.github.wzc666.esimkeeper.domain.CarrierPresets
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.TimeMath
import io.github.wzc666.esimkeeper.domain.Tolerance
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import io.github.wzc666.esimkeeper.ui.common.Labels
import io.github.wzc666.esimkeeper.ui.theme.CockpitColors
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EntryScreen(
    onDone: () -> Unit,
    onBack: () -> Unit,
    prefill: EntryPrefill? = null,
    vm: EntryViewModel = entryViewModel(),
) {
    var form by rememberSaveable(prefill, stateSaver = EntryFormStateSaver) {
        mutableStateOf(EntryFormState.fromPrefill(prefill))
    }
    var regionMenu by remember { mutableStateOf(false) }

    val regions = remember { vm.regions() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("录入号码档案", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                form.name, { form = form.copy(name = it, nameError = false) },
                label = { Text("卡名（必填）") },
                isError = form.nameError,
                supportingText = if (form.nameError) {
                    { Text("卡名不能为空") }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("卡类型", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                CardKind.entries.forEachIndexed { idx, kind ->
                    SegmentedButton(
                        selected = form.cardKind == kind,
                        onClick = { form = form.copy(cardKind = kind) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = CardKind.entries.size),
                    ) {
                        Text(Labels.cardKind(kind.name))
                    }
                }
            }
            OutlinedTextField(
                form.number, { form = form.copy(number = it) },
                label = { Text("号码（可空）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                form.carrier, { form = form.copy(carrier = it) },
                label = { Text("运营商（可空，仅显示用）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                form.note, { form = form.copy(note = it) },
                label = { Text("备注（可空）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                form.ussd, { form = form.copy(ussd = it) },
                label = { Text("USSD 查询码（如 *122#，可空）") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            ExposedDropdownMenuBox(expanded = regionMenu, onExpandedChange = { regionMenu = it }) {
                OutlinedTextField(
                    value = regions.firstOrNull { it.first == form.regionIso }?.second ?: "其他 / 手动选择",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("地区（定到期时区）") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = regionMenu) },
                    modifier = Modifier.menuAnchor().fillMaxWidth(),
                )
                androidx.compose.material3.DropdownMenu(expanded = regionMenu, onDismissRequest = { regionMenu = false }) {
                    regions.forEach { (iso, label) ->
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(if (iso == form.regionIso) "$label ✓" else label) },
                            onClick = { form = form.copy(regionIso = iso); regionMenu = false },
                        )
                    }
                }
            }

            // 容忍度用 SegmentedButton
            Text("休眠容忍度", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Tolerance.entries.forEachIndexed { idx, t ->
                    SegmentedButton(
                        selected = form.tolerance == t,
                        onClick = { form = form.copy(tolerance = t) },
                        shape = SegmentedButtonDefaults.itemShape(index = idx, count = Tolerance.entries.size),
                    ) {
                        Text(Labels.tolerance(t))
                    }
                }
            }

            // ---- 快速预设（重录卡：一键带出地区/运营商/USSD + 规则骨架） ----
            Text(
                "快速预设",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CarrierPresets.all.forEach { p ->
                    androidx.compose.material3.AssistChip(
                        onClick = {
                            form = form.copy(
                                carrier = p.carrier,
                                regionIso = p.regionIso,
                                ussd = p.ussdCode ?: form.ussd,
                                drafts = p.rule?.let { r ->
                                    listOf(RuleDraft(type = r.type, baselineUnknown = r.baselineUnknown))
                                } ?: form.drafts,
                            )
                        },
                        label = { Text(p.label) },
                    )
                }
            }
            // ---- 规则 ----
            Text(
                "保号规则（可多条）",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp),
            )
            form.drafts.forEachIndexed { idx, d ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(d.summary(), Modifier.weight(1f))
                    TextButton(onClick = {
                        form = form.copy(drafts = form.drafts.filterIndexed { i, _ -> i != idx })
                    }) { Text("移除") }
                }
            }
            OutlinedButton(onClick = { form = form.copy(ruleDialogOpen = true) }) { Text("＋ 添加规则") }

            if (form.ruleError) {
                Text(
                    "有规则字段缺失：检查天数/日期是否已填",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Button(
                onClick = {
                    val current = form
                    val nameError = current.name.isBlank()
                    val entities = current.drafts.mapNotNull { it.toEntity() }
                    val ruleError = current.drafts.isNotEmpty() && entities.size != current.drafts.size
                    form = current.copy(nameError = nameError, ruleError = ruleError)
                    if (nameError || ruleError) return@Button
                    vm.create(
                        current.name, current.cardKind.name, current.number, current.carrier,
                        current.regionIso, current.tolerance.name, current.ussd, current.note,
                        current.drafts, current.prefill ?: prefill,
                    ) { ok ->
                        if (ok) onDone()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 32.dp),
            ) { Text("保存") }
        }
    }

    if (form.ruleDialogOpen) {
        RuleDraftDialog(
            draft = RuleDraft(),
            onConfirm = { d ->
                form = form.copy(drafts = form.drafts + d, ruleDialogOpen = false)
            },
            onDismiss = { form = form.copy(ruleDialogOpen = false) },
            todayEpochDay = TimeMath.todayEpochDay(Clock.System.now(), RegionTable.zoneOfIso(form.regionIso)),
        )
    }
}

/** M3 日期选择器字段：点击弹 DatePicker（DateRange 图标，不用 emoji） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerField(
    value: String,
    label: String,
    onPicked: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            placeholder = { Text("点击选择") },
            modifier = modifier,
            trailingIcon = { Icon(Icons.Filled.DateRange, contentDescription = "选择日期") },
        )
        // readOnly TextField 会吞掉点击，用透明覆盖层接住
        Box(
            Modifier
                .matchParentSize()
                .clickableNoRipple { open = true },
        )
    }
    if (open) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = Labels.parseEpochDay(value)
                ?.let { LocalDate.fromEpochDays(it.toInt()).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() },
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        val day = Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.UTC).date
                        onPicked(day.toString())
                    }
                    open = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } },
        ) {
            DatePicker(state = state)
        }
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.clickable(interactionSource = null, indication = null, onClick = onClick)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RuleDraftDialog(
    draft: RuleDraft,
    onConfirm: (RuleDraft) -> Unit,
    onDismiss: () -> Unit,
    todayEpochDay: Long,
    isEdit: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    val todayStr = Labels.formatEpochDay(todayEpochDay)
    var d by rememberSaveable(draft, stateSaver = RuleDraftSaver) {
        mutableStateOf(
            if (draft.type == RuleType.ONE_TIME && draft.oneTimeByDays && draft.startDate.isBlank()) {
                draft.copy(startDate = todayStr)
            } else {
                draft
            }
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) "编辑规则" else "添加规则") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // FilterChip 提供完整选中态
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RuleType.entries.forEach { t ->
                        FilterChip(
                            selected = d.type == t,
                            onClick = {
                                d = d.copy(
                                    type = t,
                                    startDate = if (t == RuleType.ONE_TIME && d.startDate.isBlank()) todayStr else d.startDate,
                                )
                            },
                            label = { Text(Labels.ruleType(t)) },
                        )
                    }
                }
                when (d.type) {
                    RuleType.RECHARGE -> {
                        DatePickerField(d.expiryDate, "到期日", { d = d.copy(expiryDate = it) }, Modifier.fillMaxWidth())
                        OutlinedTextField(
                            d.tiersText, { d = d.copy(tiersText = it) },
                            label = { Text("充值分档（金额=天数，如 20=30; 33=60）") },
                            singleLine = true,
                        )
                    }

                    RuleType.ONE_TIME -> {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            listOf(true, false).forEachIndexed { idx, byDays ->
                                SegmentedButton(
                                    selected = d.oneTimeByDays == byDays,
                                    onClick = {
                                        d = d.copy(
                                            oneTimeByDays = byDays,
                                            startDate = if (byDays && d.startDate.isBlank()) todayStr else d.startDate,
                                            baselineUnknown = if (byDays) false else d.baselineUnknown,
                                        )
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = 2),
                                ) {
                                    Text(if (byDays) "按天数" else "指定到期日")
                                }
                            }
                        }
                        if (d.oneTimeByDays) {
                            DatePickerField(
                                d.startDate.ifBlank { todayStr },
                                "起算日",
                                { d = d.copy(startDate = it) },
                                Modifier.fillMaxWidth(),
                            )
                            val days = d.validDays.toIntOrNull()
                            val daysError = d.validDays.isNotBlank() &&
                                (days == null || days !in 1..RuleDraft.MAX_ONE_TIME_DAYS)
                            OutlinedTextField(
                                d.validDays, { d = d.copy(validDays = it) },
                                label = { Text("有效天数") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                isError = daysError,
                                supportingText = if (daysError) {
                                    { Text("请输入 1–${RuleDraft.MAX_ONE_TIME_DAYS} 的整数") }
                                } else null,
                            )
                            val due = d.computedExpiryEpochDay()
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                            ) {
                                Column(
                                    Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        "将保存为",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        if (due != null) "到期日 ${Labels.formatEpochDay(due)}" else "到期日 —",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        if (due != null) "起算日 + ${d.validDays} 天" else "填报有效天数后自动计算",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        } else {
                            DatePickerField(d.expiryDate, "到期日", { d = d.copy(expiryDate = it) }, Modifier.fillMaxWidth())
                        }
                        if (isEdit && !d.oneTimeByDays) {
                            Text(
                                "已有规则只存了到期日，无法还原原始天数。切到「按天数」将按新的起算日重新计算并覆盖到期日。",
                                style = MaterialTheme.typography.bodySmall,
                                color = CockpitColors.Amber,
                            )
                        }
                    }

                    RuleType.ACTIVITY -> {
                        OutlinedTextField(
                            d.cycleDays, { d = d.copy(cycleDays = it) },
                            label = { Text("周期天数") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            isError = d.cycleDays.toIntOrNull()?.let { v -> v <= 0 } ?: (d.cycleDays.isNotBlank()),
                            supportingText = if (d.cycleDays.toIntOrNull()?.let { v -> v <= 0 } == true) {
                                { Text("请输入大于 0 的天数") }
                            } else null,
                        )
                        DatePickerField(d.expiryDate, "起算日（可选：最近确知活跃日）", { d = d.copy(expiryDate = it) }, Modifier.fillMaxWidth())
                        Text(
                            "不知道周期走到哪了？填你确知卡还活跃的日子（如激活/购卡日），按最坏情况倒计时；完成一次保活打卡后自动精确。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    RuleType.BALANCE_MIN -> {
                        OutlinedTextField(
                            d.balanceMin, { d = d.copy(balanceMin = it) },
                            label = { Text("余额下限") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                        )
                        OutlinedTextField(
                            d.zeroBalanceMonths, { d = d.copy(zeroBalanceMonths = it) },
                            label = { Text("零余额容忍月数") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                    }

                    RuleType.ACTIVATE_BY ->
                        DatePickerField(d.activateDeadline, "启用截止日", { d = d.copy(activateDeadline = it) }, Modifier.fillMaxWidth())
                }
                OutlinedTextField(
                    if (d.type == RuleType.ONE_TIME && d.oneTimeByDays) {
                        d.windowDays.ifBlank { d.validDays }
                    } else {
                        d.windowDays.ifBlank { d.cycleDays }
                    },
                    { d = d.copy(windowDays = it) },
                    label = { Text("官方窗口天数（默认 180，定提醒起点）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    supportingText = if (d.type == RuleType.ONE_TIME && d.oneTimeByDays) {
                        { Text("留空时跟随有效天数") }
                    } else null,
                )
                // ACTIVITY 基线由打卡派生，引擎不读 baselineUnknown，勾选只会误导；
                // ONE_TIME 按天数到期日必然已知，也不需要基线未知
                val showBaselineUnknown = d.type != RuleType.ACTIVITY &&
                    !(d.type == RuleType.ONE_TIME && d.oneTimeByDays)
                if (showBaselineUnknown) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = d.baselineUnknown, onCheckedChange = { d = d.copy(baselineUnknown = it) })
                        Text("基线未知（先置灰，查后补录）")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(d) },
                enabled = d.toEntity() != null,
            ) { Text(if (isEdit) "保存" else "添加") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )
}


