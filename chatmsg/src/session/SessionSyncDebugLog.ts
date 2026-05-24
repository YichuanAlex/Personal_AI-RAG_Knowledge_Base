/**
 * 开发环境：会话目录同步事件调试日志
 *
 * 用于对照「事件已写入 store」与「Turn 未展示」等问题。
 *
 * 开启（需 `import.meta.env.DEV`，满足其一后刷新）：
 * - `localStorage.setItem("debugSessionSync", "1")`
 * - URL 查询参数 `?debugSessionSync=1`
 */

const STORAGE_KEY = "debugSessionSync"
const QUERY_KEY = "debugSessionSync"
const PART_FLUSH_MS = 200

let queryParamChecked = false
let queryParamEnabled = false

function readQueryParamOnce(): boolean {
  if (queryParamChecked) return queryParamEnabled
  queryParamChecked = true
  try {
    if (typeof window === "undefined") return false
    queryParamEnabled = new URLSearchParams(window.location.search).get(QUERY_KEY) === "1"
  } catch {
    queryParamEnabled = false
  }
  return queryParamEnabled
}

/**
 * 是否启用会话同步调试日志（仅开发构建）
 */
export function sessionSyncDebugEnabled(): boolean {
  if (!import.meta.env.DEV) return false
  try {
    if (typeof localStorage !== "undefined" && localStorage.getItem(STORAGE_KEY) === "1") return true
  } catch {
    /* ignore private mode / quota */
  }
  return readQueryParamOnce()
}

function previewPart(part: Record<string, unknown>): { type: unknown; preview: string } {
  const type = part.type
  if (type === "text" || type === "reasoning") {
    const t = typeof part.text === "string" ? part.text : ""
    const s = t.replace(/\s+/g, " ").trim()
    return { type, preview: s.length > 100 ? `${s.slice(0, 100)}…` : s }
  }
  if (type === "tool") {
    const tool = part.tool
    const state = part.state as Record<string, unknown> | undefined
    const status = state && typeof state.status === "string" ? state.status : undefined
    return { type, preview: [tool, status].filter(Boolean).join(":") || String(tool ?? "tool") }
  }
  return { type, preview: String(type ?? "?") }
}

let partFlushTimer: ReturnType<typeof setTimeout> | undefined
let partBatchLast: Record<string, unknown> | undefined
let partBatchCount = 0

function flushPartBatch(): void {
  partFlushTimer = undefined
  if (!partBatchLast) {
    partBatchCount = 0
    return
  }
  const p = partBatchLast
  const { type, preview } = previewPart(p)
  console.debug("[session-sync] message.part.updated", {
    coalesced: partBatchCount,
    messageID: p.messageID,
    partId: p.id,
    type,
    preview,
  })
  partBatchLast = undefined
  partBatchCount = 0
}

/**
 * 合并短时间内的 part 更新并节流输出到 console.debug
 */
export function logSessionSyncPartUpdated(part: unknown): void {
  if (!sessionSyncDebugEnabled()) return
  if (!part || typeof part !== "object") return
  const rec = part as Record<string, unknown>
  partBatchLast = rec
  partBatchCount += 1
  if (partFlushTimer !== undefined) return
  partFlushTimer = setTimeout(flushPartBatch, PART_FLUSH_MS)
}

let lastStatusLogKey = ""
let lastStatusLogAt = 0
const STATUS_LOG_DEBOUNCE_MS = 150

/**
 * session.status 去重后输出，避免同一状态重复刷屏
 */
export function logSessionSyncStatus(sessionID: string, status: unknown): void {
  if (!sessionSyncDebugEnabled()) return
  const key = `${sessionID}:${JSON.stringify(status)}`
  const now = Date.now()
  if (key === lastStatusLogKey && now - lastStatusLogAt < STATUS_LOG_DEBOUNCE_MS) return
  lastStatusLogKey = key
  lastStatusLogAt = now
  console.debug("[session-sync] session.status", { sessionID, status })
}

/**
 * message.updated 通常频率低，直接打印关键字段便于核对 parentID / role
 */
export function logSessionSyncMessageUpdated(info: unknown): void {
  if (!sessionSyncDebugEnabled()) return
  if (!info || typeof info !== "object") return
  const m = info as Record<string, unknown>
  console.debug("[session-sync] message.updated", {
    sessionID: m.sessionID,
    id: m.id,
    role: m.role,
    parentID: m.parentID,
  })
}
