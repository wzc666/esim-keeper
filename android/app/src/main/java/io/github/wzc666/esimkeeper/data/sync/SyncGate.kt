package io.github.wzc666.esimkeeper.data.sync

import kotlinx.coroutines.CancellationException

/** 详情页深链等待同步的可替换抽象（测试用 fake）。 */
interface SyncGate {
    /** 是否已配置云端同步 */
    fun configured(): Boolean

    /** 立即同步一次；成功（已落库）返回 true */
    suspend fun syncNow(): Boolean
}

class RepositorySyncGate(
    private val prefs: SyncPrefs,
    private val sync: SyncRepository,
) : SyncGate {
    override fun configured(): Boolean = prefs.config().ready

    override suspend fun syncNow(): Boolean = try {
        sync.sync()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }
}
