package io.github.wzc666.esimkeeper.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.telephony.SubscriptionManager

/**
 * 系统设置跳转的唯一入口。
 *
 * 厂商 ROM 对 Settings 隐式 action 的映射不一致（有的落到运营商选择页、有的直接不存在），
 * 因此按精度从高到低逐个尝试；全部失败时退回设置首页，绝不让点击无反应或崩溃。
 * 双卡设备必须带 [Settings.EXTRA_SUB_ID]，否则系统会打开默认卡的页面——正是「跳错页」的根因。
 */
object SystemSettings {

    /** AOSP 单卡「移动网络」页：移动数据、数据漫游、首选网络类型 */
    private const val MOBILE_NETWORK_ACTIVITY =
        "com.android.settings.network.telephony.MobileNetworkActivity"

    /** AOSP SIM 管理页：启用/停用 SIM、切换默认数据卡 */
    private const val SIM_MANAGEMENT_ACTION = "com.android.settings.sim.SIM_SUB_INFO_SETTINGS"

    /** 单卡移动网络设置。subscriptionId 非空时精确到该卡，避免双卡进错页。 */
    fun openMobileNetwork(context: Context, subscriptionId: Int?) {
        val subId = installedSubscriptionId(context, subscriptionId)
        val candidates = buildList {
            if (subId != null) {
                add(
                    Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
                        .putExtra(Settings.EXTRA_SUB_ID, subId),
                )
                add(
                    Intent()
                        .setClassName("com.android.settings", MOBILE_NETWORK_ACTIVITY)
                        .putExtra(Settings.EXTRA_SUB_ID, subId),
                )
            }
            add(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
            add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        }
        launchFirst(context, candidates)
    }

    /** 系统 SIM 管理（启用/停用、切换默认数据卡）。 */
    fun openSimManagement(context: Context) {
        launchFirst(
            context,
            listOf(
                Intent(SIM_MANAGEMENT_ACTION),
                Intent(Settings.ACTION_WIRELESS_SETTINGS),
            ),
        )
    }

    /**
     * 只给系统传当前仍安装的 subscriptionId（含未启用的 eSIM profile）。
     * 档案与设备关联可能过期：传已移除的 subId 时系统会静默不打开任何页面，
     * 因此查不到就退回默认卡页面。无权限/读取失败同样退回默认。
     */
    private fun installedSubscriptionId(context: Context, id: Int?): Int? {
        if (id == null || id < 0) return null
        val installed = runCatching {
            val manager = context.getSystemService(SubscriptionManager::class.java)
                ?: return null
            // 34+ 能拿到未启用的 eSIM profile；更早版本只认启用中的卡
            val subs = if (Build.VERSION.SDK_INT >= 34) {
                manager.allSubscriptionInfoList
            } else {
                manager.activeSubscriptionInfoList
            }
            subs?.any { it.subscriptionId == id } == true
        }.getOrDefault(false)
        return id.takeIf { installed }
    }

    private fun launchFirst(context: Context, candidates: List<Intent>) {
        // Activity 上下文保留正常返回栈；Application 上下文必须 NEW_TASK 才能启动页面
        val newTask = context !is android.app.Activity
        for (intent in candidates) {
            try {
                if (newTask) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // 该 ROM 没有此页面，试下一个
            } catch (_: SecurityException) {
                // 页面存在但未导出/无权限，试下一个
            }
        }
        runCatching {
            val fallback = Intent(Settings.ACTION_SETTINGS)
            if (newTask) fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(fallback)
        }
    }
}
