package io.github.wzc666.esimkeeper.domain

/** 充值/余额提交的最小校验：有到期日或有余额即可（允许只更新余额）。 */
object RechargeValidation {
    fun canSave(newExpiryEpochDay: Long?, balance: Double?): Boolean =
        newExpiryEpochDay != null || balance != null
}
