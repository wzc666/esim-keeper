package io.github.wzc666.esimkeeper.data.sync

/** 平台键值存储抽象；Android 侧对应 SharedPreferences（文件名与键保持不变）。 */
interface KeyValueStore {
    fun getString(key: String): String?
    fun getLong(key: String, default: Long): Long
    fun getBoolean(key: String, default: Boolean): Boolean
    fun contains(key: String): Boolean
    fun putString(key: String, value: String)
    fun putStringCommitted(key: String, value: String): Boolean
    fun putLong(key: String, value: Long)
    fun putBoolean(key: String, value: Boolean)
    fun remove(key: String)
}
