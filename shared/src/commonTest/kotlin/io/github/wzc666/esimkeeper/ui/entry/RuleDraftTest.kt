package io.github.wzc666.esimkeeper.ui.entry

import io.github.wzc666.esimkeeper.data.TiersCodec
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.Tier
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** 录入表单规则草稿校验（N6）。 */
class RuleDraftTest {

    @Test
    fun recharge_validDate_maps() {
        val e = RuleDraft(type = RuleType.RECHARGE, expiryDate = "2027-05-01", windowDays = "365").toEntity()
        assertNotNull(e)
        assertEquals(LocalDate.parse("2027-05-01").toEpochDays().toLong(), e!!.expiryEpochDay)
        assertEquals(365, e.windowDays)
    }

    @Test
    fun recharge_badDate_isNull() {
        assertNull(RuleDraft(type = RuleType.RECHARGE, expiryDate = "2027/5/1").toEntity())
    }

    @Test
    fun recharge_baselineUnknown_withoutDate_isValid() {
        val e = RuleDraft(type = RuleType.RECHARGE, baselineUnknown = true).toEntity()
        assertNotNull(e)
        assertEquals(true, e!!.baselineUnknown)
        assertNull(e.expiryEpochDay)
    }

    @Test
    fun activity_cycleRequired() {
        assertNull(RuleDraft(type = RuleType.ACTIVITY).toEntity())
        val e = RuleDraft(type = RuleType.ACTIVITY, cycleDays = "180").toEntity()
        assertNotNull(e)
        assertEquals(180, e!!.cycleDays)
        assertEquals(180, e.windowDays) // ACTIVITY 窗口即周期
    }

    @Test
    fun balanceMin_eitherFieldOk() {
        assertNotNull(RuleDraft(type = RuleType.BALANCE_MIN, balanceMin = "20").toEntity())
        assertNotNull(RuleDraft(type = RuleType.BALANCE_MIN, zeroBalanceMonths = "3").toEntity())
        assertNull(RuleDraft(type = RuleType.BALANCE_MIN).toEntity())
    }

    @Test
    fun activateBy_requiresDeadline() {
        assertNull(RuleDraft(type = RuleType.ACTIVATE_BY).toEntity())
        assertNotNull(RuleDraft(type = RuleType.ACTIVATE_BY, activateDeadline = "2027-01-01").toEntity())
    }

    @Test
    fun recharge_tiersText_parsesAndRoundTrips() {
        val e = RuleDraft(
            type = RuleType.RECHARGE, expiryDate = "2027-05-01", tiersText = "20=30; 33=60",
        ).toEntity()!!
        assertEquals(listOf(Tier(20.0, 30), Tier(33.0, 60)), TiersCodec.decode(e.tiers))
        assertEquals("20=30; 33=60", TiersCodec.pretty(e.tiers))
    }

    @Test
    fun recharge_invalidTiersText_rejectsSave() {
        assertNull(
            RuleDraft(type = RuleType.RECHARGE, expiryDate = "2027-05-01", tiersText = "abc").toEntity(),
        )
    }

    @Test
    fun tiersCodec_acceptsFullWidthInputFromChineseIme() {
        assertEquals(listOf(Tier(20.0, 30)), TiersCodec.decode("20＝30"))
        assertEquals(listOf(Tier(20.0, 30)), TiersCodec.parseStrict("２０＝３０"))
        assertEquals(listOf(Tier(20.0, 30), Tier(33.0, 60)), TiersCodec.decode("20＝30；33＝60"))
    }

    @Test
    fun tiersCodec_acceptsCommaAndNewline() {
        assertEquals(listOf(Tier(10.0, 15), Tier(20.0, 40)), TiersCodec.decode("10=15,20=40"))
        assertEquals(listOf(Tier(10.0, 15), Tier(20.0, 40)), TiersCodec.decode("10=15\n20=40"))
    }

    @Test
    fun recharge_partiallyInvalidTiers_rejectsSave() {
        assertNull(
            RuleDraft(type = RuleType.RECHARGE, expiryDate = "2027-05-01", tiersText = "20=30;abc").toEntity(),
        )
    }

    @Test
    fun recharge_nonPositiveDays_rejectsSave() {
        assertNull(
            RuleDraft(type = RuleType.RECHARGE, expiryDate = "2027-05-01", tiersText = "20=-30").toEntity(),
        )
    }

    @Test
    fun toUpdatedEntity_clearsTiersWhenTextBlank() {
        val base = RuleEntity(
            id = "r1", cardId = "c1", type = RuleType.RECHARGE.name,
            expiryEpochDay = 20_000, tiers = "20=30", updatedAt = 1,
        )
        val updated = RuleDraft.fromEntity(base).copy(tiersText = "").toUpdatedEntity(base)!!
        assertNull(updated.tiers)
    }

    @Test
    fun toUpdatedEntity_appliesEditedTiers() {
        val base = RuleEntity(
            id = "r1", cardId = "c1", type = RuleType.RECHARGE.name,
            expiryEpochDay = 20_000, tiers = "20=30", updatedAt = 1,
        )
        val updated = RuleDraft.fromEntity(base)
            .copy(tiersText = "20=45; 33=90")
            .toUpdatedEntity(base)!!
        assertEquals(listOf(Tier(20.0, 45), Tier(33.0, 90)), TiersCodec.decode(updated.tiers))
    }

    @Test
    fun oneTime_byDays_computesExpiryAndWindow() {
        val e = RuleDraft(
            type = RuleType.ONE_TIME,
            oneTimeByDays = true,
            startDate = "2026-12-28",
            validDays = "365",
        ).toEntity()!!
        assertEquals(LocalDate.parse("2027-12-28").toEpochDays().toLong(), e.expiryEpochDay)
        assertEquals(365, e.windowDays)
        assertFalse(e.baselineUnknown)
    }

    @Test
    fun oneTime_byDays_explicitWindowWins() {
        val e = RuleDraft(
            type = RuleType.ONE_TIME,
            oneTimeByDays = true,
            startDate = "2026-12-28",
            validDays = "365",
            windowDays = "180",
        ).toEntity()!!
        assertEquals(180, e.windowDays)
    }

    @Test
    fun oneTime_byDays_rejectsInvalidDays() {
        listOf("", "0", "-1", "1.5", "abc", "36501").forEach { days ->
            assertNull(
                RuleDraft(
                    type = RuleType.ONE_TIME,
                    oneTimeByDays = true,
                    startDate = "2026-12-28",
                    validDays = days,
                ).toEntity(),
                "days=$days",
            )
        }
    }

    @Test
    fun oneTime_byDays_requiresValidStartDate() {
        assertNull(
            RuleDraft(type = RuleType.ONE_TIME, oneTimeByDays = true, validDays = "30").toEntity(),
        )
        assertNull(
            RuleDraft(
                type = RuleType.ONE_TIME,
                oneTimeByDays = true,
                startDate = "2026/12/28",
                validDays = "30",
            ).toEntity(),
        )
    }

    @Test
    fun oneTime_byDays_clearsBaselineUnknown() {
        val e = RuleDraft(
            type = RuleType.ONE_TIME,
            oneTimeByDays = true,
            startDate = "2026-12-28",
            validDays = "30",
            baselineUnknown = true,
        ).toEntity()!!
        assertFalse(e.baselineUnknown)
        assertEquals(LocalDate.parse("2027-01-27").toEpochDays().toLong(), e.expiryEpochDay)
    }

    @Test
    fun oneTime_dateMode_keepsExistingBehaviour() {
        val e = RuleDraft(
            type = RuleType.ONE_TIME,
            oneTimeByDays = false,
            expiryDate = "2027-05-01",
        ).toEntity()!!
        assertEquals(LocalDate.parse("2027-05-01").toEpochDays().toLong(), e.expiryEpochDay)
        assertNull(
            RuleDraft(type = RuleType.ONE_TIME, oneTimeByDays = false, baselineUnknown = true).toEntity()
                ?.expiryEpochDay,
        )
    }

    @Test
    fun oneTime_byDays_summaryShowsComputedExpiry() {
        val s = RuleDraft(
            type = RuleType.ONE_TIME,
            oneTimeByDays = true,
            startDate = "2026-12-28",
            validDays = "365",
        ).summary()
        assertEquals("一次性有效期 · 365 天 · 至 2027-12-28", s)
    }

    @Test
    fun fromEntity_oneTime_defaultsToDateModeAndPreservesExpiry() {
        val expiry = LocalDate.parse("2027-05-01").toEpochDays().toLong()
        val base = RuleEntity(
            id = "r1", cardId = "c1", type = RuleType.ONE_TIME.name,
            expiryEpochDay = expiry, updatedAt = 1,
        )
        val draft = RuleDraft.fromEntity(base)
        assertFalse(draft.oneTimeByDays)
        val updated = draft.toUpdatedEntity(base)!!
        assertEquals(expiry, updated.expiryEpochDay)
    }

    @Test
    fun toUpdatedEntity_switchToDaysRecalculatesExpiry() {
        val oldExpiry = LocalDate.parse("2027-05-01").toEpochDays().toLong()
        val base = RuleEntity(
            id = "r1", cardId = "c1", type = RuleType.ONE_TIME.name,
            expiryEpochDay = oldExpiry, updatedAt = 1,
        )
        val updated = RuleDraft.fromEntity(base)
            .copy(oneTimeByDays = true, startDate = "2026-12-28", validDays = "30")
            .toUpdatedEntity(base)!!
        assertEquals(LocalDate.parse("2027-01-27").toEpochDays().toLong(), updated.expiryEpochDay)
    }
}
