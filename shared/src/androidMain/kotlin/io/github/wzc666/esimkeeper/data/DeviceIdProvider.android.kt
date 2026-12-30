package io.github.wzc666.esimkeeper.data

import android.content.Context
import io.github.wzc666.esimkeeper.data.sync.AndroidKeyValueStore

fun DeviceIdProvider(context: Context): DeviceIdProvider =
    DeviceIdProvider(AndroidKeyValueStore(context.getSharedPreferences("device", Context.MODE_PRIVATE)))
