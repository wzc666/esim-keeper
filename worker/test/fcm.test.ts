import { describe, expect, it } from "bun:test"
import { fcmMessage, isUnregisteredToken, sendFcm, type FcmEnv } from "../src/fcm"

describe("fcmMessage", () => {
  it("data-only + 全部字符串值 + 高优先级", () => {
    const msg = fcmMessage("tok-1", {
      id: "rem-c1-20000",
      cardId: "c1",
      kind: "REMINDER",
      title: "eSIM 管家 · 保号提醒",
      body: "测试卡：剩 3 天",
      daysLeft: 3,
      createdAt: 123,
    }) as {
      message: { token: string; data: Record<string, string>; android: { priority: string } }
    }
    expect(msg.message.token).toBe("tok-1")
    expect(msg.message.android.priority).toBe("high")
    expect(msg.message.data.cardId).toBe("c1")
    expect(msg.message.data.daysLeft).toBe("3")
    expect(msg.message.data.body).toBe("测试卡：剩 3 天")
    expect(Object.values(msg.message.data).every((v) => typeof v === "string")).toBe(true)
  })

  it("无 cardId 时不带该字段", () => {
    const msg = fcmMessage("tok", {
      id: "x",
      cardId: null,
      kind: "REMINDER",
      title: "t",
      body: "b",
      daysLeft: null,
      createdAt: 1,
    }) as { message: { data: Record<string, string> } }
    expect("cardId" in msg.message.data).toBe(false)
    expect("daysLeft" in msg.message.data).toBe(false)
  })
})

describe("失效 token 清理", () => {
  const fcmError = (status: string, errorCode?: string) => ({
    error: {
      status,
      message: "x",
      details: errorCode
        ? [{ "@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", errorCode }]
        : undefined,
    },
  })

  it("只认 errorCode=UNREGISTERED", () => {
    expect(isUnregisteredToken(JSON.stringify(fcmError("NOT_FOUND", "UNREGISTERED")))).toBe(true)
    expect(isUnregisteredToken(JSON.stringify(fcmError("NOT_FOUND")))).toBe(false)
    expect(isUnregisteredToken(JSON.stringify(fcmError("INVALID_ARGUMENT", "INVALID_ARGUMENT")))).toBe(false)
    expect(isUnregisteredToken("<html>UNREGISTERED</html>")).toBe(false)
    expect(isUnregisteredToken("null")).toBe(false)
  })

  const deletedAfter = async (status: number, body: unknown): Promise<unknown[]> => {
    const pair = (await crypto.subtle.generateKey(
      { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" },
      true,
      ["sign", "verify"],
    )) as CryptoKeyPair
    const der = new Uint8Array((await crypto.subtle.exportKey("pkcs8", pair.privateKey)) as ArrayBuffer)
    const deleted: unknown[] = []
    const env = {
      FCM_SERVICE_ACCOUNT: JSON.stringify({
        project_id: "p",
        client_email: "sa@example.com",
        private_key: `-----BEGIN PRIVATE KEY-----${btoa(String.fromCharCode(...der))}-----END PRIVATE KEY-----`,
      }),
      DB: {
        prepare: () => ({
          all: async () => ({ results: [{ token: "t1" }, { token: "t2" }] }),
          bind: (token: unknown) => ({ run: async () => deleted.push(token) }),
        }),
      },
    } as unknown as FcmEnv
    const original = globalThis.fetch
    globalThis.fetch = (async (url: string) =>
      url.includes("oauth2")
        ? Response.json({ access_token: "a", expires_in: 3600 })
        : Response.json(body, { status })) as unknown as typeof fetch
    try {
      const note = { id: "1", cardId: null, kind: "REMINDER" as const, title: "t", body: "b", daysLeft: 1, createdAt: 1 }
      expect(await sendFcm(env, [note])).toHaveLength(2)
    } finally {
      globalThis.fetch = original
    }
    return deleted
  }

  it("项目配置错误（NOT_FOUND）不删除任何设备，UNREGISTERED 才删除", async () => {
    expect(await deletedAfter(404, fcmError("NOT_FOUND"))).toEqual([])
    expect(await deletedAfter(404, fcmError("NOT_FOUND", "UNREGISTERED"))).toEqual(["t1", "t2"])
  })
})
