package io.github.wzc666.esimkeeper.data.sync

import io.github.wzc666.esimkeeper.data.db.CardEntity
import io.github.wzc666.esimkeeper.data.db.CheckinEntity
import io.github.wzc666.esimkeeper.data.db.RuleEntity

/** 历史 tombstone 回填：保留本地删除/归档语义，其余字段优先远端较新版本。 */
fun CardEntity.backfilledTombstone(remote: CardRow?, now: Long): CardEntity {
    val base = if (remote != null && remote.updatedAt >= updatedAt) remote.toEntity() else this
    return base.copy(
        status = this.status,
        archivedAt = this.archivedAt,
        deletedAt = this.deletedAt,
        updatedAt = maxOf(now, (remote?.updatedAt ?: 0L) + 1),
    )
}

fun RuleEntity.backfilledTombstone(remote: RuleRow?, now: Long): RuleEntity {
    val base = if (remote != null && remote.updatedAt >= updatedAt) remote.toEntity() else this
    return base.copy(
        deletedAt = this.deletedAt,
        updatedAt = maxOf(now, (remote?.updatedAt ?: 0L) + 1),
    )
}

fun CheckinEntity.backfilledTombstone(remote: CheckinRow?, now: Long): CheckinEntity {
    val base = if (remote != null && remote.updatedAt >= updatedAt) remote.toEntity() else this
    return base.copy(
        revokedAt = this.revokedAt,
        updatedAt = maxOf(now, (remote?.updatedAt ?: 0L) + 1),
    )
}
