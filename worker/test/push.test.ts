import { describe, expect, it } from "bun:test"
import worker, { type Env } from "../src/index"

const STRONG = "a".repeat(64)

function envWith(db: unknown): Env {
  return { API_TOKEN: STRONG, DB: db } as unknown as Env
}

function pushRequest(records: unknown): Request {
  return new Request("https://example.test/push", {
    method: "POST",
    headers: { authorization: `Bearer ${STRONG}`, "content-type": "application/json" },
    body: JSON.stringify({ records }),
  })
}

/** 已迁移的 DB：迁移查询正常返回，业务 SQL 走 handler（默认抛错防误触） */
function migratedDb(handler: { prepare?: (sql: string) => unknown; batch?: (stmts: unknown[]) => Promise<unknown> } = {}) {
  return {
    prepare(sql: string) {
      if (sql.includes("SELECT version FROM schema_migrations")) {
        return { async all() { return { results: [{ version: 1 }] } } }
      }
      if (sql.includes("schema_migrations") && sql.includes("sqlite_master")) {
        return { async all() { return { results: [{ name: "schema_migrations" }] } } }
      }
      if (handler.prepare) return handler.prepare(sql)
      throw new Error("DB must not be touched")
    },
    batch(stmts: unknown[]) {
      if (handler.batch) return handler.batch(stmts)
      throw new Error("DB must not be touched")
    },
  }
}

const untouchedDb = () => migratedDb()

describe("/push 错误码", () => {
  it("未知表返回 400 且不触碰 D1", async () => {
    const res = await worker.fetch(pushRequest([{ table: "secrets", row: { id: "x", updatedAt: 1 } }]), envWith(untouchedDb()))
    expect(res.status).toBe(400)
    expect(await res.text()).not.toContain("SQL")
  })

  it("缺必填字段返回 400 且不触碰 D1", async () => {
    const res = await worker.fetch(pushRequest([{ table: "cards", row: { name: "无 id" } }]), envWith(untouchedDb()))
    expect(res.status).toBe(400)
  })

  it("非法记录返回 400", async () => {
    const res = await worker.fetch(pushRequest([{ table: "cards", row: "not-an-object" }]), envWith(untouchedDb()))
    expect(res.status).toBe(400)
    const res2 = await worker.fetch(pushRequest(["not-an-object"]), envWith(untouchedDb()))
    expect(res2.status).toBe(400)
  })

  it("D1 约束错误返回 400，响应不带 SQL 细节", async () => {
    const db = migratedDb({
      prepare: () => ({ bind() { return this } }),
      async batch() {
        throw new Error("D1_ERROR: NOT NULL constraint failed: cards.name")
      },
    })
    const res = await worker.fetch(
      pushRequest([{ table: "cards", row: { id: "c1", name: "卡", updatedAt: 1 } }]),
      envWith(db),
    )
    expect(res.status).toBe(400)
    const body = await res.text()
    expect(body).not.toContain("NOT NULL")
    expect(body).not.toContain("D1_ERROR")
  })

  it("其他数据库异常返回 500，响应不带 SQL 细节", async () => {
    const db = migratedDb({
      prepare: () => ({ bind() { return this } }),
      async batch() {
        throw new Error("D1_ERROR: no such table: cards SQLITE_ERROR")
      },
    })
    const res = await worker.fetch(
      pushRequest([{ table: "cards", row: { id: "c1", name: "卡", updatedAt: 1 } }]),
      envWith(db),
    )
    expect(res.status).toBe(500)
    const body = await res.text()
    expect(body).not.toContain("no such table")
    expect(body).not.toContain("SQLITE")
  })

  it("成功路径返回 pushed 条数", async () => {
    let bound = 0
    const db = migratedDb({
      prepare: () => ({ bind() { bound++; return this } }),
      async batch() {
        return []
      },
    })
    const res = await worker.fetch(
      pushRequest([
        { table: "cards", row: { id: "c1", name: "卡", updatedAt: 1 } },
        { table: "rules", row: { id: "r1", cardId: "c1", type: "RECHARGE", updatedAt: 1 } },
      ]),
      envWith(db),
    )
    expect(res.status).toBe(200)
    expect((await res.json()).pushed).toBe(2)
    expect(bound).toBe(2)
  })
})
