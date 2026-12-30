package io.github.wzc666.esimkeeper.data

import io.github.wzc666.esimkeeper.data.sync.KeyValueStore
import io.github.wzc666.esimkeeper.platform.randomUuid

/** 设备标识（安装期随机，存 SharedPreferences）——sim_links.deviceId 用 */
class DeviceIdProvider(
    private val store: KeyValueStore,
    private val newId: () -> String = { randomUuid() },
) {
    val id: String by lazy {
        store.getString("id") ?: newId().also { store.putString("id", it) }
    }
}
