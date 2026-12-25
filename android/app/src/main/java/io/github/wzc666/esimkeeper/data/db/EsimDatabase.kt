package io.github.wzc666.esimkeeper.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CardEntity::class,
        RuleEntity::class,
        CheckinEntity::class,
        BindingEntity::class,
        SimLinkEntity::class,
        NotificationLogEntity::class,
        ExpenseEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class EsimDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao
    abstract fun ruleDao(): RuleDao
    abstract fun checkinDao(): CheckinDao
    abstract fun bindingDao(): BindingDao
    abstract fun simLinkDao(): SimLinkDao
    abstract fun notificationDao(): NotificationDao
    abstract fun expenseDao(): ExpenseDao

    companion object {
        /** v4→v5：卡类型 + 费用账本；历史充值回填为 auto-<checkinId> 费用。 */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN cardKind TEXT")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expenses` (
                      `id` TEXT NOT NULL,
                      `cardId` TEXT,
                      `category` TEXT NOT NULL,
                      `amount` REAL NOT NULL,
                      `currency` TEXT,
                      `occurredAt` INTEGER NOT NULL,
                      `note` TEXT NOT NULL,
                      `sourceCheckinId` TEXT,
                      `updatedAt` INTEGER NOT NULL,
                      `deviceId` TEXT NOT NULL,
                      `deletedAt` INTEGER,
                      PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO expenses
                      (id, cardId, category, amount, currency, occurredAt, note, sourceCheckinId, updatedAt, deviceId, deletedAt)
                    SELECT 'auto-' || id, cardId, 'RECHARGE', amount, NULL, occurredAt, note, id, updatedAt, deviceId, revokedAt
                    FROM checkins WHERE kind = 'RECHARGE' AND amount IS NOT NULL AND amount > 0
                    """.trimIndent(),
                )
            }
        }
    }
}
