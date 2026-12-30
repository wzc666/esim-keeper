package io.github.wzc666.esimkeeper.ui.simstatus

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.wzc666.esimkeeper.ui.simStatusViewModel
import io.github.wzc666.esimkeeper.ui.common.SystemSettings

/**
 * SIM 实况页：只显示当前启用中的卡（未启用 profile 无特权读不到）。
 * 与档案对照：已关联显示卡名，未关联提示去录入。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimStatusScreen(
    onBack: () -> Unit,
    onQuickAdd: (io.github.wzc666.esimkeeper.data.DeviceSim) -> Unit,
    vm: SimStatusViewModel = simStatusViewModel(),
) {
    val ui by vm.ui.collectAsState()
    val ctx = LocalContext.current

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { vm.refresh() }

    LaunchedEffect(Unit) { vm.refresh() }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = { Text("SIM 实况") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        val state = ui
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state == null) {
                Text("读取中…")
            } else if (state.noPermission) {
                Text(
                    "需要「电话」权限读取当前启用的 SIM 列表。未启用的 eSIM 系统不对普通应用开放，请在档案库中手动管理。",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = {
                    permLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                }) { Text("授权读取 SIM 实况") }
            } else {
                Text(
                    "当前启用 ${state.rows.size} 张卡。未在此列出的卡（未启用/未安装）在看板档案库中管理。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            state?.let { s ->
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(s.rows, key = { it.subscriptionId }) { row ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    row.sim.carrierName ?: "未知运营商",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    "卡槽 ${row.slot + 1}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    if (row.linkedCardName != null) "已关联档案：${row.linkedCardName}"
                                    else "未关联档案",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (row.linkedCardName != null) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (row.linkedCardName == null) {
                                    androidx.compose.material3.OutlinedButton(
                                        onClick = { onQuickAdd(row.sim) },
                                        modifier = Modifier.padding(top = 8.dp),
                                    ) { Text("一键建档") }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(onClick = {
                SystemSettings.openSimManagement(ctx)
            }, modifier = Modifier.fillMaxWidth()) {
                Text("跳转系统 SIM 设置（启用/停用、切换）")
            }
        }
    }
}
