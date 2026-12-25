/**
 * 订单邮件解析（N15；TS 移植 Android OrderEmailParser，同一规则集语义）。
 * 只认无歧义格式；失败字段留空不抛异常（解析失败建空草稿）。
 */

export interface ParsedOrder {
  iccid: string | null
  regionIso: string | null
  dates: string[] // yyyy-mm-dd
  amounts: string[] // "HKD 15"
}

// 89 开头，滤掉空格/横线后 19-20 位
const ICCID_RE = /\b89[\d][\d\s\-]{15,20}\d\b/
const ISO_DATE_RE = /\b(\d{4})[-/](\d{1,2})[-/](\d{1,2})\b/g
const CN_DATE_RE = /(\d{4})年(\d{1,2})月(\d{1,2})日/g
const AMOUNT_RE = /(?:HKD|HK\$|US\$|USD|RMB|CNY|NT\$|\$|¥)\s*(\d+(?:\.\d{1,2})?)/g

/** 与 Android RegionTable 同源小表 */
const REGION_BY_CC: Record<string, string> = {
  "852": "HK",
  "86": "CN",
  "44": "GB",
  "1": "US",
  "81": "JP",
  "65": "SG",
  "853": "MO",
  "886": "TW",
  "63": "PH",
  "61": "AU",
  "49": "DE",
  "33": "FR",
}

export function parseIccid(raw: string): { iccid: string; regionIso: string | null } | null {
  const digits = raw.replace(/\D/g, "")
  if (digits.length !== 19 && digits.length !== 20) return null
  if (!digits.startsWith("89")) return null
  let regionIso: string | null = null
  for (const len of [3, 2, 1]) {
    const cc = digits.slice(2, 2 + len)
    if (REGION_BY_CC[cc]) {
      regionIso = REGION_BY_CC[cc]
      break
    }
  }
  return { iccid: digits, regionIso }
}

export function parseOrder(text: string): ParsedOrder {
  const iccidMatch = text.match(ICCID_RE)
  const iccidInfo = iccidMatch ? parseIccid(iccidMatch[0]) : null

  const dates = new Set<string>()
  for (const m of text.matchAll(ISO_DATE_RE)) {
    const [, y, mo, d] = m
    dates.add(`${y}-${mo.padStart(2, "0")}-${d.padStart(2, "0")}`)
  }
  for (const m of text.matchAll(CN_DATE_RE)) {
    const [, y, mo, d] = m
    dates.add(`${y}-${mo.padStart(2, "0")}-${d.padStart(2, "0")}`)
  }

  const amounts: string[] = []
  for (const m of text.matchAll(AMOUNT_RE)) {
    const token = m[0]
    const cur = token.includes("HK") ? "HKD"
      : token.includes("US") ? "USD"
      : token.includes("RMB") || token.includes("CNY") ? "CNY"
      : token.includes("NT") ? "TWD"
      : "USD"
    amounts.push(`${cur} ${m[1]}`)
  }

  return {
    iccid: iccidInfo?.iccid ?? null,
    regionIso: iccidInfo?.regionIso ?? null,
    dates: [...dates].sort(),
    amounts,
  }
}
