package io.github.wzc666.esimkeeper.ui.entry

import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.CardKind
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.Tolerance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class EntryStateCodecTest {

    private val weird = "换行\n第二行\r\t中文😀 = ; | \u001f \\ \" '"

    private fun draft(type: RuleType, editingId: String? = weird) = RuleDraft(
        editingId = editingId,
        type = type,
        cycleDays = weird,
        expiryDate = weird,
        oneTimeByDays = false,
        startDate = weird,
        validDays = weird,
        activateDeadline = weird,
        balanceMin = weird,
        zeroBalanceMonths = weird,
        windowDays = weird,
        remindStartOverride = weird,
        tiersText = weird,
        sourceUrl = weird,
        baselineUnknown = true,
    )

    @Test
    fun ruleDraft_roundTripsAllFiveTypesWithSpecialCharacters() {
        for (type in RuleType.entries) {
            val original = draft(type)
            val encoded = EntryStateCodec.encodeDraft(original)
            val decoded = EntryStateCodec.decodeDraft(encoded)
            assertEquals(original, decoded, "roundtrip $type")
        }
    }

    @Test
    fun ruleDraft_preservesPrivatePreservedTiersAndNullVsEmpty() {
        val entity = RuleEntity(
            id = "r1", cardId = "c1", type = RuleType.RECHARGE.name,
            tiers = weird, updatedAt = 1,
        )
        val withTiers = RuleDraft.fromEntity(entity).copy(sourceUrl = weird)
        val decoded = EntryStateCodec.decodeDraft(EntryStateCodec.encodeDraft(withTiers))
        assertEquals(withTiers, decoded)

        // preservedTiers 在解码后仍参与实体转换
        val validDraft = RuleDraft.fromEntity(
            entity.copy(tiers = "20=30; 33=60", expiryEpochDay = 20_000),
        )
        val validDecoded = EntryStateCodec.decodeDraft(EntryStateCodec.encodeDraft(validDraft))!!
        assertEquals(
            "20=30; 33=60",
            validDecoded.copy(type = RuleType.ACTIVITY, cycleDays = "30").toEntity()!!.tiers,
        )

        val nullTiers = RuleDraft.fromEntity(entity.copy(tiers = null))
        val emptyTiers = RuleDraft.fromEntity(entity.copy(tiers = ""))
        assertEquals(nullTiers, EntryStateCodec.decodeDraft(EntryStateCodec.encodeDraft(nullTiers)))
        assertEquals(emptyTiers, EntryStateCodec.decodeDraft(EntryStateCodec.encodeDraft(emptyTiers)))

        val nullEdit = RuleDraft(editingId = null, sourceUrl = "")
        val emptyEdit = RuleDraft(editingId = "", sourceUrl = "")
        assertNull(EntryStateCodec.decodeDraft(EntryStateCodec.encodeDraft(nullEdit))!!.editingId)
        assertEquals("", EntryStateCodec.decodeDraft(EntryStateCodec.encodeDraft(emptyEdit))!!.editingId)
    }

    @Test
    fun draftList_roundTripsAllTypesAndSpecialCharacters() {
        val list = RuleType.entries.map { draft(it) }
        assertEquals(list, EntryStateCodec.decodeDrafts(EntryStateCodec.encodeDrafts(list)))
        assertEquals(emptyList(), EntryStateCodec.decodeDrafts(EntryStateCodec.encodeDrafts(emptyList())))
    }

    @Test
    fun entryPrefill_roundTripsIncludingNullAndEmpty() {
        val withValues = EntryPrefill(
            carrier = weird,
            regionIso = weird,
            subscriptionId = 7,
            slot = 2,
            carrierName = weird,
        )
        assertEquals(
            withValues,
            EntryStateCodec.decodePrefill(EntryStateCodec.encodePrefill(withValues)),
        )
        val allNull = EntryPrefill(null, null, null, null, null)
        assertEquals(allNull, EntryStateCodec.decodePrefill(EntryStateCodec.encodePrefill(allNull)))
        val allEmpty = EntryPrefill("", "", 0, 0, "")
        val decodedEmpty = EntryStateCodec.decodePrefill(EntryStateCodec.encodePrefill(allEmpty))
        assertEquals(allEmpty, decodedEmpty)
        assertNotNull(decodedEmpty)
    }

    @Test
    fun entryForm_roundTripsAllFieldsAndKeepsClearedValues() {
        val prefill = EntryPrefill(weird, weird, 3, 1, weird)
        val form = EntryFormState(
            name = weird,
            cardKind = CardKind.SIM,
            number = weird,
            carrier = weird,
            ussd = weird,
            note = weird,
            regionIso = weird,
            tolerance = Tolerance.EXTREME_LOW,
            drafts = RuleType.entries.map { draft(it) },
            ruleDialogOpen = true,
            nameError = true,
            ruleError = true,
            prefill = prefill,
        )
        assertEquals(form, EntryStateCodec.decodeForm(EntryStateCodec.encodeForm(form)))

        val cleared = form.copy(name = "", carrier = "", regionIso = null)
        val decodedCleared = EntryStateCodec.decodeForm(EntryStateCodec.encodeForm(cleared))
        assertEquals(cleared, decodedCleared)
        assertEquals("", decodedCleared!!.name)
        assertEquals(prefill, decodedCleared.prefill)
    }

    @Test
    fun corruptedData_returnsNullOrEmptyFormWithoutCrash() {
        val badDraft = listOf("", "not json", "{", "[]", "{\"type\":\"NOT_A_TYPE\"}")
        for (raw in badDraft) {
            assertNull(EntryStateCodec.decodeDraft(raw), "draft raw=$raw")
        }
        assertNull(EntryStateCodec.decodeDrafts("[{\"type\":\"RECHARGE\"},{\"type\":1}]"))
        assertNull(EntryStateCodec.decodeDrafts("not json"))
        assertNull(EntryStateCodec.decodePrefill("not json"))
        assertNull(EntryStateCodec.decodePrefill("{\"subscriptionId\":\"x\"}"))

        val validForm = EntryStateCodec.encodeForm(EntryFormState(name = "x"))
        val badForm = validForm.replace("\"cardKind\":\"ESIM\"", "\"cardKind\":\"NOPE\"")
        assertNull(EntryStateCodec.decodeForm(badForm))
        assertNull(EntryStateCodec.decodeForm("not json"))
        assertEquals(EntryFormState(), EntryFormStateSaver.restore("not json"))
        assertEquals(EntryFormState(), EntryFormStateSaver.restore(badForm))
    }
}
