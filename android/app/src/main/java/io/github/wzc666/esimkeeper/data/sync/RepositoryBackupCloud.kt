package io.github.wzc666.esimkeeper.data.sync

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
