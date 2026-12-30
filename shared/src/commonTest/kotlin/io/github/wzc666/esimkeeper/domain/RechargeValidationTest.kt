package io.github.wzc666.esimkeeper.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RechargeValidationTest {

    @Test
    fun balanceOnly_isAllowed() {
        assertTrue(RechargeValidation.canSave(newExpiryEpochDay = null, balance = 35.0))
    }

    @Test
    fun expiry_isAllowed() {
        assertTrue(RechargeValidation.canSave(newExpiryEpochDay = 20_000, balance = null))
    }

    @Test
    fun neither_isRejected() {
        assertFalse(RechargeValidation.canSave(newExpiryEpochDay = null, balance = null))
    }
}
