package io.github.wzc666.esimkeeper.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExpenseMigrationTest {

    @Test
    fun migrationAddsCardKindAndBackfillsRechargeExpenses() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val name = "expense-migration-4-5.db"
        ctx.deleteDatabase(name)
        val path = ctx.getDatabasePath(name).absolutePath

        val legacy = SQLiteDatabase.openOrCreateDatabase(path, null)
        legacy.execSQL("CREATE TABLE cards (id TEXT NOT NULL PRIMARY KEY)")
        legacy.execSQL(
            """
            CREATE TABLE checkins (
              id TEXT NOT NULL PRIMARY KEY,
              cardId TEXT NOT NULL,
              kind TEXT NOT NULL,
              occurredAt INTEGER NOT NULL,
              amount REAL,
              note TEXT NOT NULL DEFAULT '',
              revokedAt INTEGER,
              updatedAt INTEGER NOT NULL,
              deviceId TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent(),
        )
        legacy.execSQL(
            "INSERT INTO checkins (id, cardId, kind, occurredAt, amount, note, revokedAt, updatedAt, deviceId) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("k1", "c1", "RECHARGE", 1000L, 50.0, "正常", null, 10L, "dev"),
        )
        legacy.execSQL(
            "INSERT INTO checkins (id, cardId, kind, occurredAt, amount, note, revokedAt, updatedAt, deviceId) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("k2", "c1", "RECHARGE", 2000L, 30.0, "撤销", 3000L, 20L, "dev"),
        )
        legacy.execSQL(
            "INSERT INTO checkins (id, cardId, kind, occurredAt, amount, note, revokedAt, updatedAt, deviceId) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("k3", "c1", "ACTIVITY", 4000L, null, "活动", null, 30L, "dev"),
        )
        legacy.close()

        val connection = AndroidSQLiteDriver().open(path)
        runBlocking { EsimDatabase.MIGRATION_4_5.migrate(connection) }
        connection.close()

        val db = SQLiteDatabase.openDatabase(path, null, SQLiteDatabase.OPEN_READONLY)
        var hasKind = false
        db.rawQuery("PRAGMA table_info(cards)", null).use { c ->
            val nameIdx = c.getColumnIndexOrThrow("name")
            while (c.moveToNext()) if (c.getString(nameIdx) == "cardKind") hasKind = true
        }
        assertEquals(true, hasKind)

        db.rawQuery("SELECT id, amount, currency, deletedAt FROM expenses ORDER BY id", null).use { c ->
            assertEquals(2, c.count)
            c.moveToFirst()
            assertEquals("auto-k1", c.getString(0))
            assertEquals(50.0, c.getDouble(1), 0.001)
            assertNull(c.getString(2))
            assertNull(if (c.isNull(3)) null else c.getLong(3))
            c.moveToNext()
            assertEquals("auto-k2", c.getString(0))
            assertEquals(30.0, c.getDouble(1), 0.001)
            assertNotNull(if (c.isNull(3)) null else c.getLong(3))
        }
        db.close()
        ctx.deleteDatabase(name)
    }
}
