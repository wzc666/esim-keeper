package io.github.wzc666.esimkeeper.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.wzc666.esimkeeper.data.sync.SyncConfig
import io.github.wzc666.esimkeeper.data.sync.SyncPrefs
import io.github.wzc666.esimkeeper.data.sync.SyncRepository
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val prefs: SyncPrefs,
) : ViewModel() {
    fun baseUrl(): String = prefs.config().baseUrl
    fun token(): String = prefs.config().token
    fun lastResult(): String = prefs.lastResult

    fun save(baseUrl: String, token: String) {
        prefs.save(baseUrl, token)
    }
}

@HiltViewModel
class SyncViewModel @Inject constructor(
    private val repo: SyncRepository,
    private val prefs: SyncPrefs,
) : ViewModel() {

    fun baseUrl(): String = prefs.config().baseUrl
    fun token(): String = prefs.config().token
    fun lastResult(): String = prefs.lastResult

    fun save(baseUrl: String, token: String) {
        prefs.save(baseUrl, token)
    }

    fun testConnection(baseUrl: String, token: String, onDone: (String) -> Unit) {
        val cfg = SyncConfig(baseUrl.trim(), token.trim())
        cfg.problem?.let { onDone(it.message); return }
        save(baseUrl, token)
        viewModelScope.launch {
            val msg = try {
                repo.testConnection()
            } catch (e: Exception) {
                io.github.wzc666.esimkeeper.data.sync.SyncRepository.connectionErrorMessage(e)
            }
            onDone(msg)
        }
    }

    fun syncNow(baseUrl: String, token: String, onDone: (String) -> Unit) {
        val cfg = SyncConfig(baseUrl.trim(), token.trim())
        cfg.problem?.let { onDone(it.message); return }
        save(baseUrl, token)
        viewModelScope.launch {
            val msg = try {
                val r = repo.sync()
                "同步完成：上行 ${r.pushed} · 落库 ${r.applied}"
            } catch (e: Exception) {
                io.github.wzc666.esimkeeper.data.sync.SyncRepository.syncErrorMessage(e)
            }
            onDone(msg)
        }
    }
}
