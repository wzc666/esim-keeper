package io.github.wzc666.esimkeeper

import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.CheckinRepository
import io.github.wzc666.esimkeeper.data.DeviceSimReader
import io.github.wzc666.esimkeeper.data.ExpenseRepository
import io.github.wzc666.esimkeeper.data.backup.BackupRepository
import io.github.wzc666.esimkeeper.data.sync.SyncGate
import io.github.wzc666.esimkeeper.data.sync.SyncPrefs
import io.github.wzc666.esimkeeper.data.sync.SyncRepository

/** 跨端共享依赖容器（替代 Hilt，iOS/Web 各自组装）。 */
class AppContainer(
    val cardRepository: CardRepository,
    val checkinRepository: CheckinRepository,
    val expenseRepository: ExpenseRepository,
    val simReader: DeviceSimReader,
    val prefs: SyncPrefs,
    val syncGate: SyncGate,
    val syncRepository: SyncRepository,
    val backupRepository: BackupRepository,
)
