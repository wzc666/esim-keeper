package io.github.wzc666.esimkeeper.data.notify

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 没有 google-services.json 时 Firebase 未初始化，所有 FCM 入口必须先静默跳过。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PushAvailabilityTest {

    @Test
    fun withoutGoogleServices_firebaseIsUnavailable_andCheckIsSafe() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        assertFalse(PushAvailability.isAvailable(ctx))
        // 重复检查不抛异常（MainActivity / NotificationChecker / PushService 共用）
        assertFalse(PushAvailability.isAvailable(ctx))
    }
}
