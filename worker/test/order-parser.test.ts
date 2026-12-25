import { describe, expect, it } from "bun:test"
import { parseIccid, parseOrder } from "../src/order-parser"

describe("parseIccid", () => {
  it("香港 ICCID 带分隔符", () => {
    const r = parseIccid("8985 2012 3456 7890 1234")
    expect(r?.iccid).toBe("89852012345678901234")
    expect(r?.regionIso).toBe("HK")
  })

  it("大陆两位国家码", () => {
    expect(parseIccid("89861001234567890123")?.regionIso).toBe("CN")
  })

  it("未收录国家 → 地区 null，ICCID 仍有效", () => {
    const r = parseIccid("8999111234567890123")
    expect(r?.iccid).toBe("8999111234567890123")
    expect(r?.regionIso).toBe(null)
  })

  it("非法输入 null（不抛异常）", () => {
    expect(parseIccid("12345")).toBe(null)
    expect(parseIccid("")).toBe(null)
    expect(parseIccid("不是卡号")).toBe(null)
  })
})

describe("parseOrder", () => {
  it("ClubSim 风格邮件：ICCID + ISO 日期 + HKD 金额", () => {
    const text = [
      "感謝你購買 CLUB Sim 服務。",
      "ICCID: 8985 2012 3456 7890 1234",
      "你已購買「亞洲 24 小時通行證」HK$15。",
      "服務有效期至 2027-11-20。",
    ].join("\n")
    const p = parseOrder(text)
    expect(p.iccid).toBe("89852012345678901234")
    expect(p.regionIso).toBe("HK")
    expect(p.dates).toContain("2027-11-20")
    expect(p.amounts).toContain("HKD 15")
  })

  it("Airalo 风格 + 中文日期", () => {
    const text = [
      "Your eSIM order #A-88231 has been confirmed.",
      "ICCID 8985 2011 2233 4455 6677",
      "valid until 2026年12月1日.",
      "Total: US$4.50",
    ].join("\n")
    const p = parseOrder(text)
    expect(p.iccid).toBe("89852011223344556677")
    expect(p.dates).toContain("2026-12-01")
    expect(p.amounts).toContain("USD 4.50")
  })

  it("无 ICCID 失败样本：字段留空不抛异常", () => {
    const p = parseOrder("感谢购买！这是一封不含卡号的邮件，有效期 2026-11-30。")
    expect(p.iccid).toBe(null)
    expect(p.dates).toContain("2026-11-30")
    expect(p.amounts.length).toBe(0)
  })
})
