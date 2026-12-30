package io.github.wzc666.esimkeeper.ui

import io.github.wzc666.esimkeeper.domain.ExpensePeriod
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
