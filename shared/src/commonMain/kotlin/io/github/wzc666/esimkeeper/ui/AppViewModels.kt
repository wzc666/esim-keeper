package io.github.wzc666.esimkeeper.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.wzc666.esimkeeper.ui.archive.ArchivedViewModel
import io.github.wzc666.esimkeeper.ui.dashboard.DashboardViewModel
import io.github.wzc666.esimkeeper.ui.detail.DetailViewModel
import io.github.wzc666.esimkeeper.ui.entry.EntryViewModel
import io.github.wzc666.esimkeeper.ui.expenses.ExpensesViewModel
import io.github.wzc666.esimkeeper.ui.settings.BackupViewModel
import io.github.wzc666.esimkeeper.ui.settings.SyncViewModel
import io.github.wzc666.esimkeeper.ui.simstatus.SimStatusViewModel

/** 各屏幕 ViewModel 的默认构造（通过 LocalAppContainer 手动注入）。 */
@Composable
fun dashboardViewModel(): DashboardViewModel {
    val c = LocalAppContainer.current
    return viewModel {
        DashboardViewModel(c.cardRepository, c.checkinRepository, c.expenseRepository, c.simReader, c.prefs)
    }
}

@Composable
fun detailViewModel(): DetailViewModel {
    val c = LocalAppContainer.current
    return viewModel {
        DetailViewModel(c.checkinRepository, c.cardRepository, c.expenseRepository, c.syncGate)
    }
}

@Composable
fun entryViewModel(): EntryViewModel {
    val c = LocalAppContainer.current
    return viewModel { EntryViewModel(c.cardRepository) }
}

@Composable
fun expensesViewModel(): ExpensesViewModel {
    val c = LocalAppContainer.current
    return viewModel { ExpensesViewModel(c.expenseRepository) }
}

@Composable
fun archivedViewModel(): ArchivedViewModel {
    val c = LocalAppContainer.current
    return viewModel { ArchivedViewModel(c.cardRepository) }
}

@Composable
fun simStatusViewModel(): SimStatusViewModel {
    val c = LocalAppContainer.current
    return viewModel { SimStatusViewModel(c.simReader, c.cardRepository) }
}

@Composable
fun syncViewModel(): SyncViewModel {
    val c = LocalAppContainer.current
    return viewModel { SyncViewModel(c.syncRepository, c.prefs) }
}

@Composable
fun backupViewModel(): BackupViewModel {
    val c = LocalAppContainer.current
    return viewModel { BackupViewModel(c.backupRepository) }
}
