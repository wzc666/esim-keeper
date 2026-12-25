import { describe, expect, it } from "bun:test"
import { Database } from "bun:sqlite"
import { FakeD1 } from "./fake-d1"
import {
  MIGRATIONS,
  ensureMigrations,
  runMigrations,
  type Migration,
} from "../src/migrations"

const ALL_TABLES = [
  "cards",
  "rules",
  "checkins",
  "bindings",
  "expenses",
  "notify_log",
  "app_notifications",
  "fcm_tokens",
]

function asEnv(fake: FakeD1) {
  return { DB: fake as unknown as D1Database }
}

function tableNames(db: Database): string[] {
  return (
    db
      .query(`SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'`)
      .all() as { name: string }[]
  )
    .map((r) => r.name)
    .sort()
}

function schemaVersions(db: Database): number[] {
  return (db.query(`SELECT version FROM schema_migrations ORDER BY version`).all() as { version: number }[])
    .map((r) => r.version)
}

function runRaw(db: Database, statements: string[]) {
  for (const sql of statements) db.query(sql).run()
}

function oldDb(): Database {
  const db = new Database(":memory:")
  // 旧线上库：已有全部表与索引，但没有任何迁移记录
  runRaw(db, MIGRATIONS[0].statements)
  db.query(`INSERT INTO cards (id, name, updatedAt, cardKind) VALUES ('c1', '老卡', 123, 'ESIM')`).run()
  db.query(
    `INSERT INTO checkins (id, cardId, kind, occurredAt, amount, updatedAt)
     VALUES ('k1', 'c1', 'RECHARGE', 456, 100, 456)`,
  ).run()
  db.query(
    `INSERT INTO expenses (id, cardId, category, amount, occurredAt, updatedAt)
     VALUES ('e1', 'c1', 'OTHER', 9, 789, 789)`,
  ).run()
  return db
}

describe("runtime migrations", () => {
  it("空库：一次迁移建齐全部表/索引并记录版本", async () => {
    const sqlite = new Database(":memory:")
    const env = asEnv(new FakeD1(sqlite))
    await ensureMigrations(env)
    for (const table of [...ALL_TABLES, "schema_migrations"]) {
      expect(tableNames(sqlite)).toContain(table)
    }
    expect(schemaVersions(sqlite)).toEqual([1])
    sqlite.close()
  })

  it("旧线上库（已有全部表但无迁移记录）：不丢数据、回填费用不重复、可重复执行", async () => {
    const sqlite = oldDb()
    const env = asEnv(new FakeD1(sqlite))
    await ensureMigrations(env)
    expect(sqlite.query(`SELECT id, name, cardKind FROM cards`).all()).toEqual([
      { id: "c1", name: "老卡", cardKind: "ESIM" },
    ])
    expect(schemaVersions(sqlite)).toEqual([1])
    const expenses = sqlite
      .query(`SELECT id, amount FROM expenses ORDER BY id`)
      .all() as { id: string; amount: number }[]
    expect(expenses).toEqual([
      { id: "auto-k1", amount: 100 },
      { id: "e1", amount: 9 },
    ])
    // 绕过缓存直接再跑一次（模拟重新部署/新实例）仍不重复
    await runMigrations(env)
    expect(schemaVersions(sqlite)).toEqual([1])
    expect(
      sqlite.query(`SELECT COUNT(*) AS n FROM expenses WHERE id = 'auto-k1'`).get() as { n: number },
    ).toEqual({ n: 1 })
    sqlite.close()
  })

  it("wrangler 迁移过的库（有 d1_migrations）：兼容且不丢数据、不重复补费用", async () => {
    const sqlite = oldDb()
    sqlite.query(`CREATE TABLE d1_migrations (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE, applied_at TEXT)`).run()
    sqlite.query(`INSERT INTO d1_migrations (name, applied_at) VALUES ('0001_init.sql', '2026-01-01')`).run()
    const env = asEnv(new FakeD1(sqlite))
    await ensureMigrations(env)
    expect(sqlite.query(`SELECT name FROM d1_migrations`).all()).toEqual([{ name: "0001_init.sql" }])
    expect(schemaVersions(sqlite)).toEqual([1])
    expect(
      sqlite.query(`SELECT COUNT(*) AS n FROM expenses WHERE id = 'auto-k1'`).get() as { n: number },
    ).toEqual({ n: 1 })
    expect((sqlite.query(`SELECT COUNT(*) AS n FROM cards`).get() as { n: number }).n).toBe(1)
    sqlite.close()
  })

  it("库版本比代码新（回滚代码）时不报错、不降级", async () => {
    const sqlite = new Database(":memory:")
    sqlite.query(`CREATE TABLE schema_migrations (version INTEGER PRIMARY KEY, appliedAt INTEGER NOT NULL)`).run()
    sqlite.query(`INSERT INTO schema_migrations (version, appliedAt) VALUES (1, 1), (2, 2)`).run()
    sqlite.query(`CREATE TABLE future_feature (id TEXT PRIMARY KEY)`).run()
    const fake = new FakeD1(sqlite)
    await ensureMigrations(asEnv(fake))
    expect(schemaVersions(sqlite)).toEqual([1, 2])
    expect(tableNames(sqlite)).toContain("future_feature")
    expect(fake.batchCalls).toBe(0)
    sqlite.close()
  })

  it("同一实例成功后缓存，重复调用不再访问 DB", async () => {
    const sqlite = new Database(":memory:")
    const fake = new FakeD1(sqlite)
    const env = asEnv(fake)
    await ensureMigrations(env)
    const prepareAfterFirst = fake.prepareCalls
    await ensureMigrations(env)
    await ensureMigrations(env)
    expect(fake.prepareCalls).toBe(prepareAfterFirst)
    expect(fake.batchCalls).toBe(1)
    sqlite.close()
  })

  it("两个实例并发迁移：后到者遇到冲突后复查版本并视为成功", async () => {
    const sqlite = new Database(":memory:")
    const fake1 = new FakeD1(sqlite)
    const fake2 = new FakeD1(sqlite)
    await Promise.all([ensureMigrations(asEnv(fake1)), ensureMigrations(asEnv(fake2))])
    expect(schemaVersions(sqlite)).toEqual([1])
    // 两次都尝试过 batch，失败方复查后成功
    expect(fake1.batchCalls + fake2.batchCalls).toBeGreaterThanOrEqual(2)
    expect(ALL_TABLES.every((t) => tableNames(sqlite).includes(t))).toBe(true)
    sqlite.close()
  })

  it("迁移中途失败整体回滚，修复后可重试成功", async () => {
    const sqlite = new Database(":memory:")
    const broken: Migration[] = [
      {
        version: 1,
        statements: ["CREATE TABLE partial_one (id TEXT PRIMARY KEY)", "INSERT INTO missing_table VALUES (1)"],
      },
    ]
    const env = asEnv(new FakeD1(sqlite))
    await expect(runMigrations(env, broken)).rejects.toThrow()
    expect(tableNames(sqlite)).not.toContain("partial_one")
    expect(tableNames(sqlite)).not.toContain("schema_migrations")

    await runMigrations(env, [
      { version: 1, statements: ["CREATE TABLE partial_one (id TEXT PRIMARY KEY)"] },
    ])
    expect(tableNames(sqlite)).toContain("partial_one")
    expect(schemaVersions(sqlite)).toEqual([1])
    sqlite.close()
  })

  it("同一 DB 对象：第一个调用的 batch 永不返回时，第二个调用仍能独立完成", async () => {
    const sqlite = new Database(":memory:")
    const fake = new FakeD1(sqlite)
    fake.holdFirstBatch = true
    const env = asEnv(fake)
    let firstSettled = false
    const first = ensureMigrations(env).then(
      () => {
        firstSettled = true
      },
      () => {
        firstSettled = true
      },
    )
    // 等第一个调用进入并卡在 batch
    await new Promise((resolve) => setTimeout(resolve, 0))
    expect(fake.batchCalls).toBe(1)

    await ensureMigrations(env)
    await Promise.resolve()
    expect(firstSettled).toBe(false)
    expect(schemaVersions(sqlite)).toEqual([1])

    // 成功后后续调用走缓存
    const prepareAfter = fake.prepareCalls
    await ensureMigrations(env)
    expect(fake.prepareCalls).toBe(prepareAfter)
    void first
    sqlite.close()
  })

  it("同一 DB 对象并发调用两次都成功且只有一条版本记录", async () => {
    const sqlite = new Database(":memory:")
    const fake = new FakeD1(sqlite)
    const env = asEnv(fake)
    await Promise.all([ensureMigrations(env), ensureMigrations(env)])
    expect(schemaVersions(sqlite)).toEqual([1])
    expect(fake.batchCalls).toBe(2)
    expect(
      sqlite.query(`SELECT COUNT(*) AS n FROM schema_migrations`).get() as { n: number },
    ).toEqual({ n: 1 })
    sqlite.close()
  })

  it("batch 失败且复查也失败时，抛出最初的迁移错误", async () => {
    let allCalls = 0
    const db = {
      prepare() {
        return {
          bind() {
            return this
          },
          async all() {
            allCalls++
            if (allCalls === 1) return { results: [] }
            throw new Error("recheck query failed")
          },
        }
      },
      async batch() {
        throw new Error("original migration error")
      },
    }
    const err = await runMigrations({ DB: db as unknown as D1Database }).then(
      () => null,
      (e) => e,
    )
    expect(err).toBeInstanceOf(Error)
    expect((err as Error).message).toBe("original migration error")
  })

  it("失败不缓存：下次调用会重试并成功", async () => {
    const sqlite = new Database(":memory:")
    const fake = new FakeD1(sqlite)
    fake.failBatchOnce = true
    const env = asEnv(fake)
    await expect(ensureMigrations(env)).rejects.toThrow()
    await ensureMigrations(env)
    expect(schemaVersions(sqlite)).toEqual([1])
    expect(fake.batchCalls).toBe(2)
    sqlite.close()
  })

  it("新增版本 2 后只执行版本 2 的语句", async () => {
    const sqlite = new Database(":memory:")
    const fake = new FakeD1(sqlite)
    const env = asEnv(fake)
    const v1: Migration[] = [{ version: 1, statements: ["CREATE TABLE v1_table (id TEXT PRIMARY KEY)"] }]
    await runMigrations(env, v1)
    fake.executed = []
    const v2: Migration = { version: 2, statements: ["CREATE TABLE v2_table (id TEXT PRIMARY KEY)"] }
    await runMigrations(env, [...v1, v2])
    expect(schemaVersions(sqlite)).toEqual([1, 2])
    expect(tableNames(sqlite)).toContain("v2_table")
    const executed = fake.executed.join("\n")
    expect(executed).toContain("CREATE TABLE v2_table")
    expect(executed).not.toContain("CREATE TABLE v1_table")
    sqlite.close()
  })
})
