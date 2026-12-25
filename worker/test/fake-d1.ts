import { Database } from "bun:sqlite"

export class FakeStmt {
  params: unknown[] = []
  constructor(readonly db: FakeD1, readonly sql: string) {}
  bind(...params: unknown[]) {
    this.params = params
    return this
  }
  async all<T = Record<string, unknown>>(): Promise<{ results: T[] }> {
    return { results: this.db.queryAll(this.sql, this.params) as T[] }
  }
  async first<T = Record<string, unknown>>(): Promise<T | null> {
    const rows = this.db.queryAll(this.sql, this.params)
    return (rows[0] as T) ?? null
  }
  async run(): Promise<unknown> {
    this.db.queryRun(this.sql, this.params)
    return { success: true }
  }
}

export class FakeD1 {
  prepareCalls = 0
  batchCalls = 0
  failBatchOnce = false
  failBatchAlways = false
  holdFirstBatch = false
  executed: string[] = []

  constructor(readonly db: Database) {}

  prepare(sql: string): FakeStmt {
    this.prepareCalls++
    return new FakeStmt(this, sql)
  }

  async batch(stmts: FakeStmt[]): Promise<unknown[]> {
    this.batchCalls++
    if (this.failBatchOnce) {
      this.failBatchOnce = false
      throw new Error("injected migration failure: secret-sql-detail")
    }
    if (this.failBatchAlways) throw new Error("injected migration failure: secret-sql-detail")
    if (this.holdFirstBatch && this.batchCalls === 1) {
      await new Promise<void>(() => {})
    }
    const tx = this.db.transaction(() => {
      for (const st of stmts) {
        this.executed.push(st.sql)
        this.queryRun(st.sql, st.params)
      }
    })
    tx()
    return []
  }

  queryAll(sql: string, params: unknown[]): Record<string, unknown>[] {
    return this.db.query(sql).all(...(params as never[])) as Record<string, unknown>[]
  }

  queryRun(sql: string, params: unknown[]): void {
    this.db.query(sql).run(...(params as never[]))
  }
}
