package io.github.wzc666.esimkeeper.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 设备标识（安装期随机，存 SharedPreferences）——sim_links.deviceId 用 */
@Singleton
class DeviceIdProvider @Inject constructor(
    @ApplicationContext private val ctx: Context,
) {
    val id: String by lazy {
        val prefs = ctx.getSharedPreferences("device", Context.MODE_PRIVATE)
        prefs.getString("id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("id", it).apply()
        }
    }
}
