package io.github.wzc666.esimkeeper.data.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.Query
import androidx.room3.Upsert

@Dao
interface CardDao {
    @Upsert
    suspend fun upsert(card: CardEntity)

    /** 看板列表：档案库为唯一来源——软删与归档之外全返回（含草稿，置顶待确认） */
    @Query("SELECT * FROM cards WHERE deletedAt IS NULL AND status != 'ARCHIVED'")
    suspend fun listForDashboard(): List<CardEntity>

    /** 已归档（可恢复），最近归档在前 */
    @Query("SELECT * FROM cards WHERE deletedAt IS NULL AND status = 'ARCHIVED' ORDER BY archivedAt DESC")
    suspend fun archived(): List<CardEntity>

    /** 恢复为正式；推进 updatedAt 让恢复状态上行 */
    @Query("UPDATE cards SET status = 'ACTIVE', archivedAt = NULL, updatedAt = :ts WHERE id = :id")
    suspend fun restore(id: String, ts: Long)

    /** 同步快照：全量（含软删/草稿/归档） */
    @Query("SELECT * FROM cards")
    suspend fun allForSync(): List<CardEntity>
    @Query("SELECT * FROM cards WHERE id = :id AND deletedAt IS NULL")
    suspend fun getById(id: String): CardEntity?

    /** 费用选择器：含归档，不含草稿与软删 */
    @Query("SELECT * FROM cards WHERE deletedAt IS NULL AND status != 'DRAFT' ORDER BY status ASC, name ASC")
    suspend fun listAllCards(): List<CardEntity>

    @Query("UPDATE cards SET deletedAt = :ts, updatedAt = :ts WHERE id = :id")
    suspend fun softDelete(id: String, ts: Long)

    @Query("UPDATE cards SET status = :status, archivedAt = :ts, updatedAt = :ts WHERE id = :id")
    suspend fun setStatus(id: String, status: String, ts: Long?)

    @Query("DELETE FROM cards")
    suspend fun clearAll()
}
@Dao
interface RuleDao {
    @Upsert
    suspend fun upsertAll(rules: List<RuleEntity>)

    @Query("SELECT * FROM rules WHERE cardId = :cardId AND deletedAt IS NULL")
    suspend fun byCard(cardId: String): List<RuleEntity>
    @Query("SELECT * FROM rules WHERE id = :id")
    suspend fun byId(id: String): RuleEntity?

    @Query("SELECT * FROM rules")
    suspend fun allForSync(): List<RuleEntity>

    @Query("UPDATE rules SET deletedAt = :ts, updatedAt = :ts WHERE id = :id")
    suspend fun softDelete(id: String, ts: Long)

    @Query("DELETE FROM rules")
    suspend fun clearAll()
}
@Dao
interface CheckinDao {
    @Insert
    suspend fun insert(c: CheckinEntity)

    @Upsert
    suspend fun upsert(c: CheckinEntity)

    @Query("SELECT MAX(occurredAt) FROM checkins WHERE cardId = :cardId AND kind = 'ACTIVITY' AND revokedAt IS NULL")
    suspend fun latestActivityAt(cardId: String): Long?

    @Query(
        "SELECT * FROM checkins WHERE cardId = :cardId AND kind = 'RECHARGE' AND newBalance IS NOT NULL " +
            "AND revokedAt IS NULL ORDER BY occurredAt DESC LIMIT 1"
    )
    suspend fun latestBalanceCheckin(cardId: String): CheckinEntity?

    /** ACTIVATE_BY 的「已激活」判定：该规则存在未撤销打卡 */
    @Query("SELECT COUNT(*) FROM checkins WHERE ruleId = :ruleId AND revokedAt IS NULL")
    suspend fun countForRule(ruleId: String): Int

    /** 历史含已撤销记录（UI 标注；倒计时类查询仍排除撤销） */
    @Query("SELECT * FROM checkins WHERE cardId = :cardId ORDER BY occurredAt DESC")
    suspend fun history(cardId: String): List<CheckinEntity>

    @Query("SELECT * FROM checkins WHERE id = :id")
    suspend fun byId(id: String): CheckinEntity?

    @Query("UPDATE checkins SET revokedAt = :ts, updatedAt = :ts WHERE id = :id")
    suspend fun revoke(id: String, ts: Long)

    @Query("SELECT * FROM checkins")
    suspend fun allForSync(): List<CheckinEntity>

    @Query("DELETE FROM checkins")
    suspend fun clearAll()
}

@Dao
interface BindingDao {
    @Upsert
    suspend fun upsert(b: BindingEntity)

    @Query("SELECT * FROM bindings WHERE cardId = :cardId AND deletedAt IS NULL")
    suspend fun byCard(cardId: String): List<BindingEntity>

    @Query("SELECT * FROM bindings WHERE id = :id")
    suspend fun byId(id: String): BindingEntity?

    @Query("UPDATE bindings SET status = :status, handledAt = :ts, updatedAt = :ts WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, ts: Long)

    @Query("UPDATE bindings SET deletedAt = :ts, updatedAt = :ts WHERE id = :id")
    suspend fun softDelete(id: String, ts: Long)

    @Query("SELECT * FROM bindings")
    suspend fun allForSync(): List<BindingEntity>

    @Query("DELETE FROM bindings")
    suspend fun clearAll()
}

@Dao
interface SimLinkDao {
    @Upsert
    suspend fun upsert(l: SimLinkEntity)

    @Query("SELECT * FROM sim_links")
    suspend fun all(): List<SimLinkEntity>

    /** 详情页跳系统设置用：该档案关联的设备 SIM */
    @Query("SELECT * FROM sim_links WHERE cardId = :cardId LIMIT 1")
    suspend fun byCard(cardId: String): SimLinkEntity?
}

@Dao
interface NotificationDao {
    @Insert(onConflict = androidx.room3.OnConflictStrategy.IGNORE)
    suspend fun insert(log: NotificationLogEntity)

    @Query("SELECT * FROM notification_log WHERE day = :day")
    suspend fun notifiedToday(day: Long): List<NotificationLogEntity>
}

@Dao
interface ExpenseDao {
    @Upsert
    suspend fun upsert(e: ExpenseEntity)

    @Query("SELECT * FROM expenses WHERE deletedAt IS NULL ORDER BY occurredAt DESC")
    suspend fun allActive(): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE cardId = :cardId AND deletedAt IS NULL ORDER BY occurredAt DESC")
    suspend fun byCard(cardId: String): List<ExpenseEntity>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun byId(id: String): ExpenseEntity?

    @Query("SELECT * FROM expenses WHERE sourceCheckinId = :checkinId LIMIT 1")
    suspend fun bySourceCheckin(checkinId: String): ExpenseEntity?

    @Query("SELECT * FROM expenses")
    suspend fun allForSync(): List<ExpenseEntity>

    @Query("UPDATE expenses SET deletedAt = :ts, updatedAt = :ts WHERE id = :id")
    suspend fun softDelete(id: String, ts: Long)

    @Query("DELETE FROM expenses")
    suspend fun clearAll()
}
