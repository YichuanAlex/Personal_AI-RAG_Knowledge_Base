import { getAgentrtHttpPrefix } from "./AgentrtHttp"
import { getSessionRequestHeaders } from "./SessionApi"

export type ShareCreateResult = {
  shareCode: string
  shareId: string
  url: string
}

type ShareCreatePayload = {
  id?: string
  shareCode?: string
  share_code?: string
  url?: string
}

type AgentrtResult<T> = {
  code?: number
  message?: string
  data?: T
  error?: string
}

export function buildSharePageUrl(input: {
  shareCode: string
  shareId: string
  userMessageId?: string
}): string {
  if (typeof window === "undefined") return ""
  const u = new URL(window.location.href)
  u.searchParams.set("shareCode", input.shareCode)
  if (input.shareId) u.searchParams.set("shareId", input.shareId)
  if (input.userMessageId) u.searchParams.set("userMessageID", input.userMessageId)
  return u.toString()
}

function normalizePayload(raw: ShareCreatePayload): ShareCreateResult {
  const shareId = raw.id ?? ""
  const shareCode = raw.shareCode ?? raw.share_code ?? shareId
  return {
    shareId,
    shareCode,
    url: raw.url ?? "",
  }
}

export async function createSessionShare(input: {
  sessionId: string
  userId?: string
  userMessageId?: string
  allowContinueAsk?: boolean
}): Promise<ShareCreateResult> {
  const prefix = getAgentrtHttpPrefix()
  const res = await fetch(`${prefix}/share`, {
    method: "POST",
    credentials: "include",
    headers: getSessionRequestHeaders(),
    body: JSON.stringify({
      sessionID: input.sessionId,
      user_id: input.userId ?? "",
      message_id: input.userMessageId ?? undefined,
      allow_continue_ask: input.allowContinueAsk ?? false,
    }),
  })

  let json: unknown
  try {
    json = await res.json()
  } catch {
    throw new Error(res.ok ? "响应解析失败" : `请求失败（${res.status}）`)
  }

  if (json && typeof json === "object" && "code" in json) {
    const wrapped = json as AgentrtResult<ShareCreatePayload>
    if (wrapped.code !== 200) {
      throw new Error(wrapped.message ?? wrapped.error ?? "创建分享失败")
    }
    const normalized = normalizePayload(wrapped.data ?? {})
    if (!normalized.shareCode) throw new Error("分享码为空")
    return {
      ...normalized,
      url:
        normalized.url ||
        buildSharePageUrl({
          shareCode: normalized.shareCode,
          shareId: normalized.shareId,
          userMessageId: input.userMessageId,
        }),
    }
  }

  if (!res.ok) {
    const err = json as { error?: string; message?: string }
    throw new Error(err.error ?? err.message ?? `请求失败（${res.status}）`)
  }

  const normalized = normalizePayload(json as ShareCreatePayload)
  if (!normalized.shareCode) throw new Error("分享码为空")
  return {
    ...normalized,
    url:
      normalized.url ||
      buildSharePageUrl({
        shareCode: normalized.shareCode,
        shareId: normalized.shareId,
        userMessageId: input.userMessageId,
      }),
  }
}
