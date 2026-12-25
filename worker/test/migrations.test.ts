import { describe, expect, it } from "bun:test"
import { Database } from "bun:sqlite"
import { MIGRATIONS } from "../src/migrations"

const INIT_STATEMENTS = MIGRATIONS[0].statements

function execInit(db: Database) {
  for (const sql of INIT_STATEMENTS) db.query(sql).run()
}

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

function tableNames(db: Database): string[] {
  return (
    db
      .query(`SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'`)
      .all() as { name: string }[]
  )
    .map((r) => r.name)
    .sort()
}

function indexNames(db: Database): string[] {
  return (
    db.query(`SELECT name FROM sqlite_master WHERE type = 'index' AND name LIKE 'idx_%'`).all() as {
      name: string
    }[]
  ).map((r) => r.name)
}

describe("迁移内容（唯一来源 src/migrations.ts）", () => {
  it("空库执行后全部表与索引就绪", () => {
    const db = new Database(":memory:")
    execInit(db)
    for (const table of ALL_TABLES) expect(tableNames(db)).toContain(table)
    for (const index of [
      "idx_cards_updated",
      "idx_rules_updated",
      "idx_checkins_updated",
      "idx_bindings_updated",
      "idx_expenses_updated",
      "idx_app_notifications_created",
      "idx_fcm_tokens_token",
    ]) {
      expect(indexNames(db)).toContain(index)
    }
    db.close()
  })

  it("空库重复执行不报错且保留已有数据", () => {
    const db = new Database(":memory:")
    execInit(db)
    db.exec(
      `INSERT INTO cards (id, name, updatedAt, cardKind) VALUES ('c1', '测试卡', 100, 'PHYSICAL')`,
    )
    execInit(db)
    const row = db.query(`SELECT name, cardKind FROM cards WHERE id = 'c1'`).get() as {
      name: string
      cardKind: string
    }
    expect(row).toEqual({ name: "测试卡", cardKind: "PHYSICAL" })
    db.close()
  })

  it("模拟旧版线上库（已有 cardKind/expenses、无 d1_migrations 记录）可安全迁移且不丢数据", () => {
    const db = new Database(":memory:")
    // 旧线上库：已含 cardKind 和 expenses（此前手工执行过 0002），其余旧表也存在。
    db.exec(`
      CREATE TABLE cards (
        id TEXT PRIMARY KEY, name TEXT NOT NULL, number TEXT, carrier TEXT, ussdCode TEXT,
        regionIso TEXT, tolerance TEXT NOT NULL DEFAULT 'MID', note TEXT NOT NULL DEFAULT '',
        status TEXT NOT NULL DEFAULT 'ACTIVE', archivedAt INTEGER,
        zeroBalanceSinceEpochDay INTEGER, updatedAt INTEGER NOT NULL,
        deviceId TEXT NOT NULL DEFAULT '', deletedAt INTEGER, cardKind TEXT
      );
      CREATE TABLE expenses (
        id TEXT PRIMARY KEY, cardId TEXT, category TEXT NOT NULL, amount REAL NOT NULL,
        currency TEXT, occurredAt INTEGER NOT NULL, note TEXT NOT NULL DEFAULT '',
        sourceCheckinId TEXT, updatedAt INTEGER NOT NULL,
        deviceId TEXT NOT NULL DEFAULT '', deletedAt INTEGER
      );
      CREATE TABLE checkins (
        id TEXT PRIMARY KEY, cardId TEXT NOT NULL, ruleId TEXT, kind TEXT NOT NULL,
        occurredAt INTEGER NOT NULL, amount REAL, newExpiryEpochDay INTEGER,
        prevExpiryEpochDay INTEGER, newBalance REAL, note TEXT NOT NULL DEFAULT '',
        revokedAt INTEGER, deviceId TEXT NOT NULL DEFAULT '', updatedAt INTEGER NOT NULL
      );
      INSERT INTO cards (id, name, updatedAt, cardKind) VALUES ('c1', '老卡', 123, 'ESIM');
      INSERT INTO checkins (id, cardId, kind, occurredAt, amount, updatedAt)
        VALUES ('k1', 'c1', 'RECHARGE', 456, 100, 456);
      INSERT INTO expenses (id, cardId, category, amount, occurredAt, updatedAt)
        VALUES ('e1', 'c1', 'OTHER', 9, 789, 789);
    `)
    execInit(db)
    execInit(db)

    const cards = db.query(`SELECT id, name, cardKind FROM cards`).all()
    expect(cards).toEqual([{ id: "c1", name: "老卡", cardKind: "ESIM" }])
    const expenses = db
      .query(`SELECT id, amount FROM expenses ORDER BY id`)
      .all() as { id: string; amount: number }[]
    // 原有费用保留 + 历史充值只补一行（重复执行不重复）
    expect(expenses).toEqual([
      { id: "auto-k1", amount: 100 },
      { id: "e1", amount: 9 },
    ])
    for (const table of ALL_TABLES) expect(tableNames(db)).toContain(table)
    db.close()
  })
})
