package io.github.wzc666.esimkeeper.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.wzc666.esimkeeper.AppContainer
import io.github.wzc666.esimkeeper.EsimApp
import io.github.wzc666.esimkeeper.ui.archive.ArchivedViewModel
import io.github.wzc666.esimkeeper.ui.dashboard.DashboardViewModel
import io.github.wzc666.esimkeeper.ui.detail.DetailViewModel
import io.github.wzc666.esimkeeper.ui.entry.EntryViewModel
import io.github.wzc666.esimkeeper.ui.expenses.ExpensesViewModel
import io.github.wzc666.esimkeeper.ui.settings.BackupViewModel
import io.github.wzc666.esimkeeper.ui.settings.SyncViewModel
import io.github.wzc666.esimkeeper.ui.simstatus.SimStatusViewModel

/** 各屏幕 ViewModel 的默认构造（取代 Hilt）。 */
@Composable
private fun container(): AppContainer {
    val ctx = LocalContext.current
    return (ctx.applicationContext as EsimApp).container
}

@Composable
fun dashboardViewModel(): DashboardViewModel {
    val c = container()
    return viewModel(factory = viewModelFactory {
        initializer {
            DashboardViewModel(c.cardRepository, c.checkinRepository, c.expenseRepository, c.simReader, c.prefs)
        }
    })
}

@Composable
fun detailViewModel(): DetailViewModel {
    val c = container()
    return viewModel(factory = viewModelFactory {
        initializer {
            DetailViewModel(c.checkinRepository, c.cardRepository, c.expenseRepository, c.syncGate)
        }
    })
}

@Composable
fun entryViewModel(): EntryViewModel {
    val c = container()
    return viewModel(factory = viewModelFactory { initializer { EntryViewModel(c.cardRepository) } })
}

@Composable
fun expensesViewModel(): ExpensesViewModel {
    val c = container()
    return viewModel(factory = viewModelFactory { initializer { ExpensesViewModel(c.expenseRepository) } })
}

@Composable
fun archivedViewModel(): ArchivedViewModel {
    val c = container()
    return viewModel(factory = viewModelFactory { initializer { ArchivedViewModel(c.cardRepository) } })
}

@Composable
fun simStatusViewModel(): SimStatusViewModel {
    val c = container()
    return viewModel(factory = viewModelFactory { initializer { SimStatusViewModel(c.simReader, c.cardRepository) } })
}

@Composable
fun syncViewModel(): SyncViewModel {
    val c = container()
    return viewModel(factory = viewModelFactory { initializer { SyncViewModel(c.syncRepository, c.prefs) } })
}

@Composable
fun backupViewModel(): BackupViewModel {
    val c = container()
    return viewModel(factory = viewModelFactory { initializer { BackupViewModel(c.backupRepository) } })
}
