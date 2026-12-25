package io.github.wzc666.esimkeeper.ui.simstatus

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.DeviceSim
import io.github.wzc666.esimkeeper.data.DeviceSimReader
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SimRow(
    val sim: DeviceSim,
    /** 已关联的档案卡名；null = 未建档 */
    val linkedCardName: String?,
    val subscriptionId: Int,
    val slot: Int,
)

data class SimStatusUi(
    val rows: List<SimRow>,
    /** 无 READ_PHONE_STATE 权限时 true（提示授权） */
    val noPermission: Boolean,
)

@HiltViewModel
class SimStatusViewModel @Inject constructor(
    private val simReader: DeviceSimReader,
    private val cards: CardRepository,
) : ViewModel() {

    private val _ui = MutableStateFlow<SimStatusUi?>(null)
    val ui: StateFlow<SimStatusUi?> = _ui

    fun refresh() {
        viewModelScope.launch {
            val inputs = cards.dashboardInputs()
            val sims = simReader.sims()
            val links = inputs.links
            val cardNames = inputs.cards.associate { it.id to it.name }
            val rows = sims.map { s ->
                val link = links.firstOrNull { it.subscriptionId == s.subscriptionId }
                SimRow(
                    sim = s,
                    linkedCardName = link?.cardId?.let { cardNames[it] },
                    subscriptionId = s.subscriptionId,
                    slot = s.slot,
                )
            }
            _ui.value = SimStatusUi(rows, noPermission = sims.isEmpty())
        }
    }
}
