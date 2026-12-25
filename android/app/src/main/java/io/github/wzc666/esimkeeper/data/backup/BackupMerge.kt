package io.github.wzc666.esimkeeper.data.backup

import io.github.wzc666.esimkeeper.data.sync.BindingRow
import io.github.wzc666.esimkeeper.data.sync.CardRow
import io.github.wzc666.esimkeeper.data.sync.CheckinRow
import io.github.wzc666.esimkeeper.data.sync.ExpenseRow
import io.github.wzc666.esimkeeper.data.sync.RuleRow

enum class BackupImportMode { FILL_MISSING, OVERWRITE }

/** 五张云同步表的行快照（备份/本机/云端共用；sim_links 不参与）。 */
data class BackupSnapshot(
    val cards: List<CardRow> = emptyList(),
    val rules: List<RuleRow> = emptyList(),
    val checkins: List<CheckinRow> = emptyList(),
    val bindings: List<BindingRow> = emptyList(),
    val expenses: List<ExpenseRow> = emptyList(),
)

data class PlannedWrite(val table: String, val row: Any)

data class BackupImportPlan(
    val writes: List<PlannedWrite>,
    /** 来自备份被写入/覆盖的条数 */
    val writeCount: Int,
    /** 备份外记录写成删除标记的条数（仅覆盖模式） */
    val deleteCount: Int,
)

data class BackupImportPreview(val writeCount: Int, val deleteCount: Int)
data class BackupImportResult(val written: Int, val deleted: Int)

class BackupImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

object BackupMerger {
    fun plan(
        backup: BackupSnapshot,
        local: BackupSnapshot,
        remote: BackupSnapshot?,
        mode: BackupImportMode,
        nowMillis: Long,
        includeExpenses: Boolean = true,
    ): BackupImportPlan = when (mode) {
        BackupImportMode.FILL_MISSING -> fillMissing(backup, local, remote, includeExpenses)
        BackupImportMode.OVERWRITE -> overwrite(backup, local, remote, nowMillis, includeExpenses)
    }

    private fun fillMissing(
        backup: BackupSnapshot,
        local: BackupSnapshot,
        remote: BackupSnapshot?,
        includeExpenses: Boolean,
    ): BackupImportPlan {
        val writes = mutableListOf<PlannedWrite>()

        fun <T : Any> addMissing(table: String, backupRows: List<T>, localRows: List<T>, remoteRows: List<T>, id: (T) -> String) {
            val existing = HashSet<String>()
            localRows.forEach { existing.add(id(it)) }
            remoteRows.forEach { existing.add(id(it)) }
            for (row in backupRows) {
                val rid = id(row)
                if (existing.add(rid)) writes.add(PlannedWrite(table, row))
            }
        }

        addMissing("cards", backup.cards, local.cards, remote?.cards.orEmpty()) { it.id }
        addMissing("rules", backup.rules, local.rules, remote?.rules.orEmpty()) { it.id }
        addMissing("checkins", backup.checkins, local.checkins, remote?.checkins.orEmpty()) { it.id }
        addMissing("bindings", backup.bindings, local.bindings, remote?.bindings.orEmpty()) { it.id }
        if (includeExpenses) {
            addMissing("expenses", backup.expenses, local.expenses, remote?.expenses.orEmpty()) { it.id }
        }
        return BackupImportPlan(writes, writes.size, 0)
    }

    private fun overwrite(
        backup: BackupSnapshot,
        local: BackupSnapshot,
        remote: BackupSnapshot?,
        nowMillis: Long,
        includeExpenses: Boolean,
    ): BackupImportPlan {
        val writes = mutableListOf<PlannedWrite>()
        var writeCount = 0
        var deleteCount = 0

        fun winningTs(localTs: Long?, remoteTs: Long?): Long {
            var t = nowMillis
            if (localTs != null) t = maxOf(t, localTs + 1)
            if (remoteTs != null) t = maxOf(t, remoteTs + 1)
            return t
        }

        fun <T : Any> mergeTable(
            table: String,
            backupRows: List<T>,
            localRows: List<T>,
            remoteRows: List<T>,
            id: (T) -> String,
            updatedAt: (T) -> Long,
            isTombstoned: (T) -> Boolean,
            withUpdatedAt: (T, Long) -> T,
            tombstone: (T, Long) -> T,
        ) {
            val localById = localRows.associateBy(id)
            val remoteById = remoteRows.associateBy(id)
            val uniqueBackup = backupRows.distinctBy(id)
            val backupIds = uniqueBackup.map(id).toSet()

            for (b in uniqueBackup) {
                val bid = id(b)
                val ts = winningTs(localById[bid]?.let(updatedAt), remoteById[bid]?.let(updatedAt))
                writes.add(PlannedWrite(table, withUpdatedAt(b, ts)))
                writeCount++
            }
            val missingIds = (localById.keys + remoteById.keys).filter { it !in backupIds }.distinct()
            for (mid in missingIds) {
                val l = localById[mid]
                val r = remoteById[mid]
                // 当前状态 = updatedAt 较新的版本（相同取本机）
                val current = when {
                    l == null -> r ?: continue
                    r == null -> l
                    updatedAt(l) >= updatedAt(r) -> l
                    else -> r
                }
                // 已经是删除/撤销状态：跳过，不重写标记、不计数
                if (isTombstoned(current)) continue
                val ts = winningTs(l?.let(updatedAt), r?.let(updatedAt))
                writes.add(PlannedWrite(table, tombstone(current, ts)))
                deleteCount++
            }
        }

        mergeTable(
            "cards", backup.cards, local.cards, remote?.cards.orEmpty(),
            { it.id }, { it.updatedAt }, { it.deletedAt != null },
            { r, t -> r.copy(updatedAt = t) },
            { r, t -> r.copy(deletedAt = t, updatedAt = t) },
        )
        mergeTable(
            "rules", backup.rules, local.rules, remote?.rules.orEmpty(),
            { it.id }, { it.updatedAt }, { it.deletedAt != null },
            { r, t -> r.copy(updatedAt = t) },
            { r, t -> r.copy(deletedAt = t, updatedAt = t) },
        )
        mergeTable(
            "checkins", backup.checkins, local.checkins, remote?.checkins.orEmpty(),
            { it.id }, { it.updatedAt }, { it.revokedAt != null },
            { r, t -> r.copy(updatedAt = t) },
            { r, t -> r.copy(revokedAt = t, updatedAt = t) },
        )
        mergeTable(
            "bindings", backup.bindings, local.bindings, remote?.bindings.orEmpty(),
            { it.id }, { it.updatedAt }, { it.deletedAt != null },
            { r, t -> r.copy(updatedAt = t) },
            { r, t -> r.copy(deletedAt = t, updatedAt = t) },
        )
        if (includeExpenses) {
            mergeTable(
                "expenses", backup.expenses, local.expenses, remote?.expenses.orEmpty(),
                { it.id }, { it.updatedAt }, { it.deletedAt != null },
                { r, t -> r.copy(updatedAt = t) },
                { r, t -> r.copy(deletedAt = t, updatedAt = t) },
            )
        }
        return BackupImportPlan(writes, writeCount, deleteCount)
    }
}
