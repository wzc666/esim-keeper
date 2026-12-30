package io.github.wzc666.esimkeeper

import android.content.Context
import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.CheckinRepository
import io.github.wzc666.esimkeeper.data.DeviceIdProvider
import io.github.wzc666.esimkeeper.data.DeviceSimReader
import io.github.wzc666.esimkeeper.data.ExpenseRepository
import io.github.wzc666.esimkeeper.data.RoomCardRepository
import io.github.wzc666.esimkeeper.data.RoomCheckinRepository
import io.github.wzc666.esimkeeper.data.RoomExpenseRepository
import io.github.wzc666.esimkeeper.data.SubscriptionSimReader
import io.github.wzc666.esimkeeper.data.backup.BackupRepository
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.createEsimDatabase
import io.github.wzc666.esimkeeper.data.notify.AppNotifier
import io.github.wzc666.esimkeeper.data.notify.NotificationChecker
import io.github.wzc666.esimkeeper.data.notify.PushTokenRegistrar
import io.github.wzc666.esimkeeper.data.sync.BackupCloud
import io.github.wzc666.esimkeeper.data.sync.RepositoryBackupCloud
import io.github.wzc666.esimkeeper.data.sync.RepositorySyncGate
import io.github.wzc666.esimkeeper.data.sync.SyncClient
import io.github.wzc666.esimkeeper.data.sync.createPlatformHttpClient
import io.github.wzc666.esimkeeper.data.sync.SyncGate
import io.github.wzc666.esimkeeper.data.sync.SyncPrefs
import io.github.wzc666.esimkeeper.data.sync.SyncRepository
import io.github.wzc666.esimkeeper.data.sync.SyncTrigger
import io.github.wzc666.esimkeeper.data.sync.SyncUploadWorker
import io.github.wzc666.esimkeeper.data.sync.WorkManagerSyncTrigger

/** 手动组装依赖；取代 Hilt 注解处理，保持多模块可迁移。 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val db: EsimDatabase = createEsimDatabase(appContext)

    val prefs = SyncPrefs(appContext)
    val deviceIds = DeviceIdProvider(appContext)
    val syncClient = SyncClient(configProvider = { prefs.config() }, http = createPlatformHttpClient())
    val syncTrigger: SyncTrigger = WorkManagerSyncTrigger(
        configProvider = { prefs.config() },
        enqueue = { SyncUploadWorker.enqueue(appContext) },
    )
    val syncRepository = SyncRepository(db, syncClient, prefs, deviceIds)
    val backupCloud: BackupCloud = RepositoryBackupCloud(prefs, syncRepository, syncTrigger)
    val backupRepository = BackupRepository(db, backupCloud)
    val cardRepository: CardRepository = RoomCardRepository(db, deviceIds, syncTrigger)
    val checkinRepository: CheckinRepository = RoomCheckinRepository(db, syncTrigger)
    val expenseRepository: ExpenseRepository = RoomExpenseRepository(db, syncTrigger)
    val simReader: DeviceSimReader = SubscriptionSimReader(appContext)
    val syncGate: SyncGate = RepositorySyncGate(prefs, syncRepository)
    val notifier = AppNotifier(appContext)
    val notificationChecker = NotificationChecker(appContext, syncRepository, syncClient, prefs, notifier)
    val pushTokenRegistrar = PushTokenRegistrar(syncClient, prefs, deviceIds)
}
