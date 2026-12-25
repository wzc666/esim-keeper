package io.github.wzc666.esimkeeper.data.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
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

        val config = SupportSQLiteOpenHelper.Configuration.builder(ctx)
            .name(name)
            .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                override fun onCreate(db: SupportSQLiteDatabase) = Unit
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase

        db.execSQL("CREATE TABLE cards (id TEXT NOT NULL PRIMARY KEY)")
        db.execSQL(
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
        db.execSQL(
            "INSERT INTO checkins (id, cardId, kind, occurredAt, amount, note, revokedAt, updatedAt, deviceId) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("k1", "c1", "RECHARGE", 1000L, 50.0, "正常", null, 10L, "dev"),
        )
        db.execSQL(
            "INSERT INTO checkins (id, cardId, kind, occurredAt, amount, note, revokedAt, updatedAt, deviceId) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("k2", "c1", "RECHARGE", 2000L, 30.0, "撤销", 3000L, 20L, "dev"),
        )
        db.execSQL(
            "INSERT INTO checkins (id, cardId, kind, occurredAt, amount, note, revokedAt, updatedAt, deviceId) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            arrayOf<Any?>("k3", "c1", "ACTIVITY", 4000L, null, "活动", null, 30L, "dev"),
        )

        EsimDatabase.MIGRATION_4_5.migrate(db)

        var hasKind = false
        db.query("PRAGMA table_info(cards)").use { c ->
            val nameIdx = c.getColumnIndexOrThrow("name")
            while (c.moveToNext()) if (c.getString(nameIdx) == "cardKind") hasKind = true
        }
        assertEquals(true, hasKind)

        db.query("SELECT id, amount, currency, deletedAt FROM expenses ORDER BY id").use { c ->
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

        helper.close()
        ctx.deleteDatabase(name)
    }
}
