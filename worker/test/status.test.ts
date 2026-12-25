import { describe, expect, it } from "bun:test"
import worker, {
  schemaReady,
  sendEmailMessage,
  sendTelegramMessage,
  statusInfo,
  tokenReady,
  type Env,
} from "../src/index"

const STRONG = "f".repeat(64)
const SECRET_FCM = JSON.stringify({
  project_id: "demo-project",
  client_email: "firebase-adminsdk@demo.iam.gserviceaccount.com",
  private_key: "-----BEGIN PRIVATE KEY-----\nSECRETKEY\n-----END PRIVATE KEY-----\n",
})

const TABLES = [
  "cards",
  "rules",
  "checkins",
  "bindings",
  "expenses",
  "notify_log",
  "app_notifications",
  "fcm_tokens",
]

function dbWithTables(tables: string[] = TABLES) {
  return {
    prepare(sql: string) {
      if (sql.includes("sqlite_master") && sql.includes("schema_migrations")) {
        return { async all() { return { results: [{ name: "schema_migrations" }] } } }
      }
      if (sql.includes("SELECT version FROM schema_migrations")) {
        return { async all() { return { results: [{ version: 1 }] } } }
      }
      return {
        async all() {
          return { results: tables.map((name) => ({ name })) }
        },
      }
    },
    async batch() {
      return []
    },
  }
}

function fullEnv(): Env {
  return {
    API_TOKEN: STRONG,
    DB: dbWithTables() as unknown as D1Database,
    TG_BOT_TOKEN: "tg-secret-token-value",
    TG_CHAT_ID: "123456789",
    RECIPIENT_EMAIL: "owner@example.com",
    SENDER_EMAIL: "sender@example.com",
    SEND_EMAIL: { send: async () => {} } as unknown as SendEmail,
    FCM_SERVICE_ACCOUNT: SECRET_FCM,
  } as Env
}

describe("statusInfo / schemaReady", () => {
  it("全部表存在则 schemaReady=true，缺表/异常则为 false", async () => {
    expect(await schemaReady({ DB: dbWithTables() as unknown as D1Database } as Env)).toBe(true)
    expect(
      await schemaReady({ DB: dbWithTables(["cards"]) as unknown as D1Database } as Env),
    ).toBe(false)
    const broken = {
      prepare() {
        throw new Error("D1_ERROR: secret sql details")
      },
    }
    expect(await schemaReady({ DB: broken as unknown as D1Database } as Env)).toBe(false)
    expect(await schemaReady({} as Env)).toBe(false)
  })

  it("tokenReady 只认 32 字符以上", () => {
    expect(tokenReady({} as Env)).toBe(false)
    expect(tokenReady({ API_TOKEN: "short" } as Env)).toBe(false)
    expect(tokenReady({ API_TOKEN: "x".repeat(31) } as Env)).toBe(false)
    expect(tokenReady({ API_TOKEN: "x".repeat(32) } as Env)).toBe(true)
  })

  it("各通道配置状态只看是否设置", async () => {
    const info = await statusInfo(fullEnv())
    expect(info).toEqual({
      db: true,
      schema: true,
      token: true,
      telegram: true,
      fcm: true,
      email: true,
    })
    const empty = await statusInfo({} as Env)
    expect(empty).toEqual({
      db: false,
      schema: false,
      token: false,
      telegram: false,
      fcm: false,
      email: false,
    })
  })
})

describe("GET / 状态页", () => {
  it("只显示布尔状态，不泄露任何密钥/邮箱/长度/错误原文", async () => {
    const env = fullEnv()
    const res = await worker.fetch(new Request("https://example.test/"), env)
    expect(res.status).toBe(200)
    expect(res.headers.get("content-type")).toContain("text/html")
    const html = await res.text()

    for (const text of [
      STRONG,
      "tg-secret-token-value",
      "123456789",
      "owner@example.com",
      "sender@example.com",
      "demo-project",
      "SECRETKEY",
      "firebase-adminsdk",
      String(STRONG.length),
    ]) {
      expect(html).not.toContain(text)
    }
    expect(html).not.toContain("D1_ERROR")
    // 不应加载任何外部资源
    expect(html).not.toMatch(/https?:\/\//)
    // 只显示状态
    expect(html).toContain("数据库表")
    expect(html).toContain("已就绪")
    expect(html).toContain("合格")
    expect(html).toContain("已配置")
    expect(html).toContain("下一步")
  })

  it("提示 Token 生成方式与 Cloudflare 控制台路径", async () => {
    const res = await worker.fetch(
      new Request("https://example.test/"),
      { DB: dbWithTables() as unknown as D1Database } as unknown as Env,
    )
    const html = await res.text()
    expect(html).toContain("密码管理器")
    expect(html).toContain("变量和机密")
  })

  it("未配置时给出未配置/未就绪与下一步，且不泄露数据库错误", async () => {
    const broken = {
      prepare() {
        throw new Error("SQLITE_ERROR: no such table cards")
      },
    }
    const env = { DB: broken, API_TOKEN: "too-short" } as unknown as Env
    const res = await worker.fetch(new Request("https://example.test/"), env)
    const html = await res.text()
    expect(html).toContain("未就绪")
    expect(html).toContain("未配置或过短")
    expect(html).not.toContain("SQLITE_ERROR")
    expect(html).not.toContain("too-short")
    expect(html).not.toContain("no such table")
  })

  it("被限流时不触碰 D1", async () => {
    let touched = false
    const env = {
      DB: {
        prepare() {
          touched = true
          throw new Error("must not touch DB")
        },
      },
      RATE_LIMITER: {
        limit: async () => ({ success: false }),
      },
    } as unknown as Env
    const res = await worker.fetch(new Request("https://example.test/"), env)
    expect(res.status).toBe(429)
    expect(touched).toBe(false)
  })
})

describe("GET /health", () => {
  it("保留 ok/serverTime/db 并附加 schema/token 布尔值", async () => {
    const env = fullEnv()
    const res = await worker.fetch(new Request("https://example.test/health"), env)
    expect(res.status).toBe(200)
    const body = (await res.json()) as Record<string, unknown>
    expect(body.ok).toBe(true)
    expect(typeof body.serverTime).toBe("string")
    expect(body.db).toBe("bound")
    expect(body.schema).toBe(true)
    expect(body.token).toBe(true)
    expect(JSON.stringify(body)).not.toContain(STRONG)
  })

  it("HEAD /health 返回 200 且无响应体", async () => {
    const res = await worker.fetch(
      new Request("https://example.test/health", { method: "HEAD" }),
      fullEnv(),
    )
    expect(res.status).toBe(200)
    expect(res.headers.get("content-type")).toContain("application/json")
    expect(await res.text()).toBe("")
  })

  it("HEAD /health 同样受限流保护且不触碰 D1", async () => {
    let touched = false
    const res = await worker.fetch(
      new Request("https://example.test/health", { method: "HEAD" }),
      {
        DB: {
          prepare() {
            touched = true
            throw new Error("must not touch DB")
          },
        },
        RATE_LIMITER: { limit: async () => ({ success: false }) },
      } as unknown as Env,
    )
    expect(res.status).toBe(429)
    expect(touched).toBe(false)
  })

  it("db 缺失时兼容字段为 missing，且被限流时不触碰 D1", async () => {
    const noDb = await worker.fetch(
      new Request("https://example.test/health"),
      { API_TOKEN: STRONG } as unknown as Env,
    )
    const body = (await noDb.json()) as Record<string, unknown>
    expect(body.db).toBe("missing")
    expect(body.schema).toBe(false)
    expect(body.token).toBe(true)

    let touched = false
    const limited = await worker.fetch(new Request("https://example.test/health"), {
      DB: {
        prepare() {
          touched = true
          throw new Error("must not touch DB")
        },
      },
      RATE_LIMITER: { limit: async () => ({ success: false }) },
    } as unknown as Env)
    expect(limited.status).toBe(429)
    expect(touched).toBe(false)
  })
})

describe("可选通道未配置时静默跳过", () => {
  it("邮件缺少发件人/收件人/binding 任一项都跳过，不调用 send、不记错误日志", async () => {
    const logs: string[] = []
    const original = console.log
    console.log = (...args: unknown[]) => logs.push(args.map(String).join(" "))
    try {
      let sends = 0
      const send = async () => {
        sends++
      }
      const base = {
        RECIPIENT_EMAIL: "owner@example.com",
        SENDER_EMAIL: "sender@example.com",
        SEND_EMAIL: { send } as unknown as SendEmail,
      }
      expect(await sendEmailMessage({ ...base, SEND_EMAIL: undefined } as Env, "x")).toBeNull()
      expect(await sendEmailMessage({ ...base, SENDER_EMAIL: undefined } as Env, "x")).toBeNull()
      expect(await sendEmailMessage({ ...base, SENDER_EMAIL: "   " } as Env, "x")).toBeNull()
      expect(await sendEmailMessage({ ...base, RECIPIENT_EMAIL: undefined } as Env, "x")).toBeNull()
      expect(sends).toBe(0)
      expect(logs).toEqual([])
    } finally {
      console.log = original
    }
  })

  it("邮件配置完整时使用 SENDER_EMAIL 发信，失败返回错误摘要", async () => {
    const sent: { to: string; from: string; subject: string; text: string }[] = []
    const env = {
      RECIPIENT_EMAIL: "owner@example.com",
      SENDER_EMAIL: "sender@example.com",
      SEND_EMAIL: {
        send: async (msg: { to: string; from: string; subject: string; text: string }) => {
          sent.push(msg)
        },
      },
    } as unknown as Env
    expect(await sendEmailMessage(env, "正文")).toBeNull()
    expect(sent).toHaveLength(1)
    expect(sent[0].from).toBe("sender@example.com")
    expect(sent[0].to).toBe("owner@example.com")
    expect(sent[0].text).toBe("正文")

    const failing = {
      ...env,
      SEND_EMAIL: {
        send: async () => {
          throw new Error("E_SENDER_NOT_VERIFIED")
        },
      },
    } as unknown as Env
    expect(await sendEmailMessage(failing, "正文")).toBe("email E_SENDER_NOT_VERIFIED")
  })

  it("Telegram 未配置时跳过且不发请求", async () => {
    expect(await sendTelegramMessage({} as Env, "x")).toBeNull()
    expect(
      await sendTelegramMessage({ TG_BOT_TOKEN: "only-token" } as Env, "x"),
    ).toBeNull()
  })

  it("scheduled 在无任何可选通道且缺邮件配置时不把未配置当错误刷日志", async () => {
    const today = Math.floor(Date.now() / 86400000)
    const db = {
      prepare(sql: string) {
        return {
          bind() {
            return this
          },
          async all() {
            if (sql.includes("FROM cards")) {
              return {
                results: [
                  {
                    id: "c1",
                    name: "测试卡",
                    regionIso: "HK",
                    tolerance: "MID",
                    status: "ACTIVE",
                    deletedAt: null,
                    zeroBalanceSinceEpochDay: null,
                  },
                ],
              }
            }
            if (sql.includes("FROM rules")) {
              return {
                results: [
                  {
                    id: "r1",
                    cardId: "c1",
                    type: "ONE_TIME",
                    cycleDays: null,
                    expiryEpochDay: today + 2,
                    activateDeadlineEpochDay: null,
                    balanceMin: null,
                    zeroBalanceMonths: null,
                    windowDays: null,
                    baselineUnknown: 0,
                  },
                ],
              }
            }
            return { results: [] }
          },
          async run() {
            return {}
          },
        }
      },
      async batch() {
        return []
      },
    }
    const logs: string[] = []
    const original = console.log
    console.log = (...args: unknown[]) => logs.push(args.map(String).join(" "))
    try {
      await worker.scheduled(
        { scheduledTime: Date.UTC(2026, 11, 23, 0, 0, 0) } as ScheduledEvent,
        { DB: db } as unknown as Env,
      )
    } finally {
      console.log = original
    }
    expect(logs.join("\n")).not.toContain("notify errors")
    expect(logs.join("\n")).not.toContain("not configured")
    expect(logs.join("\n")).not.toContain("binding missing")
  })
})
