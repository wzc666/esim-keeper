package io.github.wzc666.esimkeeper.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SubscriptionSimReader @Inject constructor(
    @ApplicationContext private val ctx: Context,
) : DeviceSimReader {

    override suspend fun sims(): List<DeviceSim> = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext emptyList()
        }
        val sm = ctx.getSystemService(SubscriptionManager::class.java) ?: return@withContext emptyList()
        @Suppress("DEPRECATION") // 自用 App，API 33+ 仍可用 READ_PHONE_STATE 读活动订阅
        sm.activeSubscriptionInfoList?.map {
            DeviceSim(it.subscriptionId, it.simSlotIndex, it.displayName?.toString(), it.countryIso?.uppercase())
        } ?: emptyList()
    }
}
