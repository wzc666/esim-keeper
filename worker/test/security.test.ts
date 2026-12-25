import { describe, expect, it } from "bun:test"
import worker, {
  authorized,
  cloudflareDmarcPass,
  emailSenderAllowed,
  EMAIL_INGEST_DISABLED_REASON,
  firstHeader,
  ingestEmail,
  senderAddress,
  type Env,
} from "../src/index"

const STRONG = "a".repeat(64)
const envWith = (token?: string) => ({ API_TOKEN: token } as unknown as Env)
const requestWith = (authorization?: string) =>
  new Request("https://example.test/pull", {
    headers: authorization === undefined ? {} : { authorization },
  })

describe("authorized", () => {
  it("接受完全匹配的 Bearer Token", () => {
    expect(authorized(requestWith(`Bearer ${STRONG}`), envWith(STRONG))).toBe(true)
  })

  it("拒绝同长度但内容不同的 Token", () => {
    expect(authorized(requestWith(`Bearer ${"b".repeat(64)}`), envWith(STRONG))).toBe(false)
  })

  it("拒绝长度不同的 Token", () => {
    expect(authorized(requestWith(`Bearer ${"a".repeat(63)}`), envWith(STRONG))).toBe(false)
    expect(authorized(requestWith(`Bearer ${STRONG}a`), envWith(STRONG))).toBe(false)
  })

  it("拒绝缺失/错误 scheme/多余空格", () => {
    expect(authorized(requestWith(), envWith(STRONG))).toBe(false)
    expect(authorized(requestWith(STRONG), envWith(STRONG))).toBe(false)
    expect(authorized(requestWith(`bearer ${STRONG}`), envWith(STRONG))).toBe(false)
    expect(authorized(requestWith(`Bearer${STRONG}`), envWith(STRONG))).toBe(false)
    expect(authorized(requestWith(`Bearer  ${STRONG}`), envWith(STRONG))).toBe(false)
  })

  it("未配置 Token 时 fail closed", () => {
    expect(authorized(requestWith(`Bearer ${STRONG}`), envWith())).toBe(false)
  })

  it("配置的 Token 短于 32 字符时一律拒绝（强制轮换）", () => {
    const weak = "short-token-123"
    expect(authorized(requestWith(`Bearer ${weak}`), envWith(weak))).toBe(false)
    expect(authorized(requestWith(`Bearer ${"c".repeat(31)}`), envWith("c".repeat(31)))).toBe(false)
  })

  it("32 字符为最小可接受长度", () => {
    const token = "x".repeat(32)
    expect(authorized(requestWith(`Bearer ${token}`), envWith(token))).toBe(true)
  })
})

describe("senderAddress", () => {
  it("从显示名中提取并归一化地址", () => {
    expect(senderAddress("Alice <Alice@Example.COM>")).toBe("alice@example.com")
    expect(senderAddress("bob@example.com")).toBe("bob@example.com")
  })
})

describe("emailSenderAllowed", () => {
  it("精确地址匹配（忽略大小写与显示名）", () => {
    expect(emailSenderAllowed("Me <ME@Gmail.com>", "me@gmail.com")).toBe(true)
  })

  it("支持 @domain 规则与多规则列表", () => {
    expect(emailSenderAllowed("a@shop.example", "@shop.example")).toBe(true)
    expect(emailSenderAllowed("b@shop.example", " me@gmail.com , @shop.example ")).toBe(true)
  })

  it("拒绝列表外发件人", () => {
    expect(emailSenderAllowed("attacker@evil.test", "me@gmail.com")).toBe(false)
    expect(emailSenderAllowed("me@gmail.com.evil.test", "me@gmail.com")).toBe(false)
  })

  it("空/未配置允许列表时 fail closed", () => {
    expect(emailSenderAllowed("me@gmail.com", undefined)).toBe(false)
    expect(emailSenderAllowed("me@gmail.com", "  , ")).toBe(false)
  })

  it("拒绝畸形地址", () => {
    expect(emailSenderAllowed("not-an-email", "@gmail.com")).toBe(false)
    expect(emailSenderAllowed("", "@gmail.com")).toBe(false)
    expect(emailSenderAllowed("@gmail.com", "@gmail.com")).toBe(false)
  })
})

describe("firstHeader", () => {
  it("提取首个匹配头并展开折行", () => {
    const raw = "From: Me <me@gmail.com>\r\nX-Test: a\r\n b\r\n\r\nbody"
    expect(firstHeader(raw, "from")).toBe("Me <me@gmail.com>")
    expect(firstHeader(raw, "x-test")).toBe("a b")
  })

  it("大小写不敏感，重复头只取第一个", () => {
    expect(firstHeader("From: first@a.test\r\nfrom: second@b.test\r\n\r\n", "FROM")).toBe("first@a.test")
  })

  it("缺失返回 null", () => {
    expect(firstHeader("Subject: x\r\n\r\n", "from")).toBeNull()
  })
})

describe("cloudflareDmarcPass", () => {
  const wrap = (value: string) => `Authentication-Results: ${value}\r\nFrom: me@gmail.com\r\n\r\n`

  it("Cloudflare 首条 dmarc=pass", () => {
    expect(cloudflareDmarcPass(wrap("mx.cloudflare.net; spf=pass; dkim=pass; dmarc=pass"))).toBe(true)
  })

  it("dmarc fail / 伪造 authserv-id / 缺失均拒绝", () => {
    expect(cloudflareDmarcPass(wrap("mx.cloudflare.net; spf=pass; dmarc=fail"))).toBe(false)
    expect(cloudflareDmarcPass(wrap("evil.example; dmarc=pass"))).toBe(false)
    expect(cloudflareDmarcPass("From: me@gmail.com\r\n\r\n")).toBe(false)
  })

  it("只认第一条 Authentication-Results", () => {
    const raw =
      "Authentication-Results: evil.example; dmarc=fail\r\n" +
      "Authentication-Results: mx.cloudflare.net; dmarc=pass\r\n\r\n"
    expect(cloudflareDmarcPass(raw)).toBe(false)
  })
})

describe("email handler 已停用", () => {
  it("即使发件人与 DMARC 都合法也直接退信：不读正文、不碰 D1、不转发", async () => {
    const reasons: string[] = []
    const trap = () => {
      throw new Error("must not be touched")
    }
    const message = {
      from: "me@gmail.com",
      rawSize: 10,
      get raw() {
        return trap()
      },
      forward: trap,
      setReject: (reason: string) => reasons.push(reason),
    } as unknown as ForwardableEmailMessage
    await worker.email(message)
    expect(reasons).toEqual([EMAIL_INGEST_DISABLED_REASON])
  })
})

describe("ingestEmail 守卫顺序（停用期间保留）", () => {
  const envWithDbTrap = (): { env: Env; touched: () => boolean } => {
    let touched = false
    const env = {
      API_TOKEN: STRONG,
      EMAIL_ALLOWED_SENDERS: "me@gmail.com",
      DB: {
        prepare() {
          touched = true
          throw new Error("DB must not be touched")
        },
      },
    } as unknown as Env
    return { env, touched: () => touched }
  }
  const message = (raw: string, rawSize = raw.length) =>
    ({ from: "envelope@spoofed.test", rawSize, raw: new Blob([raw]).stream(), forward: async () => {} }) as unknown as ForwardableEmailMessage

  it("列表外 From 头在触碰 D1 前被丢弃（envelope from 不参与判定）", async () => {
    const s = envWithDbTrap()
    await ingestEmail(message("From: attacker@evil.test\r\n\r\nbody"), s.env)
    expect(s.touched()).toBe(false)
  })

  it("DMARC 未通过时在触碰 D1 前被丢弃", async () => {
    const s = envWithDbTrap()
    await ingestEmail(message("From: me@gmail.com\r\nSubject: order\r\n\r\nbody"), s.env)
    expect(s.touched()).toBe(false)
  })

  it("允许列表 + DMARC pass 才进入 D1 流程", async () => {
    let queried = 0
    const env = {
      API_TOKEN: STRONG,
      EMAIL_ALLOWED_SENDERS: "me@gmail.com",
      DB: {
        prepare(sql: string) {
          queried++
          if (sql.includes("schema_migrations") && sql.includes("sqlite_master")) {
            return { all: async () => ({ results: [{ name: "schema_migrations" }] }), bind() { return this }, first: async () => null, run: async () => ({}) }
          }
          if (sql.includes("SELECT version FROM schema_migrations")) {
            return { all: async () => ({ results: [{ version: 1 }] }), bind() { return this }, first: async () => null, run: async () => ({}) }
          }
          return {
            bind() { return this },
            all: async () => ({ results: [] }),
            first: async () => null,
            run: async () => ({}),
          }
        },
        async batch() {
          return []
        },
      },
    } as unknown as Env
    const raw =
      "Authentication-Results: mx.cloudflare.net; spf=pass; dkim=pass; dmarc=pass\r\n" +
      "From: me@gmail.com\r\nSubject: order\r\n\r\nICCID 89852012345678901234"
    await ingestEmail(message(raw), env)
    expect(queried).toBeGreaterThan(0)
  })

  it("超大邮件在触碰 D1 前被丢弃", async () => {
    const s = envWithDbTrap()
    await ingestEmail(message("From: me@gmail.com\r\n\r\n", 600_000), s.env)
    expect(s.touched()).toBe(false)
  })
})
