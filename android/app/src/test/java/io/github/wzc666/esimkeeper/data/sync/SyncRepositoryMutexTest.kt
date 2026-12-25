package io.github.wzc666.esimkeeper.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.wzc666.esimkeeper.data.DeviceIdProvider
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncRepositoryMutexTest {

    private lateinit var db: EsimDatabase

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, EsimDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun concurrentSync_serializes_andUploadsWriteMadeDuringFirstSync() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = SyncPrefs(ctx)
        prefs.save("https://example.test", "token")
        val deviceIds = DeviceIdProvider(ctx)

        db.cardDao().upsert(CardEntity(id = "early", name = "早到卡", updatedAt = 10))

        val firstPushStarted = CountDownLatch(1)
        val releaseFirstPush = CountDownLatch(1)
        val pulls = AtomicInteger(0)
        val pushCalls = AtomicInteger(0)
        val pushedIds = Collections.synchronizedList(mutableListOf<String>())

        val client = object : SyncClient({ SyncConfig("https://example.test", "token") }) {
            override fun pull(since: Long): PullResult {
                pulls.incrementAndGet()
                return PullResult(JsonArray(emptyList()), 0)
            }

            override fun push(records: JsonObject): Int {
                if (pushCalls.incrementAndGet() == 1) {
                    firstPushStarted.countDown()
                    releaseFirstPush.await(5, TimeUnit.SECONDS)
                }
                records["records"]?.jsonArray?.forEach { el ->
                    val row = el.jsonObject["row"]!!.jsonObject
                    row["id"]?.jsonPrimitive?.content?.let { pushedIds.add(it) }
                }
                return records["records"]?.jsonArray?.size ?: 0
            }
        }
        val repo = SyncRepository(db, client, prefs, deviceIds)

        val j1 = launch(Dispatchers.IO) { repo.sync() }
        assertTrue(firstPushStarted.await(5, TimeUnit.SECONDS))

        // 第一次同步已取完本地快照、正在上行；此时本地新写入
        db.cardDao().upsert(CardEntity(id = "late", name = "晚到卡", updatedAt = 20))
        val j2 = launch(Dispatchers.IO) { repo.sync() }

        delay(300)
        // 第二次同步必须被互斥挡住，不能并发 pull
        assertEquals(1, pulls.get())

        releaseFirstPush.countDown()
        joinAll(j1, j2)

        assertEquals(2, pulls.get())
        assertTrue("第二次同步必须把期间新写入的卡上行", pushedIds.contains("late"))
    }
}
