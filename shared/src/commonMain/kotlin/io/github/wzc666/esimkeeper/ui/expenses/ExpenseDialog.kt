package io.github.wzc666.esimkeeper.ui.expenses

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CardStatus
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.domain.Currencies
import io.github.wzc666.esimkeeper.domain.ExpenseCategory
import io.github.wzc666.esimkeeper.ui.common.Labels
import io.github.wzc666.esimkeeper.ui.common.Money
import io.github.wzc666.esimkeeper.ui.entry.DatePickerField
import io.github.wzc666.esimkeeper.ui.theme.CockpitColors
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

internal fun cardLabel(c: CardEntity): String =
    c.name + if (c.status == CardStatus.ARCHIVED.name) "（已归档）" else ""

internal fun categoryOf(raw: String): ExpenseCategory =
    ExpenseCategory.entries.firstOrNull { it.name == raw } ?: ExpenseCategory.OTHER

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseDialog(
    initial: ExpenseEntity?,
    presetCardId: String?,
    cards: List<CardEntity>,
    presetCategory: ExpenseCategory? = null,
    presetCurrency: String = "CNY",
    onSave: (String?, String?, ExpenseCategory, Double, String, Long, String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var amount by remember(initial?.id) {
        mutableStateOf(initial?.let { Money.amount(it.amount) } ?: "")
    }
    var currency by remember(initial?.id) {
        mutableStateOf(initial?.currency ?: if (initial == null) presetCurrency else "")
    }
    var category by remember(initial?.id) {
        mutableStateOf(initial?.let { categoryOf(it.category) } ?: presetCategory ?: ExpenseCategory.PURCHASE)
    }
    var cardId by remember(initial?.id) {
        mutableStateOf(initial?.cardId ?: presetCardId)
    }
    var date by remember(initial?.id) {
        mutableStateOf(
            initial?.let {
                Instant.fromEpochMilliseconds(it.occurredAt)
                    .toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
            } ?: Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
        )
    }
    var note by remember(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }
    var error by remember(initial?.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var cardMenu by remember { mutableStateOf(false) }

    val selectedCardLabel = when {
        cardId == null -> "不关联卡片"
        else -> cards.firstOrNull { it.id == cardId }?.let { cardLabel(it) }
            ?: "已删除卡片"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = CockpitColors.CardHigh,
        title = { Text(if (initial == null) "记一笔费用" else "编辑费用") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it; error = null },
                    label = { Text("金额") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = currency,
                    onValueChange = { currency = it.uppercase(); error = null },
                    label = { Text("币种（3 位代码）") },
                    singleLine = true,
                    supportingText = { Text("如 CNY、HKD、USD") },
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Currencies.common.forEach { code ->
                        AssistChip(
                            onClick = { currency = code; error = null },
                            label = { Text(code) },
                        )
                    }
                }
                Text("类别", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExpenseCategory.entries.forEach { c ->
                        val selected = category == c
                        Surface(
                            onClick = { category = c },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else CockpitColors.Card,
                            contentColor = if (selected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else CockpitColors.Border,
                            ),
                        ) {
                            Text(
                                Labels.expenseCategory(c),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
                ExposedDropdownMenuBox(expanded = cardMenu, onExpandedChange = { cardMenu = it }) {
                    OutlinedTextField(
                        value = selectedCardLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("关联卡片") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = cardMenu) },
                        modifier = Modifier.menuAnchor().fillMaxWidth(),
                    )
                    androidx.compose.material3.DropdownMenu(
                        expanded = cardMenu,
                        onDismissRequest = { cardMenu = false },
                    ) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text("不关联卡片") },
                            onClick = { cardId = null; cardMenu = false },
                        )
                        if (cardId != null && cards.none { it.id == cardId }) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("已删除卡片") },
                                onClick = { cardMenu = false },
                            )
                        }
                        cards.forEach { c ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(cardLabel(c)) },
                                onClick = { cardId = c.id; cardMenu = false },
                            )
                        }
                    }
                }
                DatePickerField(date, "日期", { date = it; error = null }, Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注（可空）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (initial?.sourceCheckinId != null) {
                    Text(
                        "来自充值打卡",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                val amt = amount.toDoubleOrNull()
                val code = Currencies.normalize(currency)
                val day = Labels.parseEpochDay(date)
                error = when {
                    amt == null || amt <= 0.0 -> "请输入大于 0 的金额"
                    code == null -> "币种需为 3 位字母代码"
                    day == null -> "请选择日期"
                    else -> null
                }
                if (error != null) return@Button
                val occurredAt = LocalDate.fromEpochDays(day!!.toInt())
                    .atTime(12, 0)
                    .toInstant(TimeZone.currentSystemDefault())
                    .toEpochMilliseconds()
                onSave(initial?.id, cardId, category, amt!!, code!!, occurredAt, note.trim())
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("保存", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (initial != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("删除", color = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("取消") }
            }
        },
    )

    if (confirmDelete && initial != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除这笔费用？") },
            text = { Text("只删除费用记录，不会删除对应的打卡记录。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(initial.id)
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}
