package io.github.wzc666.esimkeeper.data.sync

import android.content.Context
import android.content.SharedPreferences

class AndroidKeyValueStore(
    private val prefs: SharedPreferences,
) : KeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun getLong(key: String, default: Long): Long = prefs.getLong(key, default)

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun putStringCommitted(key: String, value: String): Boolean =
        prefs.edit().putString(key, value).commit()

    override fun putLong(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }
}

/** Android 侧构造器：保持 SharedPreferences 文件名与键不变。 */
fun SyncPrefs(context: Context): SyncPrefs = SyncPrefs(
    AndroidKeyValueStore(context.getSharedPreferences(SyncPrefs.FILE, Context.MODE_PRIVATE)),
    AndroidKeyValueStore(context.getSharedPreferences(SyncPrefs.SECRET_FILE, Context.MODE_PRIVATE)),
)
