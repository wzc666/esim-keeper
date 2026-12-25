import { describe, expect, it } from "bun:test"
import {
  emailDraftNotification,
  notificationVisible,
  purgedCardIds,
  reminderNotifications,
} from "../src/app-notify"
import { daysText, digestText } from "../src/digest"

const NOW = new Date("2026-11-22T16:30:00Z")

describe("purgedCardIds", () => {
  it("归档/软删卡与规则 tombstone 触发清理", () => {
    expect(
      purgedCardIds([
        { table: "cards", row: { id: "c1", status: "ARCHIVED", deletedAt: null } },
        { table: "cards", row: { id: "c2", status: "ACTIVE", deletedAt: 123 } },
        { table: "rules", row: { id: "r1", cardId: "c3", deletedAt: 456 } },
      ]),
    ).toEqual(["c1", "c2", "c3"])
  })

  it("普通更新/活跃规则不清理", () => {
    expect(
      purgedCardIds([
        { table: "cards", row: { id: "c1", status: "ACTIVE", deletedAt: null } },
        { table: "rules", row: { id: "r1", cardId: "c1", deletedAt: null } },
        { table: "checkins", row: { id: "k1", cardId: "c1" } },
      ]),
    ).toEqual([])
  })

  it("同一卡多条记录去重", () => {
    expect(
      purgedCardIds([
        { table: "cards", row: { id: "c1", status: "ARCHIVED" } },
        { table: "rules", row: { cardId: "c1", deletedAt: 1 } },
      ]),
    ).toEqual(["c1"])
  })
})

describe("notificationVisible", () => {
  const base = { cardId: "c1", cardStatus: "ACTIVE", cardDeletedAt: null }

  it("ACTIVE 卡通知可见", () => {
    expect(notificationVisible(base)).toBe(true)
  })

  it("归档/软删卡通知拦截", () => {
    expect(notificationVisible({ ...base, cardStatus: "ARCHIVED" })).toBe(false)
    expect(notificationVisible({ ...base, cardDeletedAt: 123 })).toBe(false)
  })

  it("草稿卡保留（邮件草稿通知依赖）", () => {
    expect(notificationVisible({ ...base, cardStatus: "DRAFT" })).toBe(true)
  })

  it("卡片已不存在或通知无卡 ID", () => {
    expect(notificationVisible({ ...base, cardStatus: null })).toBe(false)
    expect(notificationVisible({ cardId: null, cardStatus: null, cardDeletedAt: null })).toBe(true)
  })
})

describe("daysText", () => {
  it("与 TG 摘要同一措辞", () => {
    expect(daysText(-2)).toBe("已逾期 2 天")
    expect(daysText(0)).toBe("今日到期")
    expect(daysText(7)).toBe("剩 7 天")
  })
})

describe("reminderNotifications", () => {
  it("逾期提醒与临期附逾期说明共用同一文案", () => {
    const morning = reminderNotifications(
      [
        { cardId: "c1", cardName: "混合卡", daysLeft: 3, overdueDays: 5 },
        { cardId: "c2", cardName: "逾期卡", daysLeft: -7 },
      ],
      NOW,
    )
    expect(morning[0].body).toContain("剩 3 天（另有规则已逾期 5 天）")
    expect(morning[1].body).toContain("已逾期 7 天")
    expect(morning[0].id).toBe(`rem-c1-${Math.floor(NOW.getTime() / 86400000)}`)
  })

  it("同一批提醒每卡一条，id 同日稳定（3 次 cron 不堆叠）", () => {
    const reminders = [
      { cardId: "c1", cardName: "测试卡", daysLeft: 0 },
      { cardId: "c2", cardName: "TESTHK", daysLeft: 3 },
    ]
    const a = reminderNotifications(reminders, NOW)
    const b = reminderNotifications(reminders, new Date(NOW.getTime() + 6 * 3600_000))
    expect(a).toHaveLength(2)
    expect(a.map((n) => n.id)).toEqual(b.map((n) => n.id))
    expect(a[0].id).toBe(`rem-c1-${Math.floor(NOW.getTime() / 86400000)}`)
    expect(a[0].body).toBe("测试卡：今日到期")
    expect(a[1].body).toBe("TESTHK：剩 3 天")
    // 与 TG 摘要同一天数措辞
    expect(digestText(reminders, NOW)).toContain("TESTHK 剩 3 天")
  })

  it("逾期文案一致", () => {
    const [n] = reminderNotifications([{ cardId: "c1", cardName: "A", daysLeft: -2 }], NOW)
    expect(n.body).toBe("A：已逾期 2 天")
    expect(n.daysLeft).toBe(-2)
  })
})

describe("emailDraftNotification", () => {
  it("脱敏 + 点击目标为草稿卡", () => {
    const n = emailDraftNotification("card-9", ["HK$50"], ["2026-11-25"], NOW)
    expect(n.kind).toBe("EMAIL_DRAFT")
    expect(n.cardId).toBe("card-9")
    expect(n.title).toContain("收到续费邮件")
    expect(n.body).toContain("HK$50")
    expect(n.body).toContain("2026-11-25")
  })

  it("未识别字段兜底", () => {
    const n = emailDraftNotification("card-9", [], [], NOW)
    expect(n.body).toContain("金额 未识别")
    expect(n.body).toContain("到期 未识别")
  })
})
