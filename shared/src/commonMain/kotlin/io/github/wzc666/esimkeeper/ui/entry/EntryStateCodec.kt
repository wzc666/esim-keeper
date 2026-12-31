package io.github.wzc666.esimkeeper.ui.entry

import androidx.compose.runtime.saveable.Saver
import io.github.wzc666.esimkeeper.domain.CardKind
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.Tolerance
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
internal data class EntryPrefillDto(
    val carrier: String? = null,
    val regionIso: String? = null,
    val subscriptionId: Int? = null,
    val slot: Int? = null,
    val carrierName: String? = null,
)

@Serializable
internal data class RuleDraftDto(
    val editingId: String? = null,
    val type: String = RuleType.RECHARGE.name,
    val cycleDays: String = "",
    val expiryDate: String = "",
    val oneTimeByDays: Boolean = true,
    val startDate: String = "",
    val validDays: String = "",
    val activateDeadline: String = "",
    val balanceMin: String = "",
    val zeroBalanceMonths: String = "",
    val windowDays: String = "",
    val remindStartOverride: String = "",
    val tiersText: String = "",
    val sourceUrl: String = "",
    val baselineUnknown: Boolean = false,
    val preservedTiers: String? = null,
)

@Serializable
internal data class EntryFormStateDto(
    val name: String = "",
    val cardKind: String = CardKind.ESIM.name,
    val number: String = "",
    val carrier: String = "",
    val ussd: String = "",
    val note: String = "",
    val regionIso: String? = null,
    val tolerance: String = Tolerance.MID.name,
    val drafts: List<RuleDraftDto> = emptyList(),
    val ruleDialogOpen: Boolean = false,
    val nameError: Boolean = false,
    val ruleError: Boolean = false,
    val prefill: EntryPrefillDto? = null,
)

/** 录入页全部可保存状态（含 SIM 实况预填与规则弹窗打开态）。 */
internal data class EntryFormState(
    val name: String = "",
    val cardKind: CardKind = CardKind.ESIM,
    val number: String = "",
    val carrier: String = "",
    val ussd: String = "",
    val note: String = "",
    val regionIso: String? = null,
    val tolerance: Tolerance = Tolerance.MID,
    val drafts: List<RuleDraft> = emptyList(),
    val ruleDialogOpen: Boolean = false,
    val nameError: Boolean = false,
    val ruleError: Boolean = false,
    val prefill: EntryPrefill? = null,
) {
    companion object {
        fun fromPrefill(prefill: EntryPrefill?): EntryFormState = EntryFormState(
            name = prefill?.carrierName.orEmpty(),
            carrier = prefill?.carrier.orEmpty(),
            regionIso = prefill?.regionIso,
            prefill = prefill,
        )
    }
}

/** 录入页状态编解码：JSON 往返任意用户输入；损坏数据返回 null 由调用方安全回退。 */
internal object EntryStateCodec {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }
    private val draftListSerializer = ListSerializer(RuleDraftDto.serializer())

    fun encodePrefill(prefill: EntryPrefill): String =
        json.encodeToString(EntryPrefillDto.serializer(), prefill.toDto())

    fun decodePrefill(raw: String): EntryPrefill? = runCatching {
        json.decodeFromString(EntryPrefillDto.serializer(), raw).toModel()
    }.getOrNull()

    fun encodeDraft(draft: RuleDraft): String =
        json.encodeToString(RuleDraftDto.serializer(), RuleDraft.toCodecDto(draft))

    fun decodeDraft(raw: String): RuleDraft? = runCatching {
        val dto = json.decodeFromString(RuleDraftDto.serializer(), raw)
        RuleDraft.fromCodecDto(dto)
    }.getOrNull()

    fun encodeDrafts(drafts: List<RuleDraft>): String =
        json.encodeToString(draftListSerializer, drafts.map { RuleDraft.toCodecDto(it) })

    fun decodeDrafts(raw: String): List<RuleDraft>? = runCatching {
        val dtos = json.decodeFromString(draftListSerializer, raw)
        val result = mutableListOf<RuleDraft>()
        for (dto in dtos) {
            val draft = RuleDraft.fromCodecDto(dto) ?: return@runCatching null
            result += draft
        }
        result
    }.getOrNull()

    fun encodeForm(state: EntryFormState): String =
        json.encodeToString(EntryFormStateDto.serializer(), state.toDto())

    fun decodeForm(raw: String): EntryFormState? = runCatching {
        val dto = json.decodeFromString(EntryFormStateDto.serializer(), raw)
        val drafts = mutableListOf<RuleDraft>()
        for (draftDto in dto.drafts) {
            val draft = RuleDraft.fromCodecDto(draftDto) ?: return@runCatching null
            drafts += draft
        }
        EntryFormState(
            name = dto.name,
            cardKind = CardKind.valueOf(dto.cardKind),
            number = dto.number,
            carrier = dto.carrier,
            ussd = dto.ussd,
            note = dto.note,
            regionIso = dto.regionIso,
            tolerance = Tolerance.valueOf(dto.tolerance),
            drafts = drafts,
            ruleDialogOpen = dto.ruleDialogOpen,
            nameError = dto.nameError,
            ruleError = dto.ruleError,
            prefill = dto.prefill?.toModel(),
        )
    }.getOrNull()
}

private fun EntryPrefill.toDto() = EntryPrefillDto(
    carrier = carrier,
    regionIso = regionIso,
    subscriptionId = subscriptionId,
    slot = slot,
    carrierName = carrierName,
)

private fun EntryPrefillDto.toModel() = EntryPrefill(
    carrier = carrier,
    regionIso = regionIso,
    subscriptionId = subscriptionId,
    slot = slot,
    carrierName = carrierName,
)

private fun EntryFormState.toDto() = EntryFormStateDto(
    name = name,
    cardKind = cardKind.name,
    number = number,
    carrier = carrier,
    ussd = ussd,
    note = note,
    regionIso = regionIso,
    tolerance = tolerance.name,
    drafts = drafts.map { RuleDraft.toCodecDto(it) },
    ruleDialogOpen = ruleDialogOpen,
    nameError = nameError,
    ruleError = ruleError,
    prefill = prefill?.toDto(),
)

/** 规则草稿 Saver（规则弹窗内部与草稿列表共用）。 */
internal val RuleDraftSaver: Saver<RuleDraft, String> = Saver(
    save = { EntryStateCodec.encodeDraft(it) },
    restore = { EntryStateCodec.decodeDraft(it) },
)

/** 录入页整表单 Saver；损坏数据回退为空表单。 */
internal val EntryFormStateSaver: Saver<EntryFormState, String> = Saver(
    save = { EntryStateCodec.encodeForm(it) },
    restore = { EntryStateCodec.decodeForm(it) ?: EntryFormState() },
)
