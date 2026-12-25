import { describe, expect, it } from "bun:test"
import {
  digestText,
  evaluateCard,
  isBeijingMorningRun,
  planReminders,
  reminderText,
  todayIn,
  zoneOf,
  type CardRowTs,
  type CheckinRowTs,
  type RuleRowTs,
} from "../src/digest"

// 固定时刻：2026-11-22T16:30:00Z（香港已是 11-23 00:30）
const NOW = new Date("2026-11-22T16:30:00Z")

function card(p: Partial<CardRowTs> = {}): CardRowTs {
  return {
    id: "c1",
    name: "测试卡",
    regionIso: "HK",
    tolerance: "MID",
    status: "ACTIVE",
    deletedAt: null,
    zeroBalanceSinceEpochDay: null,
    ...p,
  }
}

function rule(p: Partial<RuleRowTs> = {}): RuleRowTs {
  return {
    id: "r1",
    cardId: "c1",
    type: "RECHARGE",
    cycleDays: null,
    expiryEpochDay: null,
    activateDeadlineEpochDay: null,
    balanceMin: null,
    zeroBalanceMonths: null,
    windowDays: 365,
    baselineUnknown: 0,
    ...p,
  }
}

describe("todayIn / zoneOf", () => {
  it("同一时刻香港日历日先于 UTC", () => {
    const hkDay = Math.floor(Date.parse("2026-11-23T00:00:00Z") / 86400000)
    const utcDay = Math.floor(Date.parse("2026-11-22T00:00:00Z") / 86400000)
    expect(todayIn(NOW, zoneOf("HK"))).toBe(hkDay)
    expect(todayIn(NOW, "UTC")).toBe(utcDay)
  })
})

function checkin(p: Partial<CheckinRowTs> = {}): CheckinRowTs {
  return {
    id: "k1",
    cardId: "c1",
    ruleId: null,
    kind: "ACTIVITY",
    occurredAt: 0,
    newBalance: null,
    revokedAt: null,
    ...p,
  }
}

describe("evaluateCard", () => {
  it("RECHARGE 到期日直接算剩余", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const c = card()
    const r = rule({ expiryEpochDay: today + 4 })
    expect(evaluateCard(c, [r], [], NOW)).toBe(4)
  })

  it("ACTIVITY 从最近未撤销活动打卡起算", () => {
    const zone = zoneOf("HK")
    const lastDay = todayIn(NOW, zone) - 10
    const lastMs = Date.parse(new Date(lastDay * 86400000).toISOString())
    const c = card()
    const r = rule({ type: "ACTIVITY", cycleDays: 90, windowDays: 90 })
    const ks = [
      checkin({ occurredAt: lastMs }),
      checkin({ id: "k2", occurredAt: lastMs + 5000, revokedAt: 999 }), // 已撤销不参与
    ]
    expect(evaluateCard(c, [r], ks, NOW)).toBe(80)
  })

  it("ACTIVITY 无打卡 → 基线未知(null)", () => {
    const c = card()
    const r = rule({ type: "ACTIVITY", cycleDays: 90 })
    expect(evaluateCard(c, [r], [], NOW)).toBe(null)
  })

  it("ACTIVITY 无打卡但有保守起算日 → 按起算日最坏情况倒计时", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const c = card()
    const r = rule({ type: "ACTIVITY", cycleDays: 80, expiryEpochDay: today - 30 })
    expect(evaluateCard(c, [r], [], NOW)).toBe(50)
  })

  it("BALANCE_MIN 余额击穿下限 → 0", () => {
    const c = card()
    const r = rule({ type: "BALANCE_MIN", balanceMin: 20, expiryEpochDay: null })
    const ks = [
      checkin({ kind: "RECHARGE", occurredAt: 1000, newBalance: 5 }),
    ]
    expect(evaluateCard(c, [r], ks, NOW)).toBe(0)
  })

  it("ACTIVATE_BY 已激活则不参与", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const c = card()
    const r = rule({ type: "ACTIVATE_BY", activateDeadlineEpochDay: today + 1 })
    expect(evaluateCard(c, [r], [], NOW)).toBe(1)
    const ks = [checkin({ ruleId: "r1" })]
    expect(evaluateCard(c, [r], ks, NOW)).toBe(null)
  })
})

describe("planReminders", () => {
  it("剩4天(≤7)入列；剩8天不入列；首轮与非首轮都提醒", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const c = card()
    const inWindow = rule({ expiryEpochDay: today + 4 })
    const outWindow = rule({ expiryEpochDay: today + 8 })
    for (const first of [true, false]) {
      const rem = planReminders([c], [inWindow, outWindow], [], NOW, first)
      expect(rem.length).toBe(1)
      expect(rem[0].cardName).toBe("测试卡")
      expect(rem[0].daysLeft).toBe(4)
      expect(rem[0].overdueDays).toBeUndefined()
    }
  })

  it("窗口外(>7天)不提醒", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const rem = planReminders([card()], [rule({ expiryEpochDay: today + 8 })], [], NOW, true)
    expect(rem.length).toBe(0)
  })

  it("到期当天仍每天 3 次提醒；逾期仅每日首轮提醒", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const overdueRule = rule({ expiryEpochDay: today - 1 })
    expect(planReminders([card()], [overdueRule], [], NOW, false).length).toBe(0)
    expect(planReminders([card()], [overdueRule], [], NOW, true).map((r) => r.daysLeft)).toEqual([-1])

    const dueToday = rule({ expiryEpochDay: today })
    expect(planReminders([card()], [dueToday], [], NOW, true).map((r) => r.daysLeft)).toEqual([0])
    expect(planReminders([card()], [dueToday], [], NOW, false).map((r) => r.daysLeft)).toEqual([0])
  })

  it("逾期边界：1 天、30 天首轮提醒；31 天不提醒", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    for (const d of [1, 30]) {
      const rem = planReminders([card()], [rule({ expiryEpochDay: today - d })], [], NOW, true)
      expect(rem.map((r) => r.daysLeft)).toEqual([-d])
    }
    expect(planReminders([card()], [rule({ expiryEpochDay: today - 31 })], [], NOW, true).length).toBe(0)
  })

  it("逾期提醒只覆盖 RECHARGE 与 ACTIVITY", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const ks = [checkin({ occurredAt: Date.parse("2026-01-01T00:00:00Z") })]
    const oneTime = rule({ type: "ONE_TIME", expiryEpochDay: today - 5 })
    const activate = rule({ type: "ACTIVATE_BY", activateDeadlineEpochDay: today - 5 })
    expect(planReminders([card()], [oneTime], [], NOW, true).length).toBe(0)
    expect(planReminders([card()], [activate], [], NOW, true).length).toBe(0)

    const activity = rule({ type: "ACTIVITY", cycleDays: 10, expiryEpochDay: today - 20 })
    const act = planReminders([card()], [activity], ks, NOW, true)
    expect(act.length).toBe(1)
    expect(act[0].daysLeft).toBeLessThan(0)
    expect(-act[0].daysLeft).toBeGreaterThanOrEqual(1)
    expect(-act[0].daysLeft).toBeLessThanOrEqual(30)
  })

  it("同卡临期 + 逾期：一张卡一条，首轮附逾期信息，非首轮只报临期", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const overdue = rule({ id: "old", expiryEpochDay: today - 5 })
    const upcoming = rule({ id: "new", expiryEpochDay: today + 3 })
    const morning = planReminders([card()], [overdue, upcoming], [], NOW, true)
    expect(morning).toHaveLength(1)
    expect(morning[0].daysLeft).toBe(3)
    expect(morning[0].overdueDays).toBe(5)
    expect(reminderText(morning[0])).toBe("剩 3 天（另有规则已逾期 5 天）")
    expect(digestText(morning, NOW)).toContain("测试卡 剩 3 天（另有规则已逾期 5 天）")

    const afternoon = planReminders([card()], [overdue, upcoming], [], NOW, false)
    expect(afternoon).toHaveLength(1)
    expect(afternoon[0].daysLeft).toBe(3)
    expect(afternoon[0].overdueDays).toBeUndefined()
  })

  it("单条逾期规则不吞掉同卡其他未逾期规则", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const overdue = rule({ id: "old", expiryEpochDay: today - 30 })
    const upcoming = rule({ id: "new", expiryEpochDay: today + 3 })
    const rem = planReminders([card()], [overdue, upcoming], [], NOW, false)
    expect(rem).toHaveLength(1)
    expect(rem[0].daysLeft).toBe(3)
  })

  it("evaluateCard 默认仍保留逾期负数（UI/诊断口径）", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    expect(evaluateCard(card(), [rule({ expiryEpochDay: today - 2 })], [], NOW)).toBe(-2)
    expect(
      evaluateCard(card(), [rule({ expiryEpochDay: today - 2 })], [], NOW, { skipOverdue: true }),
    ).toBe(null)
  })

  it("草稿/软删/归档卡不提醒（含逾期）", () => {
    const today = todayIn(NOW, zoneOf("HK"))
    const cards = [
      card({ id: "d1", status: "DRAFT" }),
      card({ id: "d2", deletedAt: 1 }),
      card({ id: "d3", status: "ARCHIVED" }),
    ]
    const rules = [
      rule({ cardId: "d1", expiryEpochDay: today - 2 }),
      rule({ cardId: "d2", expiryEpochDay: today + 1 }),
      rule({ cardId: "d3", expiryEpochDay: today - 2 }),
    ]
    expect(planReminders(cards, rules, [], NOW, true).length).toBe(0)
  })
})

describe("isBeijingMorningRun", () => {
  it("北京 08:00（UTC 0）为首轮；14:00/20:00（UTC 6/12）不是", () => {
    expect(isBeijingMorningRun(Date.parse("2026-11-23T00:00:00Z"))).toBe(true)
    expect(isBeijingMorningRun(Date.parse("2026-11-23T06:00:00Z"))).toBe(false)
    expect(isBeijingMorningRun(Date.parse("2026-11-23T12:00:00Z"))).toBe(false)
  })
})

describe("digestText", () => {
  it("脱敏：仅卡名+天数，聚合一条", () => {
    const text = digestText(
      [
        { cardId: "c1", cardName: "测试卡", daysLeft: 0 },
        { cardId: "c2", cardName: "TESTHK", daysLeft: 3 },
      ],
      NOW,
    )
    expect(text).toContain("测试卡 今日到期")
    expect(text).toContain("TESTHK 剩 3 天")
    expect(text).toContain("保号提醒")
    expect(digestText([], NOW)).toBe("")
    const mixed = digestText([{ cardId: "c3", cardName: "混合卡", daysLeft: 3, overdueDays: 5 }], NOW)
    expect(mixed).toContain("混合卡 剩 3 天（另有规则已逾期 5 天）")
  })
})
