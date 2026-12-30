package io.github.wzc666.esimkeeper.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room3.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 旧版（Room 2，version 5）数据库文件必须能被 Room 3 直接打开且数据逐条一致。
 * 旧 Room2 的 room_master_table identity_hash 作为回归固定值。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseUpgradeTest {

    @Test
    fun room2Version5Database_opensInRoom3_withoutMigrationOrDataLoss() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val name = "room2-v5-upgrade-test.db"
        ctx.deleteDatabase(name)
        val path = ctx.getDatabasePath(name).absolutePath

        val legacy = SQLiteDatabase.openOrCreateDatabase(path, null)
        legacy.execSQL("CREATE TABLE `cards` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `number` TEXT, `carrier` TEXT, `ussdCode` TEXT, `regionIso` TEXT, `tolerance` TEXT NOT NULL, `note` TEXT NOT NULL, `status` TEXT NOT NULL, `archivedAt` INTEGER, `zeroBalanceSinceEpochDay` INTEGER, `updatedAt` INTEGER NOT NULL, `deviceId` TEXT NOT NULL, `deletedAt` INTEGER, `cardKind` TEXT, PRIMARY KEY(`id`))")
        legacy.execSQL("CREATE TABLE `rules` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, `type` TEXT NOT NULL, `effectiveActivity` TEXT, `cycleDays` INTEGER, `expiryEpochDay` INTEGER, `startBasis` TEXT, `activateDeadlineEpochDay` INTEGER, `tiers` TEXT, `balanceMin` REAL, `zeroBalanceMonths` INTEGER, `windowDays` INTEGER, `baselineUnknown` INTEGER NOT NULL, `remindStartOverrideDays` INTEGER, `sourceUrl` TEXT, `verifiedAt` INTEGER, `updatedAt` INTEGER NOT NULL, `deviceId` TEXT NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))")
        legacy.execSQL("CREATE TABLE `checkins` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, `ruleId` TEXT, `kind` TEXT NOT NULL, `occurredAt` INTEGER NOT NULL, `amount` REAL, `newExpiryEpochDay` INTEGER, `prevExpiryEpochDay` INTEGER, `newBalance` REAL, `note` TEXT NOT NULL, `revokedAt` INTEGER, `deviceId` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        legacy.execSQL("CREATE TABLE `bindings` (`id` TEXT NOT NULL, `cardId` TEXT NOT NULL, `service` TEXT NOT NULL, `accountHint` TEXT NOT NULL, `status` TEXT NOT NULL, `handledAt` INTEGER, `updatedAt` INTEGER NOT NULL, `deviceId` TEXT NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))")
        legacy.execSQL("CREATE TABLE `sim_links` (`subscriptionId` INTEGER NOT NULL, `deviceId` TEXT NOT NULL, `simSlot` INTEGER NOT NULL, `carrierName` TEXT, `cardId` TEXT, PRIMARY KEY(`subscriptionId`, `deviceId`))")
        legacy.execSQL("CREATE TABLE `notification_log` (`cardId` TEXT NOT NULL, `threshold` INTEGER NOT NULL, `day` INTEGER NOT NULL, `notifiedAt` INTEGER NOT NULL, PRIMARY KEY(`cardId`, `threshold`, `day`))")
        legacy.execSQL("CREATE TABLE `expenses` (`id` TEXT NOT NULL, `cardId` TEXT, `category` TEXT NOT NULL, `amount` REAL NOT NULL, `currency` TEXT, `occurredAt` INTEGER NOT NULL, `note` TEXT NOT NULL, `sourceCheckinId` TEXT, `updatedAt` INTEGER NOT NULL, `deviceId` TEXT NOT NULL, `deletedAt` INTEGER, PRIMARY KEY(`id`))")
        legacy.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
        legacy.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'bae3087cca21f00773b108911b6a1f34')")
        legacy.execSQL("PRAGMA user_version = 5")
        legacy.execSQL(
            "INSERT INTO cards (id,name,number,carrier,ussdCode,regionIso,tolerance,note,status,updatedAt,deviceId) " +
                "VALUES ('old-card','旧库卡',NULL,NULL,NULL,'HK','MID','','ACTIVE',123,'dev')",
        )
        legacy.execSQL(
            "INSERT INTO expenses (id,cardId,category,amount,currency,occurredAt,note,updatedAt,deviceId) " +
                "VALUES ('old-expense','old-card','PURCHASE',88.0,'HKD',456,'',456,'dev')",
        )
        legacy.close()

        val db = Room.databaseBuilder(ctx, EsimDatabase::class.java, name)
            .addMigrations(EsimDatabase.MIGRATION_4_5)
            .build()
        try {
            val card = db.cardDao().getById("old-card")
            assertEquals("旧库卡", card?.name)
            assertEquals(123L, card?.updatedAt)
            val expense = db.expenseDao().byId("old-expense")
            assertEquals(88.0, expense?.amount)
            assertEquals("HKD", expense?.currency)
        } finally {
            db.close()
            ctx.deleteDatabase(name)
        }
    }
}
