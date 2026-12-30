package io.github.wzc666.esimkeeper

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.messaging.FirebaseMessaging
import io.github.wzc666.esimkeeper.data.notify.AppNotificationWorker
import io.github.wzc666.esimkeeper.data.notify.AppNotifier
import io.github.wzc666.esimkeeper.data.notify.PushAvailability
import io.github.wzc666.esimkeeper.data.notify.PushTokenWorker
import io.github.wzc666.esimkeeper.platform.AndroidFileTransfer
import io.github.wzc666.esimkeeper.platform.FilePickOutcome
import io.github.wzc666.esimkeeper.platform.FileSaveOutcome
import io.github.wzc666.esimkeeper.platform.PlatformUi
import io.github.wzc666.esimkeeper.ui.EsimAppRoot
import io.github.wzc666.esimkeeper.ui.common.SystemSettings
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    /** 通知点击直达卡详情；消费后清空，旋转/返回不重复跳转 */
    private val deepLinkCardId = mutableStateOf<String?>(null)

    private var pendingPhonePermission: ((Boolean) -> Unit)? = null

    private val fileTransfer: AndroidFileTransfer
        get() = (application as EsimApp).graph.fileTransfer

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    private val phonePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val callback = pendingPhonePermission
            pendingPhonePermission = null
            callback?.invoke(granted)
        }

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            fileTransfer.completeExport(uri)
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            fileTransfer.completeImport(uri)
        }

    private val platformUi = object : PlatformUi {
        override fun isDebugBuild(): Boolean =
            (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        override fun isNotificationEnabled(): Boolean = AppNotifier.enabled(this@MainActivity)

        override fun openNotificationSettings() {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }

        override fun openMobileNetwork(subscriptionId: Int?) {
            SystemSettings.openMobileNetwork(this@MainActivity, subscriptionId)
        }

        override fun openSimManagement() {
            SystemSettings.openSimManagement(this@MainActivity)
        }

        override fun dial(ussd: String) {
            startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(ussd)}")))
        }

        override fun sendSms(number: String) {
            startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
        }

        override fun requestPhonePermission(onResult: (Boolean) -> Unit) {
            pendingPhonePermission = onResult
            phonePermission.launch(Manifest.permission.READ_PHONE_STATE)
        }

        override fun exportTextFile(suggestedName: String, content: String) {
            fileTransfer.beginExport(content)
            exportLauncher.launch(suggestedName)
        }

        override fun pickTextFile() {
            importLauncher.launch(arrayOf("text/plain"))
        }

        override val fileSaveOutcome: FileSaveOutcome?
            get() = fileTransfer.saveOutcome

        override val filePickOutcome: FilePickOutcome?
            get() = fileTransfer.pickOutcome

        override fun clearFileSaveOutcome() {
            fileTransfer.clearSaveOutcome()
        }

        override fun clearFilePickOutcome() {
            fileTransfer.clearPickOutcome()
        }
    }

    private val notifier: AppNotifier
        get() = (application as EsimApp).graph.notifier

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
        val graph = (application as EsimApp).graph
        setContent {
            EsimAppRoot(
                container = graph.container,
                platformUi = platformUi,
                deepLinkCardId = deepLinkCardId.value,
                onDeepLinkConsumed = { deepLinkCardId.value = null },
                onFirstCardSaved = { requestNotificationPermissionOnce() },
            )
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
