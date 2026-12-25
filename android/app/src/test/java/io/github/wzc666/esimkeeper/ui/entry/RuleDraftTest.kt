package io.github.wzc666.esimkeeper.ui.entry

import io.github.wzc666.esimkeeper.data.TiersCodec
import io.github.wzc666.esimkeeper.data.db.RuleEntity
import io.github.wzc666.esimkeeper.domain.RuleType
import io.github.wzc666.esimkeeper.domain.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 录入表单规则草稿校验（N6）。 */
class RuleDraftTest {

    @Test
    fun recharge_validDate_maps() {
        val e = RuleDraft(type = RuleType.RECHARGE, expiryDate = "2027-05-01", windowDays = "365").toEntity()
        assertNotNull(e)
        assertEquals(java.time.LocalDate.parse("2027-05-01").toEpochDay(), e!!.expiryEpochDay)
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
}
