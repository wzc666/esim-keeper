package io.github.wzc666.esimkeeper.platform

/**
 * 平台能力接口：安卓侧由 Activity/WorkManager/FCM/SIM/通知实现，iOS/Web 各自实现。
 * 文件选择结果由平台保存为可观察状态，Activity 重建后界面仍能收到结果并提示。
 */
interface PlatformUi {
    fun isDebugBuild(): Boolean
    fun isNotificationEnabled(): Boolean
    fun openNotificationSettings()
    fun openMobileNetwork(subscriptionId: Int?)
    fun openSimManagement()
    fun dial(ussd: String)
    fun sendSms(number: String)
    fun requestPhonePermission(onResult: (Boolean) -> Unit)
    fun exportTextFile(suggestedName: String, content: String)
    fun pickTextFile()
    val fileSaveOutcome: FileSaveOutcome?
    val filePickOutcome: FilePickOutcome?
    fun clearFileSaveOutcome()
    fun clearFilePickOutcome()
}
