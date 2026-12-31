package io.github.wzc666.esimkeeper.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.github.wzc666.esimkeeper.AppContainer
import io.github.wzc666.esimkeeper.data.DeviceSim
import io.github.wzc666.esimkeeper.domain.ExpensePeriod
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import io.github.wzc666.esimkeeper.platform.PlatformBackHandler
import io.github.wzc666.esimkeeper.platform.PlatformUi
import io.github.wzc666.esimkeeper.ui.archive.ArchivedScreen
import io.github.wzc666.esimkeeper.ui.brand.BrandSplash
import io.github.wzc666.esimkeeper.ui.dashboard.DashboardScreen
import io.github.wzc666.esimkeeper.ui.detail.DetailScreen
import io.github.wzc666.esimkeeper.ui.entry.EntryPrefill
import io.github.wzc666.esimkeeper.ui.entry.EntryScreen
import io.github.wzc666.esimkeeper.ui.entry.EntryStateCodec
import io.github.wzc666.esimkeeper.ui.expenses.ExpensesScreen
import io.github.wzc666.esimkeeper.ui.settings.SettingsScreen
import io.github.wzc666.esimkeeper.ui.simstatus.SimStatusScreen
import io.github.wzc666.esimkeeper.ui.theme.EsimTheme

/** 轻量状态导航 */
internal sealed interface Screen {
    data object Dashboard : Screen
    data class Entry(val prefill: EntryPrefill?) : Screen
    data object Settings : Screen
    data object Archived : Screen
    data class Detail(val cardId: String) : Screen
    data object SimStatus : Screen
    data class Expenses(
        val cardId: String?,
        val startAdd: Boolean,
        val returnToDetail: Boolean,
        val period: ExpensePeriod,
    ) : Screen
}

@Composable
fun EsimAppRoot(
    container: AppContainer,
    platformUi: PlatformUi,
    deepLinkCardId: String?,
    onDeepLinkConsumed: () -> Unit,
    onFirstCardSaved: () -> Unit,
) {
    CompositionLocalProvider(
        LocalAppContainer provides container,
        LocalPlatformUi provides platformUi,
    ) {
        EsimTheme {
            Surface(modifier = Modifier.fillMaxSize()) {
                AppNavigation(
                    deepLinkCardId = deepLinkCardId,
                    onDeepLinkConsumed = onDeepLinkConsumed,
                    onFirstCardSaved = onFirstCardSaved,
                )
            }
        }
    }
}

@Composable
private fun AppNavigation(
    deepLinkCardId: String?,
    onDeepLinkConsumed: () -> Unit,
    onFirstCardSaved: () -> Unit,
) {
    var screen by rememberSaveable(stateSaver = ScreenSaver) { mutableStateOf<Screen>(Screen.Dashboard) }
    // 仅首次进入播放品牌首屏；旋转/返回不重播
    var showBrandSplash by rememberSaveable { mutableStateOf(true) }

    // 通知栏点击直达卡详情；有深链时跳过品牌首屏
    LaunchedEffect(deepLinkCardId) {
        if (deepLinkCardId != null) {
            screen = Screen.Detail(deepLinkCardId)
            showBrandSplash = false
            onDeepLinkConsumed()
        }
    }

    // 手势/按钮返回：归档页回设置，费用页回来源详情，其余回看板
    fun goBack() {
        screen = when (val current = screen) {
            is Screen.Archived -> Screen.Settings
            is Screen.Expenses ->
                if (current.returnToDetail && current.cardId != null) Screen.Detail(current.cardId)
                else Screen.Dashboard
            else -> Screen.Dashboard
        }
    }

    PlatformBackHandler(enabled = screen !is Screen.Dashboard) { goBack() }

    Box(modifier = Modifier.fillMaxSize()) {
        when (val s = screen) {
            Screen.Dashboard -> DashboardScreen(
                onOpenCard = { screen = Screen.Detail(it) },
                onAdd = { screen = Screen.Entry(null) },
                onOpenSim = { screen = Screen.SimStatus },
                onOpenSettings = { screen = Screen.Settings },
                onOpenExpenses = {
                    screen = Screen.Expenses(null, false, false, ExpensePeriod.THIS_MONTH)
                },
            )

            is Screen.Entry -> EntryScreen(
                onDone = {
                    screen = Screen.Dashboard
                    onFirstCardSaved()
                },
                onBack = { screen = Screen.Dashboard },
                prefill = s.prefill,
            )

            Screen.Settings -> SettingsScreen(
                onBack = { screen = Screen.Dashboard },
                onOpenArchived = { screen = Screen.Archived },
            )

            Screen.Archived -> ArchivedScreen(onBack = { screen = Screen.Settings })

            is Screen.Detail -> DetailScreen(
                cardId = s.cardId,
                onBack = { screen = Screen.Dashboard },
                onArchived = { screen = Screen.Dashboard },
                onOpenExpenses = { cardId, add, period ->
                    screen = Screen.Expenses(cardId, add, true, period)
                },
            )

            is Screen.Expenses -> ExpensesScreen(
                initialCardId = s.cardId,
                initialPeriod = s.period,
                startAdd = s.startAdd,
                onBack = { goBack() },
            )

            Screen.SimStatus -> SimStatusScreen(
                onBack = { screen = Screen.Dashboard },
                onQuickAdd = { sim: DeviceSim ->
                    screen = Screen.Entry(simToPrefill(sim))
                },
            )
        }

        if (showBrandSplash) {
            BrandSplash(onFinished = { showBrandSplash = false })
        }
    }
}

/** SIM 实况一键建档预填：带出运营商名与地区，保存后回写关联 */
private fun simToPrefill(sim: DeviceSim): EntryPrefill = EntryPrefill(
    carrier = sim.carrierName,
    regionIso = sim.countryIso?.let { RegionTable.byIso(it)?.iso },
    subscriptionId = sim.subscriptionId,
    slot = sim.slot,
    carrierName = sim.carrierName ?: "未命名卡",
)

/** 保存当前页面：系统文件选择器期间 Activity 重建后仍回到设置页并展示导入/导出结果。 */
internal val ScreenSaver = Saver<Screen, String>(
    save = { encodeScreen(it) },
    restore = { decodeScreen(it) },
)

internal fun encodeScreen(screen: Screen): String = when (screen) {
    Screen.Dashboard -> "dashboard"
    Screen.Settings -> "settings"
    Screen.Archived -> "archived"
    Screen.SimStatus -> "sim"
    is Screen.Entry -> screen.prefill?.let { "entry\u001f" + EntryStateCodec.encodePrefill(it) } ?: "entry"
    is Screen.Detail -> "detail\u001f${screen.cardId}"
    is Screen.Expenses -> listOf(
        "expenses",
        screen.cardId.orEmpty(),
        screen.startAdd.toString(),
        screen.returnToDetail.toString(),
        screen.period.name,
    ).joinToString("\u001f")
}

internal fun decodeScreen(raw: String): Screen {
    val parts = raw.split('\u001f')
    return when (parts.firstOrNull()) {
        "settings" -> Screen.Settings
        "archived" -> Screen.Archived
        "sim" -> Screen.SimStatus
        "entry" -> parts.getOrNull(1)
            ?.let { EntryStateCodec.decodePrefill(it) }
            ?.let { Screen.Entry(it) }
            ?: Screen.Entry(null)
        "detail" -> parts.getOrNull(1)?.takeIf { it.isNotEmpty() }
            ?.let { Screen.Detail(it) } ?: Screen.Dashboard
        "expenses" -> decodeExpenses(parts)
        else -> Screen.Dashboard
    }
}

private fun decodeExpenses(parts: List<String>): Screen {
    if (parts.size != 5) return Screen.Dashboard
    val startAdd = parts[2].toBooleanStrictOrNull() ?: return Screen.Dashboard
    val returnToDetail = parts[3].toBooleanStrictOrNull() ?: return Screen.Dashboard
    val period = runCatching { ExpensePeriod.valueOf(parts[4]) }.getOrNull() ?: return Screen.Dashboard
    return Screen.Expenses(
        cardId = parts[1].takeIf { it.isNotEmpty() },
        startAdd = startAdd,
        returnToDetail = returnToDetail,
        period = period,
    )
}
