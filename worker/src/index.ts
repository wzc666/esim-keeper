/**
 * eSIM 管家 — Cloudflare Worker
 * 单用户预共享 Token 认证；fetch(API + 状态页) + scheduled(cron) + email(转发录入，暂时停用) 三 handler。
 *
 * 同步语义：
 * - /push {records:[{table, row}]}：逐条 INSERT ... ON CONFLICT(id) DO UPDATE ... WHERE excluded.updatedAt > 表.updatedAt
 *   （LWW 下推 SQL 层，服务器无状态；单次 ≤200 条，D1 免费版单调用查询数远够）
 * - /pull?since=：五表 WHERE updatedAt > since 聚合返回 + maxUpdatedAt 水位
 */

export interface Env {
  DB: D1Database
  API_TOKEN?: string
  TG_BOT_TOKEN?: string
  TG_CHAT_ID?: string
  RECIPIENT_EMAIL?: string
  /** 发件地址（属于已启用 Email Routing 或已 onboard Email Sending 的域名）；缺省则跳过邮件 */
  SENDER_EMAIL?: string
  /** 邮件录入（暂时停用）允许的发件人（逗号分隔；精确地址或 @domain）；缺省回退 RECIPIENT_EMAIL */
  EMAIL_ALLOWED_SENDERS?: string
  /** 设为 "0" 可关闭 Cloudflare DMARC 校验（仅调试/邮件头缺失时使用） */
  EMAIL_REQUIRE_DMARC?: string
  SEND_EMAIL?: SendEmail
  FCM_SERVICE_ACCOUNT?: string
  /** Cloudflare Rate Limiting binding（可选；本地/未配置时跳过） */
  RATE_LIMITER?: RateLimit
}

import {
  digestText,
  isBeijingMorningRun,
  planReminders,
  type CardRowTs,
  type CheckinRowTs,
  type RuleRowTs,
} from "./digest"
import {
  emailDraftNotification,
  NOTIFICATION_RETENTION_DAYS,
  notificationVisible,
  purgedCardIds,
  reminderNotifications,
} from "./app-notify"
import PostalMime, { type Email } from "postal-mime"
import { parseOrder } from "./order-parser"
import { sendFcm } from "./fcm"
import { ensureMigrations } from "./migrations"

export { ensureMigrations }

const JSON_HEADERS = {
  "content-type": "application/json; charset=utf-8",
  "cache-control": "no-store",
}

/** 预共享 Token 最小长度（32 hex = 128 bit）；弱 Token 一律拒绝并提示轮换 */
const MIN_API_TOKEN_LENGTH = 32

/** 状态页/健康检查要求的数据表（与 src/migrations.ts 对应） */
const REQUIRED_TABLES = [
  "cards",
  "rules",
  "checkins",
  "bindings",
  "expenses",
  "notify_log",
  "app_notifications",
  "fcm_tokens",
] as const

/** 邮件输入上限：正文体积与每小时草稿数（防垃圾投递撑爆 D1/通知） */
const MAX_EMAIL_BYTES = 512 * 1024
const MAX_EMAIL_DRAFTS_PER_HOUR = 20

/** 每 IP 每分钟 API 调用上限由 RATE_LIMITER binding 配置（见 wrangler.toml） */

// 与 src/migrations.ts 一致的列白名单（防注入：列名固定，值走参数绑定）
const TABLE_COLUMNS: Record<string, string[]> = {
  cards: [
    "id", "name", "number", "carrier", "ussdCode", "regionIso", "tolerance", "note",
    "status", "archivedAt", "zeroBalanceSinceEpochDay", "updatedAt", "deviceId", "deletedAt",
    "cardKind",
  ],
  rules: [
    "id", "cardId", "type", "effectiveActivity", "cycleDays", "expiryEpochDay", "startBasis",
    "activateDeadlineEpochDay", "tiers", "balanceMin", "zeroBalanceMonths", "windowDays",
    "baselineUnknown", "remindStartOverrideDays", "sourceUrl", "verifiedAt",
    "updatedAt", "deviceId", "deletedAt",
  ],
  checkins: [
    "id", "cardId", "ruleId", "kind", "occurredAt", "amount", "newExpiryEpochDay",
    "prevExpiryEpochDay", "newBalance", "note", "revokedAt", "deviceId", "updatedAt",
  ],
  bindings: [
    "id", "cardId", "service", "accountHint", "status", "handledAt",
    "updatedAt", "deviceId", "deletedAt",
  ],
  expenses: [
    "id", "cardId", "category", "amount", "currency", "occurredAt",
    "note", "sourceCheckinId", "updatedAt", "deviceId", "deletedAt",
  ],
}

const MAX_PUSH = 200

// NOT NULL 列缺省时的服务端默认（客户端正常发全行；邮件录入等场景兜底）
const COLUMN_DEFAULTS: Record<string, Record<string, string | number>> = {
  cards: { name: "", tolerance: "MID", note: "", status: "ACTIVE", deviceId: "" },
  rules: { type: "RECHARGE", baselineUnknown: 0, deviceId: "" },
  checkins: { kind: "ACTIVITY", occurredAt: 0, updatedAt: 0, deviceId: "" },
  bindings: { service: "", accountHint: "", status: "BOUND", deviceId: "" },
  expenses: { category: "OTHER", occurredAt: 0, note: "", updatedAt: 0, deviceId: "" },
}

function unauthorized(): Response {
  return new Response(JSON.stringify({ error: "unauthorized" }), { status: 401, headers: JSON_HEADERS })
}

function tooMany(): Response {
  return new Response(JSON.stringify({ error: "rate limited" }), {
    status: 429,
    headers: { ...JSON_HEADERS, "retry-after": "60" },
  })
}

function badRequest(msg: string): Response {
  return new Response(JSON.stringify({ error: msg }), { status: 400, headers: JSON_HEADERS })
}

function ok(data: Record<string, unknown>): Response {
  return new Response(JSON.stringify(data), { status: 200, headers: JSON_HEADERS })
}

function serviceUnavailable(): Response {
  return new Response(JSON.stringify({ error: "service unavailable" }), {
    status: 503,
    headers: JSON_HEADERS,
  })
}

/** 确保数据库迁移完成；失败只记日志（不含响应），返回 false。 */
async function migrationsReady(env: Env): Promise<boolean> {
  try {
    await ensureMigrations(env)
    return true
  } catch (e) {
    console.log("migration failed:", e instanceof Error ? e.message : String(e))
    return false
  }
}

/** 定长常量时间比较（长度差异直接 false；长度本身不敏感） */
function timingSafeEqual(a: string, b: string): boolean {
  const x = new TextEncoder().encode(a)
  const y = new TextEncoder().encode(b)
  if (x.length !== y.length) return false
  let diff = 0
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i]
  return diff === 0
}

let weakTokenLogged = false

export function authorized(request: Request, env: Env): boolean {
  const token = env.API_TOKEN
  if (!token) return false
  if (token.length < MIN_API_TOKEN_LENGTH) {
    if (!weakTokenLogged) {
      console.log(`API_TOKEN shorter than ${MIN_API_TOKEN_LENGTH} chars; rotate it (openssl rand -hex 32)`)
      weakTokenLogged = true
    }
    return false
  }
  const header = request.headers.get("authorization") ?? ""
  if (!header.startsWith("Bearer ")) return false
  return timingSafeEqual(header.slice(7), token)
}

/** 从 "Name <a@b>" 提取小写地址；无法解析返回空串 */
export function senderAddress(from: string): string {
  const m = /<([^>]+)>/.exec(from ?? "")
  return (m ? m[1] : from ?? "").trim().toLowerCase()
}

/** 允许列表：精确地址或 "@domain"，逗号分隔；空列表 = 全部拒绝（fail closed） */
export function emailSenderAllowed(from: string, allowed: string | undefined): boolean {
  const addr = senderAddress(from)
  const at = addr.lastIndexOf("@")
  if (at <= 0 || at === addr.length - 1) return false
  const domain = addr.slice(at + 1)
  const rules = (allowed ?? "")
    .split(",")
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean)
  return rules.some((rule) => (rule.startsWith("@") ? domain === rule.slice(1) : addr === rule))
}

/**
 * 取第一个指定头字段（大小写不敏感，RFC 5322 折行展开）。
 * Cloudflare 会把 Authentication-Results 前置；不能用 Headers.get（重复字段会被合并）。
 */
export function firstHeader(raw: string, name: string): string | null {
  const end = raw.search(/\r?\n\r?\n/)
  const head = end < 0 ? raw : raw.slice(0, end)
  const target = name.toLowerCase()
  let current: string | null = null

  const valueOf = (line: string): string | null => {
    const colon = line.indexOf(":")
    if (colon < 0) return null
    if (line.slice(0, colon).trim().toLowerCase() !== target) return null
    return line.slice(colon + 1).trim()
  }

  for (const line of head.split(/\r?\n/)) {
    if ((line.startsWith(" ") || line.startsWith("\t")) && current !== null) {
      current += " " + line.trim()
      continue
    }
    if (current !== null) {
      const hit = valueOf(current)
      if (hit !== null) return hit
    }
    current = line
  }
  return current === null ? null : valueOf(current)
}

/**
 * Cloudflare 作为收件 MX 时会前置 Authentication-Results，且已校验 SPF/DKIM/DMARC。
 * 只认第一条、authserv-id 为 mx.cloudflare.net、且 dmarc=pass 的结果。
 */
export function cloudflareDmarcPass(raw: string): boolean {
  const ar = firstHeader(raw, "authentication-results")
  if (!ar) return false
  const [authserv, ...rest] = ar.split(";")
  if (authserv.trim().toLowerCase() !== "mx.cloudflare.net") return false
  return /\bdmarc\s*=\s*pass\b/i.test(rest.join(";"))
}

export function tokenReady(env: Env): boolean {
  return typeof env.API_TOKEN === "string" && env.API_TOKEN.length >= MIN_API_TOKEN_LENGTH
}

/** 查询 D1 元数据判断全部业务表是否已迁移就绪；任何异常一律 false（不外泄错误原文） */
export async function schemaReady(env: Env): Promise<boolean> {
  if (!env.DB) return false
  try {
    const { results } = await env.DB.prepare(
      `SELECT name FROM sqlite_master WHERE type = 'table'`,
    ).all<{ name: string }>()
    const names = new Set((results ?? []).map((r) => r.name))
    return REQUIRED_TABLES.every((table) => names.has(table))
  } catch {
    return false
  }
}

export interface StatusInfo {
  db: boolean
  schema: boolean
  token: boolean
  telegram: boolean
  fcm: boolean
  email: boolean
}

/** 只输出“是否配置”的布尔值，绝不暴露任何值/长度/邮箱/错误原文 */
export async function statusInfo(env: Env): Promise<StatusInfo> {
  return {
    db: Boolean(env.DB),
    schema: await schemaReady(env),
    token: tokenReady(env),
    telegram: Boolean(env.TG_BOT_TOKEN && env.TG_CHAT_ID),
    fcm: Boolean(env.FCM_SERVICE_ACCOUNT),
    email: Boolean(env.SEND_EMAIL && env.RECIPIENT_EMAIL?.trim() && env.SENDER_EMAIL?.trim()),
  }
}

function statusRow(label: string, ok: boolean, okText: string, badText: string): string {
  return (
    `<div class="row"><span class="label">${label}</span>` +
    `<span class="badge ${ok ? "ok" : "bad"}">${ok ? okText : badText}</span></div>`
  )
}

/** 无外部资源、移动端适配的中文状态页；内容仅含布尔状态与下一步提示 */
export function statusPage(info: StatusInfo): Response {
  const serverReady = info.db && info.schema && info.token
  const nextSteps: string[] = []
  if (!info.schema) {
    nextSteps.push("数据库尚未就绪：请稍后重试，或查看 Worker 日志确认部署是否成功（首次访问会自动建表）。")
  }
  if (!info.token) {
    nextSteps.push(
      "设置 <code>API_TOKEN</code> Secret（至少 32 个字符）：用 <code>openssl rand -hex 32</code> 或密码管理器生成 32 位以上的随机字母数字；可在 Cloudflare 控制台 → Worker → 设置 → 变量和机密 中填写，或用 <code>wrangler secret put API_TOKEN</code> 写入。",
    )
  }
  if (serverReady) {
    nextSteps.push("服务端已就绪：在 App「设置 → 云同步」填写本 Worker 地址与同一个 API_TOKEN，点「连接测试」。")
  }
  nextSteps.push("Telegram、邮件、FCM 都是可选通道；未配置时对应通道自动跳过，App 轮询仍可收到提醒。")

  const html = `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>eSIM 管家 · 服务状态</title>
<style>
:root{color-scheme:light dark;--bg:#f2f3f7;--card:#fff;--text:#1c1c1e;--muted:#6d6d72;--ok:#248a3d;--bad:#d70015;--line:#e5e5ea}
@media (prefers-color-scheme:dark){:root{--bg:#000;--card:#1c1c1e;--text:#f2f2f7;--muted:#ababaf;--ok:#30d158;--bad:#ff453a;--line:#38383a}}
*{box-sizing:border-box}
body{margin:0;padding:20px 16px 40px;background:var(--bg);color:var(--text);font:16px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif}
main{max-width:560px;margin:0 auto}
h1{font-size:22px;margin:0 0 4px}
.sub{color:var(--muted);font-size:13px;margin:0 0 16px}
.card{background:var(--card);border:1px solid var(--line);border-radius:16px;padding:6px 16px;margin:0 0 14px}
.row{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:12px 0;border-bottom:1px solid var(--line)}
.row:last-child{border-bottom:0}
.label{font-size:15px}
.badge{font-size:13px;font-weight:600;white-space:nowrap;padding:2px 10px;border-radius:999px}
.badge.ok{color:var(--ok);background:color-mix(in srgb,var(--ok) 14%,transparent)}
.badge.bad{color:var(--bad);background:color-mix(in srgb,var(--bad) 14%,transparent)}
h2{font-size:15px;margin:18px 0 8px;color:var(--muted);font-weight:600}
ul{margin:0;padding:0 0 0 20px}
li{margin:0 0 8px;font-size:14px}
code{font-family:ui-monospace,SFMono-Regular,Menlo,monospace;font-size:13px;overflow-wrap:anywhere}
</style>
</head>
<body>
<main>
<h1>eSIM 管家 · 服务状态</h1>
<p class="sub">只显示各项是否已配置，不展示任何密钥或个人信息</p>
<div class="card">
${statusRow("数据库表", info.schema, "已就绪", "未就绪")}
${statusRow("API_TOKEN", info.token, "合格", "未配置或过短")}
${statusRow("Telegram 提醒", info.telegram, "已配置", "未配置")}
${statusRow("手机推送（FCM）", info.fcm, "已配置", "未配置")}
${statusRow("邮件提醒", info.email, "已配置", "未配置")}
</div>
<h2>下一步</h2>
<ul>
${nextSteps.map((step) => `<li>${step}</li>`).join("\n")}
</ul>
</main>
</body>
</html>`
  return new Response(html, {
    status: 200,
    headers: {
      "content-type": "text/html; charset=utf-8",
      "cache-control": "no-store",
      "content-security-policy": "default-src 'none'; style-src 'unsafe-inline'",
      "x-content-type-options": "nosniff",
    },
  })
}

/** RATE_LIMITER binding 存在时按 cf-connecting-ip 限流；绑定异常时放行，避免拖垮 API */
async function withinRateLimit(request: Request, env: Env): Promise<boolean> {
  if (!env.RATE_LIMITER) return true
  const ip = request.headers.get("cf-connecting-ip") ?? "unknown"
  try {
    const { success } = await env.RATE_LIMITER.limit({ key: `api:${ip}` })
    return success
  } catch (e) {
    console.log("rate limiter error:", (e as Error).message)
    return true
  }
}

interface PushRecord {
  table: string
  row: Record<string, unknown>
}

/** 请求内容问题（未知表/缺必填/非法记录/约束错误）→ 400；其他数据库异常 → 500 */
class PushInputError extends Error {}

const REQUIRED_PUSH_COLUMNS: Record<string, string[]> = {
  cards: ["id", "updatedAt"],
  rules: ["id", "cardId", "updatedAt"],
  checkins: ["id", "cardId", "updatedAt"],
  bindings: ["id", "cardId", "updatedAt"],
  expenses: ["id", "amount", "updatedAt"],
}

function validatePushRecord(rec: unknown): PushRecord {
  if (!rec || typeof rec !== "object" || Array.isArray(rec)) throw new PushInputError("invalid record")
  const { table, row } = rec as { table?: unknown; row?: unknown }
  if (typeof table !== "string" || !TABLE_COLUMNS[table]) throw new PushInputError("unknown table")
  if (!row || typeof row !== "object" || Array.isArray(row)) throw new PushInputError("invalid record")
  const r = row as Record<string, unknown>
  if (typeof r.id !== "string" || r.id.length === 0) throw new PushInputError("missing required field")
  if (typeof r.updatedAt !== "number" || !Number.isFinite(r.updatedAt)) {
    throw new PushInputError("invalid record")
  }
  for (const col of REQUIRED_PUSH_COLUMNS[table] ?? ["id"]) {
    if (r[col] === undefined || r[col] === null) throw new PushInputError("missing required field")
  }
  return { table, row: r }
}

/** D1/SQLite 约束类错误（内容非法，不是服务端故障） */
function isConstraintError(message: string): boolean {
  const m = message.toLowerCase()
  return (
    m.includes("constraint") ||
    m.includes("not null") ||
    m.includes("datatype") ||
    m.includes("type_error") ||
    m.includes("type error")
  )
}

async function handlePush(request: Request, env: Env): Promise<Response> {
  let body: { records?: PushRecord[] }
  try {
    body = await request.json()
  } catch {
    return badRequest("invalid json")
  }
  const records = body.records ?? []
  if (!Array.isArray(records)) return badRequest("records[] required")
  // 空批次 = 端上无新内容，幂等成功（此前 400 曾致 App 每次同步报失败）
  if (records.length === 0) return ok({ pushed: 0 })
  if (records.length > MAX_PUSH) return badRequest(`too many records (max ${MAX_PUSH})`)

  try {
    // 单次批量：一条 batch 计 1 次调用内查询（免费版每次调用 ≤50 查询）
    const stmts = await Promise.all(
      records.map(async (raw) => {
        // 先在 JS 校验列与必填，构造绑定语句（内容问题一律 400）
        const rec = validatePushRecord(raw)
        const cols = TABLE_COLUMNS[rec.table]
        const values = cols.map((c) => {
          const v = rec.row[c]
          if (v === undefined) {
            const def = COLUMN_DEFAULTS[rec.table]?.[c]
            if (def !== undefined) return def
            return null
          }
          if (v === true) return 1
          if (v === false) return 0
          return v
        })
        const placeholders = cols.map(() => "?").join(",")
        const updateSets = cols.filter((c) => c !== "id").map((c) => `${c} = excluded.${c}`).join(", ")
        return env.DB
          .prepare(
            `INSERT INTO ${rec.table} (${cols.join(",")}) VALUES (${placeholders})
             ON CONFLICT(id) DO UPDATE SET ${updateSets}
             WHERE excluded.updatedAt > ${rec.table}.updatedAt`,
          )
          .bind(...values)
      }),
    )
    await env.DB.batch(stmts as D1PreparedStatement[])

    // 归档/删除/删规则上行后，清掉该卡未消费的排队通知；失败不阻断同步
    const purgeIds = purgedCardIds(records)
    if (purgeIds.length > 0) {
      try {
        await env.DB.batch(
          purgeIds.map((id) =>
            env.DB.prepare(`DELETE FROM app_notifications WHERE cardId = ?`).bind(id),
          ),
        )
      } catch (e) {
        console.log("app notification purge error:", (e as Error).message)
      }
    }
  } catch (e) {
    const message = e instanceof Error ? e.message : String(e)
    if (e instanceof PushInputError) {
      console.log("push rejected:", message)
      return badRequest(message)
    }
    if (isConstraintError(message)) {
      console.log("push rejected constraint:", message)
      return badRequest("constraint violation")
    }
    console.log("push failed:", message)
    return new Response(JSON.stringify({ error: "push failed" }), { status: 500, headers: JSON_HEADERS })
  }
  return ok({ pushed: records.length })
}

async function handlePull(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url)
  const since = Number(url.searchParams.get("since") ?? "0")
  if (!Number.isFinite(since) || since < 0) return badRequest("since must be >= 0")

  const tables = Object.keys(TABLE_COLUMNS)
  const records: { table: string; row: Record<string, unknown> }[] = []
  let maxUpdatedAt = since

  for (const table of tables) {
    const { results } = await env.DB.prepare(
      `SELECT * FROM ${table} WHERE updatedAt > ? ORDER BY updatedAt ASC`,
    ).bind(since).all<Record<string, unknown>>()
    for (const row of results ?? []) {
      if (typeof row.updatedAt === "number" && row.updatedAt > maxUpdatedAt) maxUpdatedAt = row.updatedAt
      records.push({ table, row })
    }
  }
  return ok({ records, maxUpdatedAt })
}

/**
 * App 通知栏拉取（与 TG 同批提醒）。
 * - 不带 since：只返回服务端时间，供 App 建立首轮水位（避免新装补发历史）
 * - 带 since：返回该水位之后的通知（升序，≤200 条）
 */
async function handleNotifications(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url)
  const now = Date.now()
  const raw = url.searchParams.get("since")
  if (raw == null) return ok({ notifications: [], maxCreatedAt: now, serverTime: now })

  const since = Number(raw)
  if (!Number.isFinite(since) || since < 0) return badRequest("since must be >= 0")

  const { results } = await env.DB.prepare(
    `SELECT n.id, n.cardId, n.kind, n.title, n.body, n.daysLeft, n.createdAt,
            c.status AS cardStatus, c.deletedAt AS cardDeletedAt
       FROM app_notifications n
       LEFT JOIN cards c ON c.id = n.cardId
      WHERE n.createdAt > ? ORDER BY n.createdAt ASC LIMIT 200`,
  ).bind(since).all<{
    id: string
    cardId: string | null
    kind: string
    title: string
    body: string
    daysLeft: number | null
    createdAt: number
    cardStatus: string | null
    cardDeletedAt: number | null
  }>()
  const rows = results ?? []
  // 先按 200 条窗口取数，再按卡状态过滤；水位必须按未过滤窗口推进，
  // 否则被归档/删除吃掉的行会每轮重复返回，甚至卡住后续通知。
  const notifications = rows
    .filter(notificationVisible)
    .map((r) => ({
      id: r.id,
      cardId: r.cardId,
      kind: r.kind,
      title: r.title,
      body: r.body,
      daysLeft: r.daysLeft,
      createdAt: r.createdAt,
    }))
  const maxCreatedAt = rows.reduce((m, n) => Math.max(m, n.createdAt), since)
  return ok({ notifications, maxCreatedAt, serverTime: now })
}

/** App 上报 FCM token（每次启动/换 token）；一设备一条，同 token 只留最新设备 */
async function handleFcmToken(request: Request, env: Env): Promise<Response> {
  let body: { deviceId?: unknown; token?: unknown }
  try {
    body = await request.json()
  } catch {
    return badRequest("invalid json")
  }
  const deviceId = typeof body.deviceId === "string" ? body.deviceId.trim() : ""
  const token = typeof body.token === "string" ? body.token.trim() : ""
  if (!deviceId || !token) return badRequest("deviceId and token required")

  const now = Date.now()
  try {
    await env.DB.prepare(`DELETE FROM fcm_tokens WHERE token = ? AND deviceId <> ?`)
      .bind(token, deviceId)
      .run()
    await env.DB.prepare(
      `INSERT INTO fcm_tokens (deviceId, token, updatedAt) VALUES (?, ?, ?)
       ON CONFLICT(deviceId) DO UPDATE SET token = excluded.token, updatedAt = excluded.updatedAt`,
    ).bind(deviceId, token, now).run()
  } catch (e) {
    return badRequest(`fcm token save failed: ${(e as Error).message}`)
  }
  return ok({ registered: true })
}

/** Telegram 通道：未配置时静默跳过（返回 null），已配置但发送失败返回错误摘要。 */
export async function sendTelegramMessage(env: Env, text: string): Promise<string | null> {
  if (!env.TG_BOT_TOKEN || !env.TG_CHAT_ID) return null
  try {
    const resp = await fetch(
      `https://api.telegram.org/bot${env.TG_BOT_TOKEN}/sendMessage`,
      {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ chat_id: env.TG_CHAT_ID, text }),
      },
    )
    return resp.ok ? null : `tg ${resp.status}`
  } catch (e) {
    return `tg ${(e as Error).message}`
  }
}

/**
 * 邮件通道：发件人、收件人或 binding 任一缺失时静默跳过（返回 null），
 * 不做“未配置当错误”刷日志；已配置但发送失败返回错误摘要。
 */
export async function sendEmailMessage(env: Env, text: string): Promise<string | null> {
  const from = env.SENDER_EMAIL?.trim()
  const to = env.RECIPIENT_EMAIL?.trim()
  if (!env.SEND_EMAIL || !from || !to) return null
  try {
    await env.SEND_EMAIL.send({
      to,
      from,
      subject: "eSIM 管家保号提醒",
      text,
    })
    return null
  } catch (e) {
    return `email ${(e as Error).message}`
  }
}

/** 邮件录入停用期间的退信文案：让发件人知道没有被处理，而不是静默丢信 */
export const EMAIL_INGEST_DISABLED_REASON = "Email ingestion is temporarily disabled"

/** RECIPIENT_EMAIL 缺失时静默跳过转发（不写死兜底地址）。 */
async function forwardToRecipient(message: ForwardableEmailMessage, env: Env): Promise<void> {
  if (!env.RECIPIENT_EMAIL) return
  await message.forward(env.RECIPIENT_EMAIL)
}

/**
 * 邮件转发录入（暂时停用，未接入任何 handler；仅保留实现与测试，见下方 email()）。
 * Email Routing → 本 handler：读正文 → parseOrder → DRAFT 写入 cards，
 * ICCID 存 note 备人工确认，不自动建规则（日期/金额提示人工补录）。
 * 隐私边界：全文只取解析字段，不保存原文。
 */
export async function ingestEmail(message: ForwardableEmailMessage, env: Env): Promise<void> {
  if (message.rawSize > MAX_EMAIL_BYTES) {
    console.log("email dropped: too large")
    return
  }

  // 原始报文只读一次：既用于头部校验，也交给 MIME 解析
  const raw = await new Response(message.raw).arrayBuffer()
  const rawText = new TextDecoder().decode(raw)

  // 入口认证 1：发件人取 From 头（不是可伪造的 envelope MAIL FROM）
  const allowed = env.EMAIL_ALLOWED_SENDERS ?? env.RECIPIENT_EMAIL
  const fromHeader = firstHeader(rawText, "from")
  if (!emailSenderAllowed(fromHeader ?? "", allowed)) {
    console.log("email dropped: sender not allowed")
    return
  }

  // 入口认证 2：Cloudflare 已做的 DMARC 校验必须通过（From 域对齐）
  if (env.EMAIL_REQUIRE_DMARC !== "0" && !cloudflareDmarcPass(rawText)) {
    console.log("email dropped: dmarc not passed")
    return
  }

  let email: Email
  try {
    email = await PostalMime.parse(raw)
  } catch {
    console.log("email dropped: parse failed")
    return
  }
  // 已通过发件人/DMARC 校验的邮件才触发迁移；迁移失败直接抛出（Cloudflare 按失败处理，不静默丢信）
  try {
    await ensureMigrations(env)
  } catch (e) {
    console.log("migration failed:", e instanceof Error ? e.message : String(e))
    throw e
  }
  const body = email.text?.trim()
    ? email.text
    : (email.html ?? "").replace(/<[^>]+>/g, " ").replace(/&nbsp;/g, " ")
  const parsed = parseOrder(body)
  const now = Date.now()
  const subject = email.subject?.trim() || "转发订单"

  // 同 ICCID 草稿去重：重复转发只刷新时间戳，不再堆积新草稿
  if (parsed.iccid) {
    const dup = await env.DB.prepare(
      `SELECT id FROM cards WHERE status = 'DRAFT' AND note LIKE ?`,
    ).bind(`ICCID ${parsed.iccid}%`).first<{ id: string }>()
    if (dup) {
      await env.DB.prepare(`UPDATE cards SET updatedAt = ? WHERE id = ?`).bind(now, dup.id).run()
      await forwardToRecipient(message, env)
      return
    }
  }

  // 每小时草稿上限：即使发件人可信，也防误转发/循环邮件刷爆数据与通知
  const recent = await env.DB.prepare(
    `SELECT COUNT(*) AS n FROM cards WHERE deviceId = 'email-ingest' AND updatedAt > ?`,
  ).bind(now - 3600_000).first<{ n: number }>()
  if ((recent?.n ?? 0) >= MAX_EMAIL_DRAFTS_PER_HOUR) {
    console.log("email dropped: hourly draft limit")
    return
  }

  const id = crypto.randomUUID()
  const hint = [
    parsed.iccid ? `ICCID ${parsed.iccid}` : "未识别 ICCID",
    parsed.dates.length > 0 ? `日期 ${parsed.dates.join(",")}` : "",
    parsed.amounts.length > 0 ? `金额 ${parsed.amounts.join(",")}` : "",
    `来自邮件「${subject.slice(0, 60)}」`,
  ].filter(Boolean).join(" · ")

  await env.DB.prepare(
    `INSERT INTO cards (id, name, regionIso, tolerance, note, status, updatedAt, deviceId)
     VALUES (?, ?, ?, 'MID', ?, 'DRAFT', ?, 'email-ingest')`,
  ).bind(
    id,
    subject.slice(0, 30) || "邮件草稿",
    parsed.regionIso,
    hint,
    now,
  ).run()

  // App 通知栏：与下方 TG 即时通知同内容；点击直达草稿卡
  const note = emailDraftNotification(id, parsed.amounts, parsed.dates, new Date(now))
  try {
    await env.DB.prepare(
      `INSERT OR REPLACE INTO app_notifications (id, cardId, kind, title, body, daysLeft, createdAt)
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
    ).bind(note.id, note.cardId, note.kind, note.title, note.body, note.daysLeft, note.createdAt).run()
  } catch (e) {
    console.log("app notify error:", (e as Error).message)
  }
  try {
    const fcmErrors = await sendFcm(env, [note])
    if (fcmErrors.length > 0) console.log("fcm errors:", fcmErrors.join("; "))
  } catch (e) {
    console.log("fcm error:", (e as Error).message)
  }

  // TG 即时通知：金额/日期已提取，App 内一键转打卡（未配置时静默跳过）
  const tgText =
    `【eSIM 管家】收到续费邮件\n` +
    `金额 ${parsed.amounts.join("、") || "未识别"} · 到期 ${parsed.dates.join("、") || "未识别"}\n` +
    `已存为草稿，打开 App 转为充值打卡`
  const ingestTgError = await sendTelegramMessage(env, tgText)
  if (ingestTgError) console.log("ingest tg error:", ingestTgError)

  await forwardToRecipient(message, env)
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url)

    // 状态页与健康检查同样受限流保护，避免被刷 D1 元数据查询
    if (
      url.pathname === "/health" &&
      (request.method === "GET" || request.method === "HEAD")
    ) {
      if (!(await withinRateLimit(request, env))) return tooMany()
      const migrated = await migrationsReady(env)
      const payload = {
        ok: true,
        serverTime: new Date().toISOString(),
        db: env.DB ? "bound" : "missing",
        schema: migrated && (await schemaReady(env)),
        token: tokenReady(env),
      }
      if (request.method === "HEAD") return new Response(null, { status: 200, headers: JSON_HEADERS })
      return ok(payload)
    }
    if (url.pathname === "/" && request.method === "GET") {
      if (!(await withinRateLimit(request, env))) return tooMany()
      const migrated = await migrationsReady(env)
      const info = await statusInfo(env)
      return statusPage(migrated ? info : { ...info, schema: false })
    }

    // 顺序：限流 → 认证（未认证直接 401，不触发迁移）→ 迁移 → API
    if (!(await withinRateLimit(request, env))) return tooMany()
    if (!authorized(request, env)) return unauthorized()
    if (!(await migrationsReady(env))) return serviceUnavailable()

    if (url.pathname === "/push" && request.method === "POST") return handlePush(request, env)
    if (url.pathname === "/pull" && request.method === "GET") return handlePull(request, env)
    if (url.pathname === "/notifications" && request.method === "GET") {
      return handleNotifications(request, env)
    }
    if (url.pathname === "/fcm-token" && request.method === "POST") return handleFcmToken(request, env)

    return new Response(JSON.stringify({ error: "not found" }), { status: 404, headers: JSON_HEADERS })
  },

  /**
   * 到期前 7 天起，每天 3 次（北京 08/14/20 = UTC 0/6/12）
   * TG + Email 全量提醒临期卡；notify_log 仅作对账流水，不做抑制。
   */
  async scheduled(event: ScheduledEvent, env: Env): Promise<void> {
    // 迁移失败只记日志，继续尝试提醒（旧表可能仍可用）
    if (!(await migrationsReady(env))) console.log("scheduled continues without schema readiness")
    const now = new Date()
    const today = Math.floor(now.getTime() / 86400000)
    // 逾期提醒只在每日首轮（北京 08:00 = UTC 0）出现，用 cron 的 scheduledTime 判断
    const isDailyFirstRun = isBeijingMorningRun(event.scheduledTime)

    const { results: cards } = await env.DB.prepare(
      `SELECT * FROM cards WHERE deletedAt IS NULL AND status = 'ACTIVE'`,
    ).all<CardRowTs>()
    const { results: rules } = await env.DB.prepare(
      `SELECT * FROM rules WHERE deletedAt IS NULL`,
    ).all<RuleRowTs>()
    const { results: checkins } = await env.DB.prepare(
      `SELECT * FROM checkins`,
    ).all<CheckinRowTs>()

    const reminders = planReminders(cards ?? [], rules ?? [], checkins ?? [], now, isDailyFirstRun)
    const text = digestText(reminders, now)

    // App 通知栏：与 TG 同一批提醒；同日同卡一条（INSERT OR IGNORE）
    // schema 未迁移时不让通知失败拖垮 TG/Email，先记日志继续。
    const notes = reminderNotifications(reminders, now)
    try {
      if (notes.length > 0) {
        await env.DB.batch(
          notes.map((n) =>
            env.DB.prepare(
              `INSERT OR IGNORE INTO app_notifications (id, cardId, kind, title, body, daysLeft, createdAt)
               VALUES (?, ?, ?, ?, ?, ?, ?)`,
            ).bind(n.id, n.cardId, n.kind, n.title, n.body, n.daysLeft, n.createdAt),
          ),
        )
      }
      await env.DB.prepare(`DELETE FROM app_notifications WHERE createdAt < ?`)
        .bind(now.getTime() - NOTIFICATION_RETENTION_DAYS * 86400000)
        .run()
    } catch (e) {
      console.log("app notify error:", (e as Error).message)
    }

    // FCM：即时推送到通知栏（与 TG 同批同文案；轮询仍作兜底）
    try {
      const fcmErrors = await sendFcm(env, notes)
      if (fcmErrors.length > 0) console.log("fcm errors:", fcmErrors.join("; "))
    } catch (e) {
      console.log("fcm error:", (e as Error).message)
    }

    if (!text) return

    // 可选通道：未配置时静默跳过，不把“未配置”当错误刷日志
    const errors: string[] = []
    const tgError = await sendTelegramMessage(env, text)
    if (tgError) errors.push(tgError)
    const emailError = await sendEmailMessage(env, text)
    if (emailError) errors.push(emailError)

    if (errors.length > 0) console.log("notify errors:", errors.join("; "))

    // 对账流水（同卡同阈值当日一条，仅记录不抑制）：放在发送之后，写失败不影响提醒
    try {
      for (const r of reminders) {
        await env.DB.prepare(
          `INSERT OR IGNORE INTO notify_log (cardId, threshold, day, notifiedAt) VALUES (?, ?, ?, ?)`,
        ).bind(r.cardId, r.daysLeft, today, now.getTime()).run()
      }
    } catch (e) {
      console.log("notify log error:", (e as Error).message)
    }
  },

  /**
   * 邮件转发录入暂时停用：不读取正文、不写 D1、不发通知、不转发，直接退信。
   * 恢复前必须先加固 ingestEmail 的发件人与 DMARC 校验。
   */
  async email(message: ForwardableEmailMessage): Promise<void> {
    console.log("email rejected: ingestion disabled")
    message.setReject(EMAIL_INGEST_DISABLED_REASON)
  },
}
