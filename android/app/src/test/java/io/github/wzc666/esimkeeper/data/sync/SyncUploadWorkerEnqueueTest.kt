package io.github.wzc666.esimkeeper.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** WorkManager 唯一任务合并与联网约束（不新增 work-testing 依赖）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncUploadWorkerEnqueueTest {

    private lateinit var ctx: Context

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(
                ctx,
                Configuration.Builder()
                    .setExecutor(Executors.newSingleThreadExecutor())
                    .build(),
            )
        }
    }

    @Test
    fun enqueueTwice_keepsSingleUnfinishedUniqueWork_withConnectedConstraint() {
        WorkManager.getInstance(ctx).cancelUniqueWork(SyncUploadWorker.UNIQUE_NAME).result.get(5, TimeUnit.SECONDS)

        SyncUploadWorker.enqueue(ctx)
        SyncUploadWorker.enqueue(ctx)

        val infos = WorkManager.getInstance(ctx)
            .getWorkInfosForUniqueWork(SyncUploadWorker.UNIQUE_NAME)
            .get(5, TimeUnit.SECONDS)
        val unfinished = infos.filter { !it.state.isFinished }
        assertEquals(1, unfinished.size)
        assertEquals(NetworkType.CONNECTED, unfinished.single().constraints.requiredNetworkType)
        assertTrue(unfinished.single().initialDelayMillis > 0)
    }
}
