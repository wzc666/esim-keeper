package io.github.wzc666.esimkeeper.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncTriggerTest {

    @Test
    fun notConfigured_skipsEnqueue() {
        var enqueued = 0
        val trigger = WorkManagerSyncTrigger(
            configProvider = { SyncConfig("https://example.test", "") },
            enqueue = { enqueued++ },
        )
        trigger.requestSync()
        assertEquals(0, enqueued)
    }

    @Test
    fun configured_enqueuesOnce() {
        var enqueued = 0
        val trigger = WorkManagerSyncTrigger(
            configProvider = { SyncConfig("https://example.test", "token") },
            enqueue = { enqueued++ },
        )
        trigger.requestSync()
        assertEquals(1, enqueued)
    }

    @Test
    fun enqueueFailure_doesNotThrow() {
        val trigger = WorkManagerSyncTrigger(
            configProvider = { SyncConfig("https://example.test", "token") },
            enqueue = { error("WorkManager unavailable") },
        )
        trigger.requestSyncSafely()
    }
}
