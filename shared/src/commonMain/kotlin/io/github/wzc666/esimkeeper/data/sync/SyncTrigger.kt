package io.github.wzc666.esimkeeper.data.sync

/** 本地写入后触发一次上行同步的可替换抽象（测试用 fake）。 */
fun interface SyncTrigger {
    fun requestSync()
}

object NoopSyncTrigger : SyncTrigger {
    override fun requestSync() = Unit
}

/** 触发失败绝不能影响本地写入结果。 */
fun SyncTrigger.requestSyncSafely() {
    runCatching { requestSync() }
}

/** WorkManager 唯一任务触发器：未配置 Token/地址时静默跳过。 */
class WorkManagerSyncTrigger(
    private val configProvider: () -> SyncConfig,
    private val enqueue: () -> Unit,
) : SyncTrigger {
    override fun requestSync() {
        if (!configProvider().ready) return
        enqueue()
    }
}
