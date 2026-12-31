package io.github.wzc666.esimkeeper.ui

import io.github.wzc666.esimkeeper.domain.ExpensePeriod
import io.github.wzc666.esimkeeper.ui.entry.EntryPrefill
import kotlin.test.Test
import kotlin.test.assertEquals

class AppRootNavigationTest {

    @Test
    fun saverRoundTripsAllScreens() {
        val screens = listOf(
            Screen.Dashboard,
            Screen.Settings,
            Screen.Archived,
            Screen.SimStatus,
            Screen.Entry(null),
            Screen.Entry(
                EntryPrefill(
                    carrier = "运营商😀\n=|;\u001f",
                    regionIso = "HK",
                    subscriptionId = 5,
                    slot = 1,
                    carrierName = "中文卡名😀\u001f",
                ),
            ),
            Screen.Entry(EntryPrefill(null, null, null, null, null)),
            Screen.Entry(EntryPrefill("", "", 0, 0, "")),
            Screen.Detail("card-123"),
            Screen.Expenses("card-123", startAdd = true, returnToDetail = true, period = ExpensePeriod.ALL),
            Screen.Expenses(null, startAdd = false, returnToDetail = false, period = ExpensePeriod.THIS_MONTH),
            Screen.Expenses("card-9", startAdd = false, returnToDetail = true, period = ExpensePeriod.LAST_3_MONTHS),
        )
        for (screen in screens) {
            assertEquals(screen, decodeScreen(encodeScreen(screen)), "roundtrip $screen")
        }
    }

    @Test
    fun saverRestoresSettingsFromFilePickerRecreation() {
        assertEquals(Screen.Settings, decodeScreen(encodeScreen(Screen.Settings)))
    }

    @Test
    fun entryWithPrefill_roundTripsAllFields() {
        val prefill = EntryPrefill(
            carrier = "运营商😀\n=|;\u001f",
            regionIso = "HK",
            subscriptionId = 5,
            slot = 1,
            carrierName = "中文卡名😀\u001f",
        )
        assertEquals(Screen.Entry(prefill), decodeScreen(encodeScreen(Screen.Entry(prefill))))
        assertEquals(
            Screen.Entry(EntryPrefill(null, null, null, null, null)),
            decodeScreen(encodeScreen(Screen.Entry(EntryPrefill(null, null, null, null, null)))),
        )
    }

    @Test
    fun corruptedEntryPrefill_fallsBackToEmptyEntry() {
        val invalid = listOf(
            "entry\u001fnot-json",
            "entry\u001f{\"subscriptionId\":\"bad\"}",
        )
        for (raw in invalid) {
            assertEquals(Screen.Entry(null), decodeScreen(raw), "invalid raw=$raw")
        }
    }

    @Test
    fun invalidSavedValuesFallBackToDashboard() {
        val invalid = listOf(
            "",
            "unknown",
            "detail",
            "detail\u001f",
            "expenses",
            "expenses\u001f\u001ffalse\u001ffalse",
            "expenses\u001fcard\u001fnot-bool\u001ffalse\u001fALL",
            "expenses\u001fcard\u001ffalse\u001fnot-bool\u001fALL",
            "expenses\u001fcard\u001ffalse\u001ffalse\u001fNOT_A_PERIOD",
        )
        for (raw in invalid) {
            assertEquals(Screen.Dashboard, decodeScreen(raw), "invalid raw=$raw")
        }
    }
}
