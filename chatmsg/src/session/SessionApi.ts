import type { SessionStatus, Todo } from "../shared/sdk"
import { getAgentrtHttpPrefix, readAgentrtDefaultsFromEnv, readRestAuthDefaultsFromEnv, withDirectory } from "./AgentrtHttp"
import { getAgentrtSessionDirectory } from "./AgentrtSessionDirectory"
import type { PromptPartBody } from "../prompt/chatUploadParts"
import type { RestAuthDefaults } from "./AgentrtHttp"

let currentUserId: string | null = null

/** 设置当前用户 ID，后续请求自动注入 X-Agentrt-User-Id（数字分身 Git 与列表依赖此头） */
export function setUserId(userId: string | null): void {
  currentUserId = userId
}

function getHeaders(): Record<string, string> {
  const h: Record<string, string> = { "Content-Type": "application/json" }
  if (currentUserId) h["X-Agentrt-User-Id"] = currentUserId
  return h
}

/** 会话摘要（列表项 / fetchSessionById） */
export type SessionSummaryRow = {
  id: string
  title?: string
  parentID?: string
  user_id?: string
  directory?: string
}

export interface SessionRow {
  id: string
  title?: string
  directory?: string
  created_at?: number
  updated_at?: number
  createdAt?: number
  updatedAt?: number
}

interface AgentInfo {
  name: string
  display_name?: string
  description?: string
  mode?: "subagent" | "primary" | "all"
  hidden?: boolean
  __avatar?: {
    userId: string
    instanceId: string
    avatarUrl?: string
    instanceName?: string
  }
}

interface ModelInfo {
  id: string
  name?: string
  providerID?: string
}

interface ProviderInfo {
  id: string
  name?: string
  models?: Record<string, ModelInfo>
}

export interface ProviderListResponse {
  all: ProviderInfo[]
  default: Record<string, string>
  connected: string[]
}

export async function postCreateSession(directory: string, title?: string): Promise<{ id: string; title?: string }> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session`, directory)
  const res = await fetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify({ title: title ?? "chatmsg 测试" }),
  })
  if (!res.ok) {
    throw new Error(`POST /session failed: ${res.status} ${await res.text()}`)
  }
  const j = (await res.json()) as Record<string, unknown> & { id: string }
  if (!j?.id) {
    throw new Error("POST /session: 响应无 id")
  }
  return j
}

export async function fetchSessionMeta(
  _httpApiBase: string,
  sessionId: string,
  directory: string,
): Promise<Record<string, unknown> | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}`, directory)
  const res = await fetch(url, { method: "GET" })
  if (!res.ok) {
    return null
  }
  return (await res.json()) as Record<string, unknown>
}

/** GET /session/status — 各会话 idle/busy（页面刷新后恢复发送钮） */
export async function fetchAllSessionStatus(
  directory: string,
): Promise<Record<string, SessionStatus>> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/status`, directory)
  const res = await fetch(url, { method: "GET" })
  if (!res.ok) {
    throw new Error(`GET /session/status failed: ${res.status}`)
  }
  return (await res.json()) as Record<string, SessionStatus>
}

/** GET /session/:id/todo — 持久化待办（刷新后与 Dock 条数一致） */
export async function fetchSessionTodos(sessionId: string, directory: string): Promise<Todo[]> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/todo`, directory)
  const res = await fetch(url, { method: "GET" })
  if (!res.ok) {
    throw new Error(`GET /session/${sessionId}/todo failed: ${res.status}`)
  }
  const rows = (await res.json()) as Todo[]
  return Array.isArray(rows) ? rows : []
}

/** PUT /session/:id/todo — 持久化待办状态（开始执行后写回数据库） */
export async function putSessionTodos(sessionId: string, directory: string, todos: Todo[]): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/todo`, directory)
  const res = await fetch(url, {
    method: "PUT",
    headers: getHeaders(),
    body: JSON.stringify(todos.map((t) => ({ content: t.content, status: t.status, priority: t.priority }))),
  })
  if (!res.ok) {
    throw new Error(`PUT /session/${sessionId}/todo failed: ${res.status}`)
  }
}

export async function fetchSessionMessages(
  _httpApiBase: string,
  sessionId: string,
  directory: string,
): Promise<unknown[]> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/message`, directory)
  const res = await fetch(url, { method: "GET" })
  if (!res.ok) {
    throw new Error(`GET messages failed: ${res.status}`)
  }
  return (await res.json()) as unknown[]
}

export async function postPromptAsync(
  _httpApiBase: string,
  sessionId: string,
  directory: string,
  text: string,
  defaults = readAgentrtDefaultsFromEnv(),
  system?: string,
  /** 若传入非空，则请求体 `parts` 使用该数组（与 `prompt_async` 一致）；否则为单段 `{ type: \"text\", text }` */
  partsOverride?: PromptPartBody[],
): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/prompt_async`, directory)
  const parts: PromptPartBody[] =
    partsOverride && partsOverride.length > 0 ? partsOverride : [{ type: "text", text }]
  const body: Record<string, unknown> = {
    parts,
    agent: defaults.agent,
    model: defaults.model,
  }
  if (system) {
    body.system = system
  }
  const res = await fetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(body),
  })
  if (res.status !== 204) {
    throw new Error(`prompt_async: ${res.status} ${await res.text()}`)
  }
}

export async function postTodoExecuteAsync(
  _httpApiBase: string,
  sessionId: string,
  directory: string,
  text: string,
  defaults = readAgentrtDefaultsFromEnv(),
  system?: string,
  silent?: boolean,
): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/todo/execute_async`, directory)
  const body: Record<string, unknown> = {
    parts: silent ? [] : [{ type: "text", text }],
    content: silent ? text : undefined,
    agent: defaults.agent,
    model: defaults.model,
  }
  if (system) {
    body.system = system
  }
  const res = await fetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(body),
  })
  if (res.status !== 204) {
    throw new Error(`todo_execute_async: ${res.status} ${await res.text()}`)
  }
}

export async function fetchSessionList(directory: string): Promise<SessionRow[]> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session`, directory)
  const res = await fetch(url, { method: "GET" })
  if (!res.ok) {
    throw new Error(`GET /session list failed: ${res.status} ${await res.text()}`)
  }
  return (await res.json()) as SessionRow[]
}

export async function deleteSession(sessionId: string, directory: string): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}`, directory)
  const res = await fetch(url, { method: "DELETE" })
  if (!res.ok) {
    throw new Error(`DELETE /session failed: ${res.status} ${await res.text()}`)
  }
}

export async function fetchAgents(directory: string): Promise<AgentInfo[]> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/agent`, directory)
  const res = await fetch(url, { method: "GET", headers: getHeaders() })
  if (!res.ok) throw new Error(`GET /agent failed: ${res.status}`)
  return (await res.json()) as AgentInfo[]
}

export async function fetchProviders(directory: string): Promise<ProviderListResponse> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/provider`, directory)
  const res = await fetch(url, { method: "GET", headers: getHeaders() })
  if (!res.ok) throw new Error(`GET /provider failed: ${res.status}`)
  return (await res.json()) as ProviderListResponse
}

export async function fetchAgentrtConfig(directory: string): Promise<Record<string, unknown>> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/config`, directory)
  const res = await fetch(url, { method: "GET" })
  if (!res.ok) throw new Error(`GET /config failed: ${res.status}`)
  return (await res.json()) as Record<string, unknown>
}

/** PUT /session/:id/todo/:todoId — 前端编排器按 id 单条更新待办状态 */
export async function putTodoStatusById(
  sessionId: string,
  todoId: string,
  status: string,
  directory: string,
): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(
    `${prefix}/session/${encodeURIComponent(sessionId)}/todo/${encodeURIComponent(todoId)}`,
    directory,
  )
  const res = await fetch(url, {
    method: "PUT",
    headers: getHeaders(),
    body: JSON.stringify({ status }),
  })
  if (!res.ok) {
    throw new Error(`PUT /session/${sessionId}/todo/${todoId} failed: ${res.status}`)
  }
}

/** POST /session/:id/prompt_async — 前端编排器发送单条待办执行 prompt */
export async function sendSinglePromptAsync(
  sessionId: string,
  content: string,
  agent: string,
  directory: string,
  system?: string,
  defaults = readAgentrtDefaultsFromEnv(),
): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(
    `${prefix}/session/${encodeURIComponent(sessionId)}/prompt_async`,
    directory,
  )
  const body: Record<string, unknown> = {
    parts: [{ type: "text", text: content }],
    agent,
    model: defaults.model,
  }
  if (system) {
    body.system = system
  }
  const res = await fetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(body),
  })
  if (res.status !== 204) {
    throw new Error(`sendSinglePromptAsync: ${res.status} ${await res.text()}`)
  }
}

export async function postQuestionReply(requestID: string, directory: string, answers: string[][]): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/interact/${encodeURIComponent(requestID)}/reply`, directory)
  const res = await fetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify({ data: { answers } }),
  })
  if (!res.ok) {
    throw new Error(`POST interact/reply failed: ${res.status} ${await res.text()}`)
  }
}

export async function postQuestionReject(requestID: string, directory: string): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/interact/${encodeURIComponent(requestID)}/reject`, directory)
  const res = await fetch(url, {
    method: "POST",
    headers: getHeaders(),
  })
  if (!res.ok) {
    throw new Error(`POST interact/reject failed: ${res.status} ${await res.text()}`)
  }
}

/** 后端 InteractStore 返回的 pending 交互请求类型 */
export interface PendingInteractItem {
  requestID: string
  sessionID: string
  type: "question" | "surface"
  surfaceId?: string
  payload: Record<string, unknown>
  toolContext?: { messageID: string; callID: string }
  status: string
  createdAt: number
  timeoutAt?: number
}

/** 获取所有 pending 交互请求（用于页面重载后 rehydration） */
export async function fetchPendingInteracts(directory: string): Promise<PendingInteractItem[]> {
  const prefix = getAgentrtHttpPrefix()
  try {
    const url = withDirectory(`${prefix}/interact`, directory)
    const res = await fetch(url, { method: "GET" })
    if (res.ok) {
      return (await res.json()) as PendingInteractItem[]
    }
  } catch {
    // ignore endpoint failure
  }
  return []
}

async function patchSessionTitle(directory: string, sessionId: string, title: string): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}`, directory)
  const res = await fetch(url, {
    method: "PATCH",
    headers: getHeaders(),
    body: JSON.stringify({ title }),
  })
  if (!res.ok) {
    throw new Error(`PATCH /session failed: ${res.status} ${await res.text()}`)
  }
}

/**
 * AgentRT 会话 HTTP 门面：宿主可继续用 `SessionApi.*`；新代码优先用具名函数。
 */
export const SessionApi = {
  list(params?: { directory: string }): Promise<{ data: unknown }> {
    const directory = params?.directory ?? getAgentrtSessionDirectory()
    if (!directory) {
      return Promise.resolve({ data: [] })
    }
    return fetchSessionList(directory).then((rows) => ({ data: rows }))
  },

  updateSessionTitle(_base: string, sessionId: string, title: string): Promise<unknown> {
    const directory = getAgentrtSessionDirectory()
    if (!directory) {
      return Promise.resolve()
    }
    return patchSessionTitle(directory, sessionId, title)
  },

  deleteSession(_base: string, sessionId: string): Promise<unknown> {
    const directory = getAgentrtSessionDirectory()
    if (!directory) {
      return Promise.resolve()
    }
    return deleteSession(sessionId, directory).then(() => ({ data: true }))
  },

  fetchSessionById(_base: string, sessionId: string): Promise<SessionSummaryRow | null> {
    const directory = getAgentrtSessionDirectory()
    if (!directory) {
      return Promise.resolve(null)
    }
    return fetchSessionMeta("", sessionId, directory).then((meta) => {
      if (!meta?.id) return null
      return {
        id: String(meta.id),
        title: typeof meta.title === "string" ? meta.title : undefined,
        parentID: typeof meta.parentID === "string" ? meta.parentID : undefined,
        user_id: typeof meta.user_id === "string" ? meta.user_id : undefined,
        directory: typeof meta.directory === "string" ? meta.directory : undefined,
      }
    })
  },
}

/** 登录结果：包含用户信息用于注入会话 */
export interface RestAuthResult {
  ok: boolean
  message?: string
  userCode?: string
  expireTime?: string
}

/** POST /config/rest_auth 或 POST /session/:id/rest_auth — 明文凭据，后端 AES 加密后 confusion_login */
export async function postRestAuthContext(
  auth: RestAuthDefaults,
  directory: string,
  sessionId?: string,
): Promise<RestAuthResult> {
  const prefix = getAgentrtHttpPrefix()
  const payload = {
    loginUrl: auth.loginUrl,
    username: auth.username,
    password: auth.password,
    plaintextCredentials: true,
    loginTimeoutMs: Number(auth.loginTimeoutMs) || 15000,
    currentOrgId: auth.currentOrgId,
    orgName: auth.orgName,
    hospitalSoid: auth.hospitalSoid,
    hospitalAreaId: auth.hospitalAreaId,
  }
  const url = sessionId
    ? withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/rest_auth`, directory)
    : withDirectory(`${prefix}/config/rest_auth`, directory)
  const res = await fetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(sessionId ? payload : { ...payload, sessionId }),
  })
  const raw = await res.text()
  if (!res.ok) {
    let msg = `HTTP ${res.status}`
    try {
      const err = JSON.parse(raw) as Record<string, unknown>
      if (typeof err.error === "string") msg = String(err.error)
      else if (typeof err.message === "string") msg = String(err.message)
    } catch { msg += `: ${raw.length > 120 ? raw.slice(0, 120) + "…" : raw}` }
    return { ok: false, message: msg }
  }
  const j = JSON.parse(raw) as Record<string, unknown>
  // UnwrapResultAdvice 解包后 j 直接是裸 data；未解包时 j.data 才是 data
  const data = (j.data != null ? j.data : j) as Record<string, unknown>
  return {
    ok: true,
    message: typeof j.message === "string" ? j.message : undefined,
    userCode: typeof data.userCode === "string" ? data.userCode : undefined,
    expireTime: typeof data.expireTime === "string" ? data.expireTime : undefined,
  }
}

/** GET /session/:id/rest_auth — 读取会话登录状态（不含 token） */
export async function fetchSessionRestAuth(sessionId: string, directory: string): Promise<RestAuthResult> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/rest_auth`, directory)
  try {
    const res = await fetch(url, { method: "GET", headers: getHeaders() })
    if (!res.ok) {
      return { ok: false, message: `HTTP ${res.status}` }
    }
    const j = (await res.json()) as Record<string, unknown>
    const data = (j.data != null ? j.data : j) as Record<string, unknown>
    const status = typeof data.status === "string" ? data.status : ""
    return {
      ok: status === "logged_in",
      userCode: typeof data.userCode === "string" ? data.userCode : undefined,
      expireTime: typeof data.expireTime === "string" ? data.expireTime : undefined,
    }
  } catch (e) {
    return { ok: false, message: e instanceof Error ? e.message : String(e) }
  }
}
