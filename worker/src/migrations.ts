/**
 * 数据库迁移（唯一 schema 来源）。
 * 由 Worker 运行时在首次需要数据库时自动执行，不再依赖 wrangler d1 migrations。
 * 每条语句 + 版本记录在同一 DB.batch() 内执行，D1 batch 事务性保证原子。
 */

export interface Migration {
  version: number
  statements: string[]
}

export const CREATE_MIGRATIONS_TABLE =
  "CREATE TABLE IF NOT EXISTS schema_migrations (version INTEGER PRIMARY KEY, appliedAt INTEGER NOT NULL)"

export const MIGRATIONS: Migration[] = [
  {
    version: 1,
    statements: [
      `CREATE TABLE IF NOT EXISTS cards (
  id TEXT PRIMARY KEY,
  name TEXT NOT NULL,
  number TEXT,
  carrier TEXT,
  ussdCode TEXT,
  regionIso TEXT,
  tolerance TEXT NOT NULL DEFAULT 'MID',
  note TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'ACTIVE',
  archivedAt INTEGER,
  zeroBalanceSinceEpochDay INTEGER,
  updatedAt INTEGER NOT NULL,
  deviceId TEXT NOT NULL DEFAULT '',
  deletedAt INTEGER,
  cardKind TEXT
)`,
      `CREATE INDEX IF NOT EXISTS idx_cards_updated ON cards(updatedAt)`,
      `CREATE TABLE IF NOT EXISTS rules (
  id TEXT PRIMARY KEY,
  cardId TEXT NOT NULL,
  type TEXT NOT NULL,
  effectiveActivity TEXT,
  cycleDays INTEGER,
  expiryEpochDay INTEGER,
  startBasis TEXT,
  activateDeadlineEpochDay INTEGER,
  tiers TEXT,
  balanceMin REAL,
  zeroBalanceMonths INTEGER,
  windowDays INTEGER,
  baselineUnknown INTEGER NOT NULL DEFAULT 0,
  remindStartOverrideDays INTEGER,
  sourceUrl TEXT,
  verifiedAt INTEGER,
  updatedAt INTEGER NOT NULL,
  deviceId TEXT NOT NULL DEFAULT '',
  deletedAt INTEGER
)`,
      `CREATE INDEX IF NOT EXISTS idx_rules_updated ON rules(updatedAt)`,
      `CREATE TABLE IF NOT EXISTS checkins (
  id TEXT PRIMARY KEY,
  cardId TEXT NOT NULL,
  ruleId TEXT,
  kind TEXT NOT NULL,
  occurredAt INTEGER NOT NULL,
  amount REAL,
  newExpiryEpochDay INTEGER,
  prevExpiryEpochDay INTEGER,
  newBalance REAL,
  note TEXT NOT NULL DEFAULT '',
  revokedAt INTEGER,
  deviceId TEXT NOT NULL DEFAULT '',
  updatedAt INTEGER NOT NULL
)`,
      `CREATE INDEX IF NOT EXISTS idx_checkins_updated ON checkins(updatedAt)`,
      `CREATE TABLE IF NOT EXISTS bindings (
  id TEXT PRIMARY KEY,
  cardId TEXT NOT NULL,
  service TEXT NOT NULL,
  accountHint TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'BOUND',
  handledAt INTEGER,
  updatedAt INTEGER NOT NULL,
  deviceId TEXT NOT NULL DEFAULT '',
  deletedAt INTEGER
)`,
      `CREATE INDEX IF NOT EXISTS idx_bindings_updated ON bindings(updatedAt)`,
      `CREATE TABLE IF NOT EXISTS expenses (
  id TEXT PRIMARY KEY,
  cardId TEXT,
  category TEXT NOT NULL,
  amount REAL NOT NULL,
  currency TEXT,
  occurredAt INTEGER NOT NULL,
  note TEXT NOT NULL DEFAULT '',
  sourceCheckinId TEXT,
  updatedAt INTEGER NOT NULL,
  deviceId TEXT NOT NULL DEFAULT '',
  deletedAt INTEGER
)`,
      `CREATE INDEX IF NOT EXISTS idx_expenses_updated ON expenses(updatedAt)`,
      `CREATE TABLE IF NOT EXISTS notify_log (
  cardId TEXT NOT NULL,
  threshold INTEGER NOT NULL,
  day INTEGER NOT NULL,
  notifiedAt INTEGER NOT NULL,
  PRIMARY KEY (cardId, threshold, day)
)`,
      `CREATE TABLE IF NOT EXISTS app_notifications (
  id TEXT PRIMARY KEY,
  cardId TEXT,
  kind TEXT NOT NULL,
  title TEXT NOT NULL,
  body TEXT NOT NULL,
  daysLeft INTEGER,
  createdAt INTEGER NOT NULL
)`,
      `CREATE INDEX IF NOT EXISTS idx_app_notifications_created ON app_notifications(createdAt)`,
      `CREATE TABLE IF NOT EXISTS fcm_tokens (
  deviceId TEXT PRIMARY KEY,
  token TEXT NOT NULL,
  updatedAt INTEGER NOT NULL
)`,
      `CREATE INDEX IF NOT EXISTS idx_fcm_tokens_token ON fcm_tokens(token)`,
      `INSERT OR IGNORE INTO expenses
  (id, cardId, category, amount, currency, occurredAt, note, sourceCheckinId, updatedAt, deviceId, deletedAt)
SELECT 'auto-' || id, cardId, 'RECHARGE', amount, NULL, occurredAt, note, id, updatedAt, deviceId, revokedAt
FROM checkins WHERE kind = 'RECHARGE' AND amount IS NOT NULL AND amount > 0`,
    ],
  },
]

interface DbEnv { DB?: D1Database }

async function appliedVersions(db: D1Database): Promise<Set<number>> {
  const { results: tables } = await db
    .prepare(`SELECT name FROM sqlite_master WHERE type = 'table' AND name = 'schema_migrations'`)
    .all<{ name: string }>()
  if (!tables || tables.length === 0) return new Set()
  const { results } = await db
    .prepare(`SELECT version FROM schema_migrations`)
    .all<{ version: number }>()
  return new Set(
    (results ?? [])
      .map((r) => Number(r.version))
      .filter((v) => Number.isFinite(v)),
  )
}

/**
 * 执行尚未应用的迁移。不经过缓存，便于测试与显式重跑。
 * 并发安全：batch 失败后重新检查版本；若其他实例已完成则视为成功。
 */
export async function runMigrations(
  env: DbEnv,
  migrations: Migration[] = MIGRATIONS,
  now: number = Date.now(),
): Promise<void> {
  const db = env.DB
  if (!db) throw new Error("DB binding missing")
  const applied = await appliedVersions(db)
  for (const m of [...migrations].sort((a, b) => a.version - b.version)) {
    if (applied.has(m.version)) continue
    const stmts = [
      db.prepare(CREATE_MIGRATIONS_TABLE),
      ...m.statements.map((sql) => db.prepare(sql)),
      db.prepare(`INSERT INTO schema_migrations (version, appliedAt) VALUES (?, ?)`).bind(
        m.version,
        now,
      ),
    ]
    try {
      await db.batch(stmts)
    } catch (e) {
      // 另一个实例可能刚刚完成同一版本：复查版本，已完成则视为成功。
      // 复查自身失败时保留并抛出最初的迁移错误。
      let latest: Set<number> | null = null
      try {
        latest = await appliedVersions(db)
      } catch {
        latest = null
      }
      if (!latest || !latest.has(m.version)) throw e
    }
    applied.add(m.version)
  }
}

// 只缓存“已成功”状态（不共享进行中的 Promise，避免 Workers 跨请求 I/O 归属问题）
const migrated = new WeakSet<object>()

export function ensureMigrations(env: DbEnv): Promise<void> {
  const db = env.DB
  if (!db) return Promise.reject(new Error("DB binding missing"))
  const key = db as unknown as object
  if (migrated.has(key)) return Promise.resolve()
  return runMigrations(env).then(() => {
    migrated.add(key)
  })
}
