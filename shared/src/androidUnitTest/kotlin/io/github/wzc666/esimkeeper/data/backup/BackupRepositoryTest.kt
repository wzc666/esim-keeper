package io.github.wzc666.esimkeeper.data.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.room3.executeSQL
import androidx.room3.useWriterConnection
import io.github.wzc666.esimkeeper.data.DeviceIdProvider
import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.EsimDatabase
import io.github.wzc666.esimkeeper.data.db.inMemoryEsimDatabase
import io.github.wzc666.esimkeeper.data.db.ExpenseEntity
import io.github.wzc666.esimkeeper.data.sync.BackupCloud
import io.github.wzc666.esimkeeper.data.sync.CardRow
import io.github.wzc666.esimkeeper.data.sync.ExpenseRow
import io.github.wzc666.esimkeeper.data.sync.PullResult
import io.github.wzc666.esimkeeper.data.sync.RepositoryBackupCloud
import io.github.wzc666.esimkeeper.data.sync.SyncClient
import io.github.wzc666.esimkeeper.data.sync.SyncCodec
import io.github.wzc666.esimkeeper.data.sync.SyncConfig
import io.github.wzc666.esimkeeper.data.sync.SyncPrefs
import io.github.wzc666.esimkeeper.data.sync.SyncRepository
import io.github.wzc666.esimkeeper.data.sync.SyncTrigger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRepositoryTest {

    private lateinit var ctx: Context
    private lateinit var db: EsimDatabase
    private lateinit var cloud: FakeBackupCloud
    private lateinit var repo: BackupRepository

    @Before
    fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        db = inMemoryEsimDatabase(ctx)
        cloud = FakeBackupCloud()
        repo = BackupRepository(db, cloud)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun json(
        version: Int,
        cards: List<CardRow> = emptyList(),
        expenses: List<ExpenseRow> = emptyList(),
    ): String {
        val records = SyncCodec.merge(
            SyncCodec.encodeTable("cards", cards),
            SyncCodec.encodeTable("expenses", expenses),
        )
        return buildJsonObject {
            put("v", version)
            put("records", records)
        }.toString()
    }

    @Test
    fun exportV2IncludesExpensesAndOverwriteRoundtrips() = runBlocking {
        db.cardDao().upsert(CardEntity(id = "c1", name = "卡", updatedAt = 1L))
        db.expenseDao().upsert(
            ExpenseEntity(
                id = "e1", cardId = "c1", category = "PURCHASE", amount = 120.0,
                currency = "HKD", occurredAt = 1L, updatedAt = 1L,
            )
        )

        val json = repo.export()
        val root = kotlinx.serialization.json.Json.parseToJsonElement(json).jsonObject
        assertEquals("2", root["v"]!!.jsonPrimitive.content)
        val tables = root["records"]!!.jsonArray.map {
            it.jsonObject["table"]!!.jsonPrimitive.content
        }
        assertTrue(tables.contains("expenses"))

        db.expenseDao().clearAll()
        db.cardDao().clearAll()
        repo.import(json, BackupImportMode.OVERWRITE)
        assertEquals(1, db.expenseDao().allActive().size)
        assertEquals("HKD", db.expenseDao().allActive().first().currency)
        assertEquals("卡", db.cardDao().getById("c1")!!.name)
    }

    @Test
    fun importV1OverwriteKeepsLocalExpenses() = runBlocking {
        db.expenseDao().upsert(
            ExpenseEntity(
                id = "e1", category = "OTHER", amount = 5.0, currency = "CNY",
                occurredAt = 1L, updatedAt = 1L,
            )
        )
        repo.import("""{"v":1,"records":[]}""", BackupImportMode.OVERWRITE)
        assertEquals(1, db.expenseDao().allActive().size)
    }

    @Test
    fun fillMissing_insertsOnlyAbsentFromLocalAndCloud_thenTriggersSync() = runBlocking {
        db.cardDao().upsert(CardEntity(id = "c1", name = "本机", updatedAt = 99))
        cloud.configured = true
        cloud.remote = listOf(
            "cards" to CardRow(id = "c2", name = "云端", updatedAt = 50),
        )

        val res = repo.import(
            json(
                2,
                cards = listOf(
                    CardRow(id = "c1", name = "备份", updatedAt = 10),
                    CardRow(id = "c2", name = "备份云端", updatedAt = 20),
                    CardRow(id = "c3", name = "备份新", updatedAt = 30),
                ),
            ),
            BackupImportMode.FILL_MISSING,
        )

        assertEquals(1, res.written)
        assertEquals(0, res.deleted)
        assertEquals("本机", db.cardDao().getById("c1")!!.name)
        assertEquals(null, db.cardDao().getById("c2")) // 云端已有 → 不算缺失
        assertEquals("备份新", db.cardDao().getById("c3")!!.name)
        assertEquals(30L, db.cardDao().getById("c3")!!.updatedAt)
        assertEquals(1, cloud.pullCalls)
        assertEquals(1, cloud.syncRequests)
    }

    @Test
    fun fillMissing_deletedLocalCard_isNotResurrected() = runBlocking {
        db.cardDao().upsert(CardEntity(id = "c1", name = "已删", updatedAt = 5, deletedAt = 5))
        cloud.configured = false
        val res = repo.import(
            json(2, cards = listOf(CardRow(id = "c1", name = "备份", updatedAt = 10))),
            BackupImportMode.FILL_MISSING,
        )
        assertEquals(0, res.written)
        assertNotNull(db.cardDao().allForSync().single().deletedAt)
    }

    @Test
    fun pullFailure_abortsWithNoWrite() = runBlocking {
        cloud.configured = true
        cloud.failPull = true
        db.cardDao().upsert(CardEntity(id = "c1", name = "原样", updatedAt = 1))

        val fill = runCatching {
            repo.import(
                json(2, cards = listOf(CardRow(id = "c2", name = "新", updatedAt = 2))),
                BackupImportMode.FILL_MISSING,
            )
        }
        assertTrue(fill.isFailure)
        assertTrue(fill.exceptionOrNull() is BackupImportException)

        val overwrite = runCatching {
            repo.import(
                json(2, cards = listOf(CardRow(id = "c1", name = "覆盖", updatedAt = 2))),
                BackupImportMode.OVERWRITE,
            )
        }
        assertTrue(overwrite.isFailure)
        assertEquals("原样", db.cardDao().getById("c1")!!.name)
        assertEquals(1, db.cardDao().allForSync().size)
        assertEquals(0, cloud.syncRequests)
    }

    @Test
    fun overwrite_tombstonesOutsideBackup() = runBlocking {
        db.cardDao().upsert(CardEntity(id = "localOnly", name = "本机独有", updatedAt = 20))
        cloud.configured = true
        cloud.remote = listOf("cards" to CardRow(id = "cloudOnly", name = "云端独有", updatedAt = 30))

        val res = repo.import(
            json(2, cards = listOf(CardRow(id = "backupOnly", name = "备份", updatedAt = 10))),
            BackupImportMode.OVERWRITE,
        )

        assertEquals(1, res.written)
        assertEquals(2, res.deleted)
        val all = db.cardDao().allForSync().associateBy { it.id }
        assertEquals(3, all.size)
        assertNull(all["backupOnly"]!!.deletedAt)
        assertNotNull(all["localOnly"]!!.deletedAt)
        assertNotNull(all["cloudOnly"]!!.deletedAt)
    }

    @Test
    fun overwrite_thenSync_oldCloudDoesNotOverrideBackup() = runBlocking {
        val prefs = SyncPrefs(ctx)
        prefs.save("https://example.test", "token")
        val futureCloudTs = System.currentTimeMillis() + 10_000_000L
        val remoteRow = CardRow(id = "c1", name = "云端新", updatedAt = futureCloudTs)
        val pushed = mutableListOf<String>()
        val client = object : SyncClient({ prefs.config() }) {
            override suspend fun pull(since: Long) = PullResult(
                SyncCodec.encodeTable("cards", listOf(remoteRow)), futureCloudTs,
            )
            override suspend fun push(records: JsonObject): Int {
                records["records"]?.jsonArray?.forEach { el ->
                    el.jsonObject["row"]!!.jsonObject["id"]?.jsonPrimitive?.content?.let { pushed.add(it) }
                }
                return 1
            }
        }
        val syncRepo = SyncRepository(db, client, prefs, DeviceIdProvider(ctx))
        val trigger = object : SyncTrigger {
            override fun requestSync() = Unit
        }
        val realCloud = RepositoryBackupCloud(prefs, syncRepo, trigger)
        val realRepo = BackupRepository(db, realCloud)

        realRepo.import(
            json(2, cards = listOf(CardRow(id = "c1", name = "备份", updatedAt = 50))),
            BackupImportMode.OVERWRITE,
        )
        assertEquals("备份", db.cardDao().getById("c1")!!.name)

        syncRepo.sync()
        assertEquals("备份", db.cardDao().getById("c1")!!.name)
        assertEquals(futureCloudTs + 1, db.cardDao().getById("c1")!!.updatedAt)
        assertTrue(pushed.contains("c1"))
    }

    @Test
    fun overwrite_failureMidWrite_rollsBackTransaction() = runBlocking {
        val trigger = "CREATE TRIGGER fail_exp BEFORE INSERT ON expenses " +
            "BEGIN SELECT RAISE(ABORT, 'boom'); END"
        db.useWriterConnection { it.executeSQL(trigger) }
        val backup = json(
            2,
            cards = listOf(CardRow(id = "cRollback", name = "卡", updatedAt = 10)),
            expenses = listOf(
                ExpenseRow(id = "eRollback", category = "PURCHASE", amount = 1.0, occurredAt = 1, updatedAt = 10),
            ),
        )
        val res = runCatching { repo.import(backup, BackupImportMode.OVERWRITE) }
        assertTrue(res.isFailure)
        assertTrue(db.cardDao().allForSync().isEmpty())
        assertTrue(db.expenseDao().allForSync().isEmpty())
        assertEquals(0, cloud.syncRequests)
    }

    @Test
    fun fillMissing_failureMidWrite_rollsBackTransaction() = runBlocking {
        db.useWriterConnection {
            it.executeSQL("CREATE TRIGGER fail_exp2 BEFORE INSERT ON expenses BEGIN SELECT RAISE(ABORT, 'boom'); END")
        }
        val backup = json(
            2,
            cards = listOf(CardRow(id = "cFillRollback", name = "卡", updatedAt = 10)),
            expenses = listOf(
                ExpenseRow(id = "eFillRollback", category = "PURCHASE", amount = 1.0, occurredAt = 1, updatedAt = 10),
            ),
        )
        val res = runCatching { repo.import(backup, BackupImportMode.FILL_MISSING) }
        assertTrue(res.isFailure)
        assertTrue(db.cardDao().allForSync().isEmpty())
        assertTrue(db.expenseDao().allForSync().isEmpty())
        assertEquals(0, cloud.syncRequests)
    }

    @Test
    fun preview_reportsCountsWithoutWriting() = runBlocking {
        db.cardDao().upsert(CardEntity(id = "localOnly", name = "本机", updatedAt = 20))
        cloud.configured = true
        cloud.remote = listOf("cards" to CardRow(id = "cloudOnly", name = "云端", updatedAt = 30))
        val p = repo.preview(
            json(2, cards = listOf(CardRow(id = "backupOnly", name = "备份", updatedAt = 10))),
            BackupImportMode.OVERWRITE,
        )
        assertEquals(1, p.writeCount)
        assertEquals(2, p.deleteCount)
        assertEquals(1, db.cardDao().allForSync().size)
        assertEquals(0, cloud.syncRequests)
    }

    @Test
    fun invalidJson_abortsBeforePullingOrWriting() = runBlocking {
        cloud.configured = true
        val res = runCatching { repo.import("{not-json", BackupImportMode.OVERWRITE) }
        assertTrue(res.isFailure)
        assertEquals(0, cloud.pullCalls)
        assertTrue(db.cardDao().allForSync().isEmpty())
    }
}

class FakeBackupCloud : BackupCloud {
    var configured: Boolean = false
    var remote: List<Pair<String, Any>> = emptyList()
    var failPull: Boolean = false
    var pullCalls: Int = 0
    var syncRequests: Int = 0

    override fun configured(): Boolean = configured

    override suspend fun <T> withCloudRecords(block: suspend (List<Pair<String, Any>>) -> T): T {
        pullCalls++
        if (failPull) throw io.github.wzc666.esimkeeper.data.sync.BackupCloudPullException(IllegalStateException("network"))
        return block(remote)
    }

    override fun requestSync() {
        syncRequests++
    }
}
