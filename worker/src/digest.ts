/**
 * 服务端到期评估与摘要聚合（镜像 Kotlin RuleEngine/ReminderPlanner 语义）。
 * 纯函数：D1 行 → 待提醒行 → 单条脱敏摘要。
 */

export interface CardRowTs {
  id: string
  name: string
  regionIso: string | null
  tolerance: string
  status: string
  deletedAt: number | null
  zeroBalanceSinceEpochDay: number | null
}

export interface RuleRowTs {
  id: string
  cardId: string
  type: string
  cycleDays: number | null
  expiryEpochDay: number | null
  activateDeadlineEpochDay: number | null
  balanceMin: number | null
  zeroBalanceMonths: number | null
  windowDays: number | null
  baselineUnknown: number
}

export interface CheckinRowTs {
  id: string
  cardId: string
  ruleId: string | null
  kind: string
  occurredAt: number
  newBalance: number | null
  revokedAt: number | null
}

export interface Reminder {
  cardId: string
  cardName: string
  /** 正值 = 临期剩余天数；负值 = 仅逾期规则时的已逾期天数 */
  daysLeft: number
  /** 同卡另有 RECHARGE/ACTIVITY 规则逾期（1..30 天）时，最大逾期天数；仅每日首轮携带 */
  overdueDays?: number
}

// 与 Android 侧一致的地区→时区（小表即可；未知地区回退 UTC）
const ZONES: Record<string, string> = {
  HK: "Asia/Hong_Kong",
  CN: "Asia/Shanghai",
  MO: "Asia/Macau",
  TW: "Asia/Taipei",
  JP: "Asia/Tokyo",
  SG: "Asia/Singapore",
  PH: "Asia/Manila",
  GB: "Europe/London",
  US: "America/New_York",
  AU: "Australia/Sydney",
  DE: "Europe/Berlin",
  FR: "Europe/Paris",
}

export function zoneOf(iso: string | null): string {
  return (iso && ZONES[iso]) || "UTC"
}

/** 指定时区「现在」的 epochDay（毫秒 → 日历日） */
export function todayIn(now: Date, zone: string): number {
  const ymd = now.toLocaleDateString("en-CA", { timeZone: zone }) // yyyy-mm-dd
  return Math.floor(Date.parse(ymd + "T00:00:00Z") / 86400000)
}

/** 是否北京 08:00 那轮（UTC 0 点）：以 cron 的 scheduledTime 判断，不用当前时间 */
export function isBeijingMorningRun(scheduledTimeMs: number): boolean {
  return new Date(scheduledTimeMs).getUTCHours() === 0
}

/** 单条规则剩余天数（不含 BALANCE_MIN；不可计算/已完成/无到期返回 null） */
function ruleDaysLeft(
  card: CardRowTs,
  r: RuleRowTs,
  checkins: CheckinRowTs[],
  today: number,
): number | null {
  switch (r.type) {
    case "ONE_TIME":
    case "RECHARGE":
      return r.expiryEpochDay == null ? null : r.expiryEpochDay - today
    case "ACTIVITY": {
      if (!r.cycleDays) return null
      const last = checkins
        .filter((c) => c.cardId === card.id && c.kind === "ACTIVITY" && c.revokedAt == null)
        .reduce<number | null>((m, c) => (m == null ? c.occurredAt : Math.max(m, c.occurredAt)), null)
      let base: number | null = null
      if (last != null) {
        const ymd = new Date(last).toLocaleDateString("en-CA", { timeZone: zoneOf(card.regionIso) })
        base = Math.floor(Date.parse(ymd + "T00:00:00Z") / 86400000)
      }
      // 保守起算日（expiryEpochDay）：与最近活动打卡取较新，基线未知时按它最坏情况倒计时
      if (r.expiryEpochDay != null) {
        base = base == null ? r.expiryEpochDay : Math.max(base, r.expiryEpochDay)
      }
      if (base == null) return null
      return base + r.cycleDays - today
    }
    case "ACTIVATE_BY": {
      const activated = checkins.some((c) => c.ruleId === r.id && c.revokedAt == null)
      if (activated) return null // 已完成不参与
      return r.activateDeadlineEpochDay == null ? null : r.activateDeadlineEpochDay - today
    }
    default:
      return null
  }
}

/** 评估一张卡的各规则，返回最紧急剩余天数（null=基线未知） */
export function evaluateCard(
  card: CardRowTs,
  rules: RuleRowTs[],
  checkins: CheckinRowTs[],
  now: Date,
  opts: { skipOverdue?: boolean } = {},
): number | null {
  let best: number | null = null
  const today = todayIn(now, zoneOf(card.regionIso))

  for (const r of rules) {
    if (r.type === "BALANCE_MIN") {
      // 余额规则：取最近一次充值打卡的余额
      const bal = checkins
        .filter((c) => c.cardId === card.id && c.kind === "RECHARGE" && c.revokedAt == null && c.newBalance != null)
        .sort((a, b) => b.occurredAt - a.occurredAt)[0]?.newBalance
      if (bal != null && r.balanceMin != null && bal < r.balanceMin) {
        best = bestOf(best, 0) // 余额击穿下限 → 视作今日紧急
      }
      if (card.zeroBalanceSinceEpochDay != null && r.zeroBalanceMonths != null) {
        const months = (today - card.zeroBalanceSinceEpochDay) / 30
        if (months >= r.zeroBalanceMonths) best = bestOf(best, 0)
      }
      continue
    }
    const left = ruleDaysLeft(card, r, checkins, today)
    if (left != null) {
      // 提醒场景忽略单条逾期规则，避免它把同卡其他未逾期规则一起压成最小值
      if (opts.skipOverdue && left < 0) continue
      best = bestOf(best, left)
    }
  }
  return best
}

function bestOf(cur: number | null, v: number): number {
  return cur == null ? v : Math.min(cur, v)
}

/** 规则可计算与否（全部不可计算 → 卡片基线未知，跳过） */
export function cardHasComputableRule(rules: RuleRowTs[]): boolean {
  return rules.some(
    (r) =>
      r.expiryEpochDay != null ||
      (r.type === "ACTIVITY" && r.cycleDays != null) ||
      r.type === "BALANCE_MIN" ||
      r.activateDeadlineEpochDay != null,
  )
}

/** 临期窗口：0~7 天（含到期日当天）每天 3 次提醒 */
export const REMIND_WINDOW_DAYS = 7

/** 逾期提醒上限：RECHARGE/ACTIVITY 规则逾期 1~30 天，每天 1 次（北京 08:00 首轮） */
export const OVERDUE_REMIND_MAX_DAYS = 30

/**
 * 生成提醒（纯函数）：
 * - 临期 0~7 天：每日 3 轮都提醒；
 * - 逾期 1~30 天（仅 RECHARGE/ACTIVITY）：仅 isDailyFirstRun 为 true 的北京 08:00 轮提醒；
 * - 同卡临期 + 逾期仍只出一条：临期为主，首轮附带 overdueDays。
 */
export function planReminders(
  cards: CardRowTs[],
  rules: RuleRowTs[],
  checkins: CheckinRowTs[],
  now: Date,
  isDailyFirstRun: boolean,
): Reminder[] {
  const out: Reminder[] = []
  const rulesByCard = new Map<string, RuleRowTs[]>()
  for (const r of rules) {
    const list = rulesByCard.get(r.cardId) ?? []
    list.push(r)
    rulesByCard.set(r.cardId, list)
  }
  const checkinsByCard = new Map<string, CheckinRowTs[]>()
  for (const c of checkins) {
    const list = checkinsByCard.get(c.cardId) ?? []
    list.push(c)
    checkinsByCard.set(c.cardId, list)
  }

  for (const card of cards) {
    if (card.deletedAt != null || card.status === "ARCHIVED" || card.status === "DRAFT") continue
    const cardRules = rulesByCard.get(card.id) ?? []
    if (cardRules.length === 0 || !cardHasComputableRule(cardRules)) continue
    const cardCheckins = checkinsByCard.get(card.id) ?? []

    const daysLeft = evaluateCard(card, cardRules, cardCheckins, now, { skipOverdue: true })
    const upcoming =
      daysLeft != null && daysLeft >= 0 && daysLeft <= REMIND_WINDOW_DAYS ? daysLeft : null

    let overdueDays: number | undefined
    if (isDailyFirstRun) {
      const today = todayIn(now, zoneOf(card.regionIso))
      let maxOverdue = 0
      for (const r of cardRules) {
        if (r.type !== "RECHARGE" && r.type !== "ACTIVITY") continue
        const left = ruleDaysLeft(card, r, cardCheckins, today)
        if (left != null && left < 0 && -left <= OVERDUE_REMIND_MAX_DAYS) {
          maxOverdue = Math.max(maxOverdue, -left)
        }
      }
      if (maxOverdue > 0) overdueDays = maxOverdue
    }

    if (upcoming != null) {
      out.push(
        overdueDays != null
          ? { cardId: card.id, cardName: card.name, daysLeft: upcoming, overdueDays }
          : { cardId: card.id, cardName: card.name, daysLeft: upcoming },
      )
    } else if (overdueDays != null) {
      // 仅逾期规则：负 daysLeft 表示已逾期天数（沿用 daysText 口径）
      out.push({ cardId: card.id, cardName: card.name, daysLeft: -overdueDays })
    }
  }
  return out
}

/** 剩余天数措辞（TG 摘要 / App 通知栏共用） */
export function daysText(daysLeft: number): string {
  return daysLeft < 0 ? `已逾期 ${-daysLeft} 天` : daysLeft === 0 ? "今日到期" : `剩 ${daysLeft} 天`
}

/** 单卡提醒文案：临期为主；首轮有同卡逾期规则时追加逾期说明 */
export function reminderText(r: Reminder): string {
  const base = daysText(r.daysLeft)
  if (r.daysLeft >= 0 && r.overdueDays != null && r.overdueDays > 0) {
    return `${base}（另有规则已逾期 ${r.overdueDays} 天）`
  }
  return base
}

/** 脱敏摘要：仅卡名 + 剩余天数，一条文本 */
export function digestText(reminders: Reminder[], now: Date): string {
  if (reminders.length === 0) return ""
  const lines = reminders.map((r) => `· ${r.cardName} ${reminderText(r)}`)
  return `【eSIM 管家】${now.toLocaleDateString("zh-CN", { timeZone: "Asia/Shanghai" })} 保号提醒\n${lines.join("\n")}`
}
