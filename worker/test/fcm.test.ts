import { describe, expect, it } from "bun:test"
import { fcmMessage } from "../src/fcm"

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
