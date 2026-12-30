package io.github.wzc666.esimkeeper.data.notify

import kotlinx.serialization.Serializable

/** 服务端 /notifications 单条（worker/src/app-notify.ts）。 */
@Serializable
data class AppNotification(
    val id: String,
    val cardId: String? = null,
    val kind: String = "REMINDER",
    val title: String,
    val body: String,
    val daysLeft: Int? = null,
    val createdAt: Long = 0,
)

@Serializable
data class NotificationFeed(
    val notifications: List<AppNotification> = emptyList(),
    val maxCreatedAt: Long = 0,
    val serverTime: Long = 0,
)
