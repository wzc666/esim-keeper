package io.github.wzc666.esimkeeper.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.text.format.DateFormat
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import io.github.wzc666.esimkeeper.ui.syncViewModel
import io.github.wzc666.esimkeeper.ui.backupViewModel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import io.github.wzc666.esimkeeper.data.backup.BackupCodec
import io.github.wzc666.esimkeeper.data.backup.BackupImportMode
import io.github.wzc666.esimkeeper.data.backup.BackupImportPreview
import io.github.wzc666.esimkeeper.data.notify.AppNotifier
import io.github.wzc666.esimkeeper.ui.common.SectionTitle
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** 设置页：提醒 + 云同步（M2 已实现）+ 备份导出（M3 占位） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenArchived: () -> Unit,
    syncVm: SyncViewModel = syncViewModel(),
    backupVm: BackupViewModel = backupViewModel(),
) {
    val ctx = LocalContext.current
    var notifOn by remember { mutableStateOf(AppNotifier.enabled(ctx)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { notifOn = AppNotifier.enabled(ctx) }
    var baseUrl by remember { mutableStateOf(syncVm.baseUrl()) }
    var token by remember { mutableStateOf(syncVm.token()) }
    var status by remember { mutableStateOf(syncVm.lastResult()) }
    var busy by remember { mutableStateOf(false) }

    // ---- 备份（N18）：口令 + SAF ----
    var exportDialog by remember { mutableStateOf(false) }
    var importBlob by remember { mutableStateOf<String?>(null) }
    var importPass by remember { mutableStateOf("") }
    var importMode by remember { mutableStateOf(BackupImportMode.FILL_MISSING) }
    var importError by remember { mutableStateOf<String?>(null) }
    var importConfirm by remember { mutableStateOf<ImportConfirm?>(null) }
    var importing by remember { mutableStateOf(false) }
    var passOut by remember { mutableStateOf("") }
    val exportPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val blob = passOut
        if (uri != null && blob != null) {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(blob.toByteArray()) }
            status = "备份已导出"
        }
        passOut = ""
    }
    val importPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            importBlob = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            importPass = ""
            importMode = BackupImportMode.FILL_MISSING
            importError = null
            importConfirm = null
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("设置", fontWeight = FontWeight.SemiBold) },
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle("提醒", Modifier.padding(bottom = 4.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text("到期前 7 天起每天 3 次；逾期后 30 天内每天 1 次") },
                        supportingContent = { Text("早上 / 下午 / 晚上，经 Telegram、邮件与手机通知栏送达；三处内容同源") },
                    )
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text("通知栏提醒") },
                        supportingContent = {
                            Text(
                            if (notifOn) "已开启；点击通知直达对应卡片"
                            else "系统通知已关闭，云端提醒不会出现在通知栏",
                            )
                        },
                        trailingContent = {
                            if (notifOn) {
                                Text("已开启", color = MaterialTheme.colorScheme.primary)
                            } else {
                                TextButton(onClick = {
                                    ctx.startActivity(
                                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                            putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        },
                                    )
                                }) { Text("去开启") }
                            }
                        },
                    )
                }
            }

            SectionTitle("云同步", Modifier.padding(top = 12.dp, bottom = 4.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(
                    Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (token.isBlank()) {
                        Text(
                            "尚未配置：App 收不到任何提醒",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (baseUrl.isBlank()) {
                        Text(
                            "未配置服务地址：离线功能可正常使用，但不会联网同步，也收不到云端提醒。填写自己的 Worker 地址后即可启用。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    OutlinedTextField(
                        baseUrl, { baseUrl = it },
                        label = { Text("服务地址") },
                        placeholder = { Text("https://your-worker.workers.dev") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    var showToken by remember { mutableStateOf(false) }
                    OutlinedTextField(
                        token, { token = it },
                        label = { Text("API Token") },
                        singleLine = true,
                        // 安全：默认掩码，眼睛图标切换明文
                        visualTransformation = if (showToken) androidx.compose.ui.text.input.VisualTransformation.None
                        else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showToken = !showToken }) {
                                Icon(
                                    if (showToken) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showToken) "隐藏 Token" else "显示 Token",
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { syncVm.save(baseUrl, token) },
                            modifier = Modifier.weight(1f),
                        ) { Text("保存配置") }
                        FilledTonalButton(
                            onClick = {
                                busy = true
                                syncVm.testConnection(baseUrl, token) { msg ->
                                    status = msg
                                    busy = false
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                        ) { Text("连接测试") }
                    }
                    Button(
                        onClick = {
                            busy = true
                            syncVm.syncNow(baseUrl, token) { msg ->
                                status = msg
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("立即同步") }
                    Text(
                        formatSyncStatus(status.ifBlank { "未测试" }),
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            status.contains("正常") || status.contains("完成") ->
                                io.github.wzc666.esimkeeper.ui.theme.riskColor(io.github.wzc666.esimkeeper.domain.Risk.GREEN)
                            status.startsWith("失败") || status.startsWith("错误") ->
                                MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            SectionTitle("备份", Modifier.padding(top = 12.dp, bottom = 4.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "全量数据加密为一条文本（AES-GCM），存到云盘或本地；导入时可选择只补回缺失数据，或以备份覆盖。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { exportDialog = true }, modifier = Modifier.weight(1f)) {
                            Text("导出")
                        }
                        OutlinedButton(onClick = { importPicker.launch(arrayOf("text/plain")) }, modifier = Modifier.weight(1f)) {
                            Text("导入")
                        }
                    }
                }
            }

            SectionTitle("数据", Modifier.padding(top = 12.dp, bottom = 4.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    headlineContent = { Text("已归档号码") },
                    supportingContent = { Text("销号后保留历史，可随时恢复") },
                    trailingContent = {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                        )
                    },
                    modifier = Modifier.clickable(onClick = onOpenArchived),
                )
            }
        }
    }

    // ---- 导出口令对话框 ----
    if (exportDialog) {
        var pass by remember { mutableStateOf("") }
        var passAgain by remember { mutableStateOf("") }
        var exporting by remember { mutableStateOf(false) }
        val mismatch = passAgain.isNotEmpty() && passAgain != pass
        AlertDialog(
            onDismissRequest = { if (!exporting) exportDialog = false },
            title = { Text("设置备份口令") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        pass, { pass = it },
                        label = { Text("口令（至少 ${BackupCodec.MIN_PASSPHRASE_LENGTH} 位）") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        passAgain, { passAgain = it },
                        label = { Text("再次输入口令") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = mismatch,
                    )
                    Text(
                        if (mismatch) "两次输入的口令不一致" else "口令不会保存，忘记后备份无法恢复。",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (mismatch) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !exporting && pass.length >= BackupCodec.MIN_PASSPHRASE_LENGTH && pass == passAgain,
                    onClick = {
                        exporting = true
                        backupVm.export(pass) { blob ->
                            if (blob != null) {
                                passOut = blob
                                exportPicker.launch("esim-backup-${DateFormat.format("yyyyMMdd", System.currentTimeMillis())}.txt")
                            } else {
                                status = "备份失败"
                            }
                            exportDialog = false
                        }
                    },
                ) { Text(if (exporting) "加密中…" else "导出") }
            },
            dismissButton = {
                TextButton(enabled = !exporting, onClick = { exportDialog = false }) { Text("取消") }
            },
        )
    }

    // ---- 导入：口令 + 模式选择 ----
    importBlob?.let { blob ->
        val syncConfigured = backupVm.isSyncConfigured()
        AlertDialog(
            onDismissRequest = { if (!importing) { importBlob = null; importPass = ""; importError = null } },
            title = { Text("导入备份") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
                        RadioButton(
                            selected = importMode == BackupImportMode.FILL_MISSING,
                            onClick = { importMode = BackupImportMode.FILL_MISSING; importError = null },
                        )
                        Column(Modifier.padding(start = 4.dp)) {
                            Text("只补回缺失的数据", fontWeight = FontWeight.Medium)
                            Text(
                                "只插入本机与云端都不存在的记录；本机已有（含已删除/已撤销）一律不动、不会复活。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
                        RadioButton(
                            selected = importMode == BackupImportMode.OVERWRITE,
                            onClick = { importMode = BackupImportMode.OVERWRITE; importError = null },
                        )
                        Column(Modifier.padding(start = 4.dp)) {
                            Text(
                                if (syncConfigured) "以备份覆盖云端" else "以备份覆盖",
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                if (syncConfigured) {
                                    "用备份替换本机数据；备份里没有的本机/云端记录会写成删除标记，其他设备同步后也会受影响。"
                                } else {
                                    "用备份替换本机数据；备份里没有的本机记录会写成删除标记。未配置云同步，只影响本机。"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    OutlinedTextField(
                        importPass, { importPass = it; importError = null },
                        label = { Text("备份口令") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                    importError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = importPass.length >= 6 && !importing,
                    onClick = {
                        importing = true
                        importError = null
                        backupVm.preview(blob, importPass, importMode) { preview, err ->
                            importing = false
                            if (preview != null) {
                                importConfirm = ImportConfirm(blob, importPass, importMode, preview, syncConfigured)
                                importBlob = null
                            } else {
                                importError = err ?: "导入失败"
                            }
                        }
                    },
                ) { Text(if (importing) "解析中…" else "下一步") }
            },
            dismissButton = {
                TextButton(
                    enabled = !importing,
                    onClick = { importBlob = null; importPass = ""; importError = null },
                ) { Text("取消") }
            },
        )
    }

    // ---- 导入二次确认 ----
    importConfirm?.let { c ->
        val fill = c.mode == BackupImportMode.FILL_MISSING
        AlertDialog(
            onDismissRequest = { if (!importing) { importConfirm = null; importPass = "" } },
            title = { Text(if (fill) "确认补回" else "确认覆盖") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (fill) {
                        Text("将补回 ${c.preview.writeCount} 条缺失记录；本机已有数据（含已删除/已撤销）不会改动。")
                    } else {
                        Text("将覆盖 ${c.preview.writeCount} 条，删除 ${c.preview.deleteCount} 条（写成删除标记）。")
                    }
                    Text(
                        if (c.syncConfigured) {
                            "完成后立即同步到云端；其他设备同步后也会受影响。"
                        } else {
                            "未配置云同步，本次导入只影响本机。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (importError != null) {
                        Text(
                            importError ?: "",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !importing,
                    onClick = {
                        importing = true
                        importError = null
                        val mode = c.mode
                        backupVm.import(c.blob, c.pass, mode) { result, err ->
                            importing = false
                            if (result != null) {
                                importConfirm = null
                                importPass = ""
                                status = if (mode == BackupImportMode.FILL_MISSING) {
                                    "已补回 ${result.written} 条记录"
                                } else {
                                    "已导入：覆盖 ${result.written} 条，删除 ${result.deleted} 条"
                                }
                            } else {
                                importError = err ?: "导入失败，已回滚"
                            }
                        }
                    },
                ) { Text(if (importing) "导入中…" else "确认导入") }
            },
            dismissButton = {
                TextButton(
                    enabled = !importing,
                    onClick = { importConfirm = null; importPass = ""; importError = null },
                ) { Text("取消") }
            },
        )
    }
}

private data class ImportConfirm(
    val blob: String,
    val pass: String,
    val mode: BackupImportMode,
    val preview: BackupImportPreview,
    val syncConfigured: Boolean,
)

private val SYNC_ISO = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?Z""")

/** 云端 serverTime 是 ISO UTC；界面只显示本地时间，避免暴露原始时间戳。 */
private fun formatSyncStatus(raw: String): String {
    if (raw.isBlank()) return raw
    return SYNC_ISO.replace(raw) { m ->
        runCatching {
            val local = Instant.parse(m.value).toLocalDateTime(TimeZone.currentSystemDefault())
            val clock = "${pad2(local.hour)}:${pad2(local.minute)}"
            val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
            if (local.date == today) "今天 $clock"
            else "${pad2(local.monthNumber)}-${pad2(local.dayOfMonth)} $clock"
        }.getOrDefault(m.value)
    }
}

private fun pad2(n: Int): String = n.toString().padStart(2, '0')
