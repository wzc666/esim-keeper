package io.github.wzc666.esimkeeper.ui.entry

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.wzc666.esimkeeper.data.CardRepository
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.parser.RegionTable
import io.github.wzc666.esimkeeper.ui.common.Labels
import kotlinx.coroutines.launch
import javax.inject.Inject

/** SIM 实况一键建档的预填（入口 A） */
data class EntryPrefill(
    val carrier: String?,
    val regionIso: String?,
    /** 保存后回写 sim_links 关联 */
    val subscriptionId: Int?,
    val slot: Int?,
    val carrierName: String?,
)

@HiltViewModel
class EntryViewModel @Inject constructor(
    private val repo: CardRepository,
) : ViewModel() {

    /** 保存；规则里有非法项返回 false */
    fun create(
        name: String,
        cardKind: String?,
        number: String?,
        carrier: String?,
        regionIso: String?,
        tolerance: String,
        ussdCode: String?,
        note: String,
        drafts: List<RuleDraft>,
        prefill: EntryPrefill?,
        onDone: (Boolean) -> Unit,
    ) {
        if (name.isBlank()) {
            onDone(false)
            return
        }
        val rules: List<RuleEntity> = drafts.mapNotNull { it.toEntity() }
        if (drafts.isNotEmpty() && rules.size != drafts.size) {
            onDone(false)
            return
        }
        viewModelScope.launch {
            val cardId = repo.createCard(
                name = name.trim(),
                cardKind = cardKind,
                number = number,
                carrier = carrier,
                regionIso = regionIso,
                tolerance = tolerance,
                ussdCode = ussdCode,
                rules = rules,
                note = note,
            )
            // SIM 实况一键建档：回写设备关联
            val p = prefill
            if (p != null && p.subscriptionId != null && p.slot != null) {
                repo.addSimLink(p.subscriptionId, p.slot, p.carrierName, p.regionIso, cardId)
            }
            onDone(true)
        }
    }

    /** 地区下拉数据 */
    fun regions(): List<Pair<String?, String>> =
        listOf(null to "其他 / 手动选择") + RegionTable.allRegions().map { it.iso to it.displayName }
}
