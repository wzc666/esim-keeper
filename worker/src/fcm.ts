/**
 * FCM HTTP v1 发送（与 TG/邮件同一批 AppNotification）。
 * 认证：服务账号私钥 → RS256 JWT → oauth2 token（模块级缓存）。
 * 客户端注册的 token 存 D1 fcm_tokens；失效 token 自动清理。
 */

import type { AppNotification } from "./app-notify"

export interface FcmEnv {
  DB: D1Database
  FCM_SERVICE_ACCOUNT?: string
}

interface ServiceAccount {
  project_id: string
  client_email: string
  private_key: string
  private_key_id?: string
  token_uri?: string
}

const SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
const DEFAULT_TOKEN_URI = "https://oauth2.googleapis.com/token"

let cache: { key: string; token: string; exp: number } | null = null

export function base64url(bytes: Uint8Array): string {
  let binary = ""
  for (const b of bytes) binary += String.fromCharCode(b)
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "")
}

function base64urlText(text: string): string {
  return base64url(new TextEncoder().encode(text))
}

function pemToDer(pem: string): Uint8Array {
  const body = pem
    .replace(/-----BEGIN PRIVATE KEY-----/, "")
    .replace(/-----END PRIVATE KEY-----/, "")
    .replace(/\s+/g, "")
  const binary = atob(body)
  const der = new Uint8Array(binary.length)
  for (let i = 0; i < binary.length; i++) der[i] = binary.charCodeAt(i)
  return der
}

/** 服务账号 → OAuth2 access token（提前 60s 失效，避免边界） */
async function accessToken(sa: ServiceAccount): Promise<string> {
  const now = Math.floor(Date.now() / 1000)
  const key = `${sa.client_email}:${sa.private_key_id ?? sa.private_key.slice(-24)}`
  if (cache && cache.key === key && cache.exp - 60 > now) return cache.token

  const tokenUri = sa.token_uri ?? DEFAULT_TOKEN_URI
  const header = base64urlText(JSON.stringify({ alg: "RS256", typ: "JWT" }))
  const claims = base64urlText(
    JSON.stringify({ iss: sa.client_email, scope: SCOPE, aud: tokenUri, iat: now, exp: now + 3600 }),
  )
  const signingInput = `${header}.${claims}`
  const cryptoKey = await crypto.subtle.importKey(
    "pkcs8",
    pemToDer(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  )
  const signature = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", cryptoKey, new TextEncoder().encode(signingInput)),
  )
  const assertion = `${signingInput}.${base64url(signature)}`

  const resp = await fetch(tokenUri, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }).toString(),
  })
  if (!resp.ok) throw new Error(`oauth ${resp.status}`)
  const data = (await resp.json()) as { access_token: string; expires_in: number }
  cache = { key, token: data.access_token, exp: now + data.expires_in }
  return data.access_token
}

/** data-only：App 收到后走 AppNotifier，保证渠道/文案/深链与轮询一致 */
export function fcmMessage(token: string, n: AppNotification): Record<string, unknown> {
  const data: Record<string, string> = {
    id: n.id,
    kind: n.kind,
    title: n.title,
    body: n.body,
  }
  if (n.cardId) data.cardId = n.cardId
  if (n.daysLeft != null) data.daysLeft = String(n.daysLeft)
  return { message: { token, data, android: { priority: "high" } } }
}

/**
 * 只有 FCM 明确返回 errorCode=UNREGISTERED 才说明 token 已失效。
 * NOT_FOUND / INVALID_ARGUMENT 也可能是项目配置或消息体问题，据此删除会误清全部设备。
 */
export function isUnregisteredToken(body: string): boolean {
  try {
    const details = (JSON.parse(body) as { error?: { details?: unknown } }).error?.details
    return (
      Array.isArray(details) &&
      details.some((d) => (d as { errorCode?: unknown } | null)?.errorCode === "UNREGISTERED")
    )
  } catch {
    return false
  }
}

/**
 * 向所有已注册设备发送。返回错误串（空 = 全成功）；
 * 未配置/无 token 时静默跳过（机器上尚未建表也不会拖垮 cron）。
 */
export async function sendFcm(env: FcmEnv, notifications: AppNotification[]): Promise<string[]> {
  if (!env.FCM_SERVICE_ACCOUNT || notifications.length === 0) return []

  let sa: ServiceAccount
  try {
    sa = JSON.parse(env.FCM_SERVICE_ACCOUNT)
  } catch {
    return ["fcm service account json invalid"]
  }

  const { results } = await env.DB.prepare(`SELECT token FROM fcm_tokens`).all<{ token: string }>()
  const tokens = (results ?? []).map((r) => r.token).filter(Boolean)
  if (tokens.length === 0) return []

  const errors: string[] = []
  let access = await accessToken(sa)
  const endpoint = `https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`

  for (const n of notifications) {
    for (const token of tokens) {
      const send = () =>
        fetch(endpoint, {
          method: "POST",
          headers: { "content-type": "application/json", authorization: `Bearer ${access}` },
          body: JSON.stringify(fcmMessage(token, n)),
        })
      try {
        let resp = await send()
        if (resp.status === 401) {
          cache = null
          access = await accessToken(sa)
          resp = await send()
        }
        if (!resp.ok) {
          const text = await resp.text()
          // token 已失效：删掉，避免每轮重试
          if (isUnregisteredToken(text)) {
            await env.DB.prepare(`DELETE FROM fcm_tokens WHERE token = ?`).bind(token).run()
          }
          errors.push(`fcm ${resp.status} ${text.slice(0, 140)}`)
        }
      } catch (e) {
        errors.push(`fcm ${(e as Error).message}`)
      }
    }
  }
  return errors
}
