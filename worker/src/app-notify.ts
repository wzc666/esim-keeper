/**
 * App 通知栏投递（与 TG 同一提醒批次、同一文案口径）。
 * cron 落 D1 app_notifications，App 后台轮询 /notifications 后发系统通知。
 */

import { reminderText, type Reminder } from "./digest"

export interface AppNotification {
  /** 同日同卡稳定 id：cron 每天 3 次只留一条，避免通知栏堆叠 */
  id: string
  cardId: string | null
  kind: "REMINDER" | "EMAIL_DRAFT"
  title: string
  body: string
  daysLeft: number | null
  createdAt: number
}

/** 保留天数：App 长期离线回来仍能补收；cron 每次清理 */
export const NOTIFICATION_RETENTION_DAYS = 30

/**
 * 排队通知对当前卡状态是否仍可见。
 * 归档/软删后即使通知已落 D1 也不再下发；草稿卡（邮件草稿通知）仍需可见。
 */
export function notificationVisible(n: {
  cardId: string | null
  cardStatus: string | null
  cardDeletedAt: number | null
}): boolean {
  if (n.cardId == null) return true
  return n.cardStatus != null && n.cardDeletedAt == null && n.cardStatus !== "ARCHIVED"
}

/**
 * 归档/删除行或规则 tombstone 上行后，需要清除该卡未消费的排队通知。
 * 返回去重后的 cardId；规则删除只清该规则所属卡（同卡其他规则仍由下轮 cron 重新评估）。
 */
export function purgedCardIds(
  records: { table: string; row: Record<string, unknown> }[],
): string[] {
  const ids = new Set<string>()
  for (const rec of records) {
    const row = rec.row
    if (rec.table === "cards") {
      const id = typeof row.id === "string" ? row.id : ""
      if (id && (row.status === "ARCHIVED" || row.deletedAt != null)) ids.add(id)
    } else if (rec.table === "rules" && row.deletedAt != null) {
      const cardId = typeof row.cardId === "string" ? row.cardId : ""
      if (cardId) ids.add(cardId)
    }
  }
  return [...ids]
}

/** 同一批 planReminders → 每卡一条通知（脱敏：仅卡名 + 天数） */
export function reminderNotifications(reminders: Reminder[], now: Date): AppNotification[] {
  const day = Math.floor(now.getTime() / 86400000)
  return reminders.map((r) => ({
    id: `rem-${r.cardId}-${day}`,
    cardId: r.cardId,
    kind: "REMINDER",
    title: "eSIM 管家 · 保号提醒",
    body: `${r.cardName}：${reminderText(r)}`,
    daysLeft: r.daysLeft,
    createdAt: now.getTime(),
  }))
}

/** 邮件转发录入成功 → 与 TG 即时通知同内容，点击直达草稿卡 */
export function emailDraftNotification(
  cardId: string,
  amounts: string[],
  dates: string[],
  now: Date,
): AppNotification {
  return {
    id: `email-${cardId}`,
    cardId,
    kind: "EMAIL_DRAFT",
    title: "eSIM 管家 · 收到续费邮件",
    body:
      `金额 ${amounts.join("、") || "未识别"} · 到期 ${dates.join("、") || "未识别"}\n` +
      `已存为草稿，点击转为充值打卡`,
    daysLeft: null,
    createdAt: now.getTime(),
  }
}
