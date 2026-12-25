package io.github.wzc666.esimkeeper

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.messaging.FirebaseMessaging
import io.github.wzc666.esimkeeper.data.DeviceSim
import io.github.wzc666.esimkeeper.data.notify.AppNotificationWorker
import io.github.wzc666.esimkeeper.data.notify.AppNotifier
import io.github.wzc666.esimkeeper.data.notify.PushAvailability
import io.github.wzc666.esimkeeper.data.notify.PushTokenWorker
import dagger.hilt.android.AndroidEntryPoint
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import io.github.wzc666.esimkeeper.domain.ExpensePeriod
import io.github.wzc666.esimkeeper.ui.archive.ArchivedScreen
import io.github.wzc666.esimkeeper.ui.brand.BrandSplash
import io.github.wzc666.esimkeeper.ui.dashboard.DashboardScreen
import io.github.wzc666.esimkeeper.ui.detail.DetailScreen
import io.github.wzc666.esimkeeper.ui.entry.EntryPrefill
import io.github.wzc666.esimkeeper.ui.entry.EntryScreen
import io.github.wzc666.esimkeeper.ui.expenses.ExpensesScreen
import io.github.wzc666.esimkeeper.ui.settings.SettingsScreen
import io.github.wzc666.esimkeeper.ui.simstatus.SimStatusScreen
import io.github.wzc666.esimkeeper.ui.theme.EsimTheme
import io.github.wzc666.esimkeeper.domain.parser.RegionTable

/** 轻量状态导航 */
private sealed interface Screen {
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

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** 通知点击直达卡详情；消费后清空，旋转/返回不重复跳转 */
    private val deepLinkCardId = mutableStateOf<String?>(null)

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    @Inject
    lateinit var notifier: AppNotifier

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkCardId.value = consumeCardId(intent)
        scheduleNotificationPolling()
        registerPushToken()
        // edge-to-edge，状态栏与 TopAppBar 同底色
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        setContent {
            EsimTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(
                        deepLinkCardId = deepLinkCardId.value,
                        onDeepLinkConsumed = { deepLinkCardId.value = null },
                        onFirstCardSaved = { requestNotificationPermissionOnce() },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkCardId.value = consumeCardId(intent)
    }

    private fun consumeCardId(intent: Intent?): String? =
        intent?.getStringExtra(AppNotifier.EXTRA_CARD_ID)?.also {
            intent.removeExtra(AppNotifier.EXTRA_CARD_ID)
        }

    /** Android 13+ 运行时权限：只主动问一次，之后交给设置页 */
    private fun requestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < 33) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) return
        val prefs = getSharedPreferences("notify", MODE_PRIVATE)
        if (prefs.getBoolean("asked", false)) return
        prefs.edit().putBoolean("asked", true).apply()
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** 周期轮询云端通知 feed；KEEP 保证多次启动/旋转不重复登记 */
    private fun scheduleNotificationPolling() {
        notifier.ensureChannel()
        val request = PeriodicWorkRequestBuilder<AppNotificationWorker>(
            AppNotificationWorker.INTERVAL_MINUTES,
            TimeUnit.MINUTES,
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            AppNotificationWorker.UNIQUE_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    /**
     * FCM token 每次启动都上报（onNewToken 只在变更时触发）。
     * 未打包 google-services.json / 无 GMS / 未联网：安全跳过，轮询兜底。
     */
    private fun registerPushToken() {
        if (!PushAvailability.isAvailable(this)) return
        runCatching {
            FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token -> PushTokenWorker.enqueue(this, token) }
                .addOnFailureListener { /* 轮询兜底 */ }
        }
    }
}

@Composable
private fun AppNavigation(
    deepLinkCardId: String?,
    onDeepLinkConsumed: () -> Unit,
    onFirstCardSaved: () -> Unit,
) {
    var screen by remember { mutableStateOf<Screen>(Screen.Dashboard) }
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

    BackHandler(enabled = screen !is Screen.Dashboard) { goBack() }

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
