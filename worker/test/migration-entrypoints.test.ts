import { describe, expect, it } from "bun:test"
import { Database } from "bun:sqlite"
import worker, { ingestEmail, type Env } from "../src/index"
import { MIGRATIONS } from "../src/migrations"
import { FakeD1 } from "./fake-d1"

const STRONG = "a".repeat(64)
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

function oldSchema(): Database {
  const db = new Database(":memory:")
  for (const sql of MIGRATIONS[0].statements) db.query(sql).run()
  return db
}

function asEnv(db: unknown): Env {
  return { API_TOKEN: STRONG, DB: db as D1Database } as unknown as Env
}

function captureLogs<T>(fn: () => Promise<T>): Promise<{ result: T; logs: string[] }> {
  const logs: string[] = []
  const original = console.log
  console.log = (...args: unknown[]) => logs.push(args.map(String).join(" "))
  return fn()
    .then((result) => ({ result, logs }))
    .finally(() => {
      console.log = original
    })
}

describe("入口迁移顺序与失败行为", () => {
  it("未认证 API 先返回 401，不触发迁移", async () => {
    let touched = 0
    const env = {
      API_TOKEN: STRONG,
      DB: {
        prepare() {
          touched++
          throw new Error("must not touch DB")
        },
        batch() {
          touched++
          throw new Error("must not touch DB")
        },
      },
    } as unknown as Env
    const res = await worker.fetch(new Request("https://example.test/pull"), env)
    expect(res.status).toBe(401)
    expect(touched).toBe(0)
    const wrong = await worker.fetch(
      new Request("https://example.test/push", { method: "POST", body: "{}" }),
      { ...env, API_TOKEN: "b".repeat(64) } as Env,
    )
    expect(wrong.status).toBe(401)
    expect(touched).toBe(0)
  })

  it("限流仍排在认证与迁移之前，不触碰 D1", async () => {
    let touched = 0
    const env = {
      API_TOKEN: STRONG,
      DB: {
        prepare() {
          touched++
          throw new Error("must not touch DB")
        },
        batch() {
          touched++
          throw new Error("must not touch DB")
        },
      },
      RATE_LIMITER: { limit: async () => ({ success: false }) },
    } as unknown as Env
    const res = await worker.fetch(
      new Request("https://example.test/pull", { headers: { authorization: `Bearer ${STRONG}` } }),
      env,
    )
    expect(res.status).toBe(429)
    expect(touched).toBe(0)
  })

  it("已认证 API 迁移失败返回 503 通用错误、不泄露细节；失败不缓存，下次重试成功", async () => {
    const sqlite = new Database(":memory:")
    const fake = new FakeD1(sqlite)
    fake.failBatchOnce = true
    const env = asEnv(fake)
    const req = () =>
      new Request("https://example.test/pull", { headers: { authorization: `Bearer ${STRONG}` } })

    const first = await captureLogs(() => worker.fetch(req(), env))
    expect(first.result.status).toBe(503)
    const body = await first.result.text()
    expect(body).toContain("service unavailable")
    expect(body).not.toContain("injected")
    expect(body).not.toContain("secret-sql-detail")
    expect(first.logs.join("\n")).toContain("migration failed")
    expect(first.logs.join("\n")).toContain("secret-sql-detail")

    const second = await worker.fetch(req(), env)
    expect(second.status).toBe(200)
    expect(fake.batchCalls).toBe(2)
    sqlite.close()
  })

  it("/ 与 /health 迁移失败仍可打开，并显示未就绪、不泄露错误", async () => {
    const sqlite = oldSchema()
    const fake = new FakeD1(sqlite)
    fake.failBatchAlways = true
    const env = asEnv(fake)

    const root = await captureLogs(() => worker.fetch(new Request("https://example.test/"), env))
    expect(root.result.status).toBe(200)
    const html = await root.result.text()
    expect(html).toContain("未就绪")
    expect(html).not.toContain("secret-sql-detail")
    expect(root.logs.join("\n")).toContain("migration failed")

    const health = await worker.fetch(new Request("https://example.test/health"), env)
    expect(health.status).toBe(200)
    const json = (await health.json()) as Record<string, unknown>
    expect(json.schema).toBe(false)
    expect(JSON.stringify(json)).not.toContain("secret-sql-detail")
    sqlite.close()
  })

  it("空库 /health 自动迁移后 schema=true", async () => {
    const sqlite = new Database(":memory:")
    const env = asEnv(new FakeD1(sqlite))
    const res = await worker.fetch(new Request("https://example.test/health"), env)
    const body = (await res.json()) as Record<string, unknown>
    expect(body.schema).toBe(true)
    for (const t of TABLES) {
      const row = sqlite
        .query(`SELECT name FROM sqlite_master WHERE type = 'table' AND name = ?`)
        .get(t) as { name: string } | null
      expect(row?.name).toBe(t)
    }
    sqlite.close()
  })

  it("scheduled 迁移失败只记日志并继续尝试提醒", async () => {
    const sqlite = oldSchema()
    const today = Math.floor(Date.now() / 86400000)
    sqlite
      .query(
        `INSERT INTO cards (id, name, regionIso, tolerance, status, updatedAt, deviceId)
         VALUES ('c1', '测试卡', 'HK', 'MID', 'ACTIVE', 1, '')`,
      )
      .run()
    sqlite
      .query(
        `INSERT INTO rules (id, cardId, type, expiryEpochDay, updatedAt, deviceId)
         VALUES ('r1', 'c1', 'ONE_TIME', ?, 1, '')`,
      )
      .run(today + 2)
    const fake = new FakeD1(sqlite)
    fake.failBatchAlways = true
    const env = { DB: fake as unknown as D1Database } as unknown as Env

    const { logs } = await captureLogs(() =>
      worker.scheduled(
        { scheduledTime: Date.UTC(2026, 11, 23, 0, 0, 0) } as ScheduledEvent,
        env,
      ),
    )
    expect(logs.join("\n")).toContain("migration failed")
    // 继续走到提醒写入：维护 notify_log 流水
    const row = sqlite.query(`SELECT COUNT(*) AS n FROM notify_log`).get() as { n: number }
    expect(row.n).toBeGreaterThan(0)
    sqlite.close()
  })

  it("email 迁移失败不静默丢信：抛出异常且不 forward，详情写日志", async () => {
    const sqlite = oldSchema()
    const fake = new FakeD1(sqlite)
    fake.failBatchAlways = true
    let forwarded = 0
    const env = {
      API_TOKEN: STRONG,
      EMAIL_ALLOWED_SENDERS: "me@gmail.com",
      DB: fake as unknown as D1Database,
    } as unknown as Env
    const raw =
      "Authentication-Results: mx.cloudflare.net; spf=pass; dkim=pass; dmarc=pass\r\n" +
      "From: me@gmail.com\r\nSubject: order\r\n\r\nICCID 89852012345678901234"
    const message = {
      from: "me@gmail.com",
      rawSize: raw.length,
      raw: new Blob([raw]).stream(),
      forward: async () => {
        forwarded++
      },
    } as unknown as ForwardableEmailMessage

    const { logs, result } = await captureLogs(async () => {
      try {
        await ingestEmail(message, env)
        return "resolved"
      } catch (e) {
        return `rejected:${(e as Error).message}`
      }
    })
    expect(result).toStartWith("rejected:")
    expect(forwarded).toBe(0)
    expect(logs.join("\n")).toContain("migration failed")
    sqlite.close()
  })
})
