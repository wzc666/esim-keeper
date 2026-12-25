package io.github.wzc666.esimkeeper.data.sync

/** 备份导入对云端同步的抽象（测试用 fake）。 */
interface BackupCloud {
    fun configured(): Boolean

    /** 在同步互斥锁内拉取云端记录并执行 [block]；拉取失败抛 [BackupCloudPullException] */
    suspend fun <T> withCloudRecords(block: suspend (List<Pair<String, Any>>) -> T): T

    /** 导入完成后触发一次上行同步（失败不影响本地结果） */
    fun requestSync()
}

class BackupCloudPullException(cause: Throwable) : Exception("cloud pull failed", cause)

/** 真实实现：备份导入前拉取云端（持同步互斥锁），完成后触发上行。 */
class RepositoryBackupCloud(
    private val prefs: SyncPrefs,
    private val sync: SyncRepository,
    private val trigger: SyncTrigger,
) : BackupCloud {
    override fun configured(): Boolean = prefs.config().ready

    override suspend fun <T> withCloudRecords(block: suspend (List<Pair<String, Any>>) -> T): T =
        sync.withLockedRemote(block)

    override fun requestSync() = trigger.requestSyncSafely()
}
