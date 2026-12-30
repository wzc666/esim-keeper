package io.github.wzc666.esimkeeper.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import io.github.wzc666.esimkeeper.domain.Currencies
import io.github.wzc666.esimkeeper.domain.RechargeMath
import io.github.wzc666.esimkeeper.domain.RechargeValidation
import io.github.wzc666.esimkeeper.domain.Tier
import io.github.wzc666.esimkeeper.domain.TimeMath
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import io.github.wzc666.esimkeeper.ui.entry.DatePickerField
import io.github.wzc666.esimkeeper.ui.theme.CockpitColors
import kotlinx.datetime.Clock

/**
 * 充值/更新余额。`allowBalanceOnly=true` 时只填余额也能保存（BALANCE_MIN 用）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RechargeDialog(
    card: CardEntity,
    tiers: List<Tier>,
    initialCurrency: String = "CNY",
    allowBalanceOnly: Boolean = true,
    onConfirm: (amount: Double?, expiryText: String, balance: Double?, currency: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var amount by remember { mutableStateOf("") }
    var expiry by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var currency by remember { mutableStateOf(Currencies.normalize(initialCurrency) ?: "CNY") }
    val today = remember { TimeMath.todayEpochDay(Clock.System.now(), RegionTable.zoneOfIso(card.regionIso)) }
    val preview = RechargeMath.newExpiry(
        amount = amount.toDoubleOrNull(),
        tiers = tiers,
        todayEpochDay = today,
        manualEpochDay = Labels.parseEpochDay(expiry),
    )
    val balanceValue = balance.toDoubleOrNull()
    val canSave = if (allowBalanceOnly) {
        RechargeValidation.canSave(preview, balanceValue)
    } else {
        preview != null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = CockpitColors.CardHigh,
        title = { Text("充值打卡") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    amount, { amount = it },
                    label = { Text("金额（如 50）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    currency, { currency = it.uppercase() },
                    label = { Text("币种（3 位代码，如 HKD）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Currencies.common.forEach { code ->
                        AssistChip(onClick = { currency = code }, label = { Text(code) })
                    }
                }
                DatePickerField(expiry, "新到期日（留空按分档自动算）", { expiry = it }, Modifier.fillMaxWidth())
                Text(
                    if (preview != null) "将续期至 ${Labels.formatEpochDay(preview)}"
                    else if (allowBalanceOnly) "填金额/到期日，或只更新余额"
                    else "填金额或手填到期日",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (preview != null) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    balance, { balance = it },
                    label = { Text("充值后余额（可空）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = { onConfirm(amount.toDoubleOrNull(), expiry, balanceValue, currency) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("保存", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
