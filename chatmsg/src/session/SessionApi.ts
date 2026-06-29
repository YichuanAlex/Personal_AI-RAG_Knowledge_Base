import type { SessionStatus, Todo } from "../shared/sdk"
import { ref } from "vue"
import {
  getAgentrtHttpPrefix,
  isCookieRestAuthMode,
  readAgentrtDefaultsFromEnv,
  readRestAuthBearerFromEnv,
  readRestAuthDefaultsFromEnv,
  withDirectory,
} from "./AgentrtHttp"
import { getAgentrtSessionDirectory } from "./AgentrtSessionDirectory"
import type { GroupRoutingPayload } from "./groupRouting"
import type { PromptGroup } from "./promptGroup"
import { readAgentPickerDisplayMode, readSessionPickerGroupId, pickerStorageKey, isGroupPickerMode } from "../prompt/agentPickerDisplayMode"
import type { PromptPartBody } from "../prompt/chatUploadParts"
import type { RestAuthDefaults } from "./AgentrtHttp"
import type { RestAuthBootstrap } from "./restAuth.types"

let currentUserId: string | null = null
let currentUserCode: string | null = null
/** 供 catalog 等模块 watch：userId 就绪后重拉 /agent 以加载 doppel 分身 */
export const agentrtUserIdRef = ref<string | null>(null)
export const agentrtUserCodeRef = ref<string | null>(null)

/** 设置当前用户 ID，后续请求自动注入 X-Agentrt-User-Id（数字分身 Git 与列表依赖此头） */
export function setUserId(userId: string | null): void {
  currentUserId = userId
  agentrtUserIdRef.value = userId
}

/** doppel 仓目录名（userCode），映射 numeric userId → material/doppel/{userCode}/ */
export function setUserCode(userCode: string | null): void {
  currentUserCode = userCode?.trim() || null
  agentrtUserCodeRef.value = currentUserCode
}

/** 当前注入到 X-Agentrt-User-Id 的用户 ID（catalog 拉取分身列表依赖此值） */
export function getAgentrtUserId(): string | null {
  return currentUserId
}

function getHeaders(): Record<string, string> {
  const h: Record<string, string> = { "Content-Type": "application/json" }
  if (currentUserId) h["X-Agentrt-User-Id"] = currentUserId
  if (currentUserCode) h["X-Agentrt-User-Code"] = currentUserCode
  if (isCookieRestAuthMode()) {
    appendWinexIngressHeaders(h)
  }
  return h
}

/** 供 DbSessionApi 等模块复用（含 X-Agentrt-User-Id） */
export function getSessionRequestHeaders(): Record<string, string> {
  return getHeaders()
}

/** Winex 入站头（与后端 agentrt.rest.auth.ingress.header-* 对齐） */
function appendWinexIngressHeaders(h: Record<string, string>): void {
  const bearer = readRestAuthBearerFromEnv()
  if (bearer && !h.Authorization) {
    h.Authorization = bearer.startsWith("Bearer ") ? bearer : `Bearer ${bearer}`
  }
  const d = readRestAuthDefaultsFromEnv()
  if (d.username) h["X-Winex-User-Code"] = d.username
  if (d.currentOrgId) h["X-Winex-Current-Org-Id"] = d.currentOrgId
  if (d.orgName) h["X-Winex-Org-Name"] = d.orgName
  if (d.hospitalSoid) h["X-Winex-Hospital-Soid"] = d.hospitalSoid
  if (d.hospitalAreaId) h["X-Winex-Hospital-Area-Id"] = d.hospitalAreaId
  if (d.loginUrl) h["X-Winex-Login-Url"] = d.loginUrl
}

function agentrtFetch(url: string, init: RequestInit = {}): Promise<Response> {
  const mergedHeaders: Record<string, string> = { ...getHeaders() }
  if (init.headers) {
    if (init.headers instanceof Headers) {
      init.headers.forEach((v, k) => {
        mergedHeaders[k] = v
      })
    } else if (Array.isArray(init.headers)) {
      for (const [k, v] of init.headers) mergedHeaders[k] = v
    } else {
      Object.assign(mergedHeaders, init.headers)
    }
  }
  return fetch(url, {
    ...init,
    credentials: "include",
    headers: mergedHeaders,
  })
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
    avatarDir?: string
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
  const res = await agentrtFetch(url, {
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
  const res = await agentrtFetch(url, { method: "GET" })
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
  const res = await agentrtFetch(url, { method: "GET" })
  if (!res.ok) {
    throw new Error(`GET /session/status failed: ${res.status}`)
  }
  return (await res.json()) as Record<string, SessionStatus>
}

/** GET /session/:id/todo — 持久化待办（刷新后与 Dock 条数一致） */
export async function fetchSessionTodos(sessionId: string, directory: string): Promise<Todo[]> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/todo`, directory)
  const res = await agentrtFetch(url, { method: "GET" })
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
  const res = await agentrtFetch(url, {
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
  const res = await agentrtFetch(url, { method: "GET" })
  if (!res.ok) {
    throw new Error(`GET messages failed: ${res.status}`)
  }
  const json = (await res.json()) as unknown
  if (Array.isArray(json)) return json
  if (json && typeof json === "object" && Array.isArray((json as { data?: unknown }).data)) {
    return (json as { data: unknown[] }).data
  }
  return []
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
  group?: PromptGroup | null,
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
  if (group) {
    body.group = group
  }
  const res = await agentrtFetch(url, {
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
  const res = await agentrtFetch(url, {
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
  const res = await agentrtFetch(url, { method: "GET" })
  if (!res.ok) {
    throw new Error(`GET /session list failed: ${res.status} ${await res.text()}`)
  }
  return (await res.json()) as SessionRow[]
}

export async function deleteSession(sessionId: string, directory: string): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}`, directory)
  const res = await agentrtFetch(url, { method: "DELETE" })
  if (!res.ok) {
    throw new Error(`DELETE /session failed: ${res.status} ${await res.text()}`)
  }
}

export async function fetchAgents(directory: string): Promise<AgentInfo[]> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/agent`, directory)
  const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
  if (!res.ok) throw new Error(`GET /agent failed: ${res.status}`)
  return unwrapList<AgentInfo>(await res.json())
}

export async function fetchProviders(directory: string): Promise<ProviderListResponse> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/provider`, directory)
  const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
  if (!res.ok) throw new Error(`GET /provider failed: ${res.status}`)
  return (await res.json()) as ProviderListResponse
}

/** 群组圆桌摘要（智能体下拉框「圆桌群组」分区） */
export interface GroupSummary {
  id: string
  displayName: string
  description?: string
  coordinator?: string
  memberCount?: number
  discussionEnabled?: boolean
}

/** 后端可能返回裸数组或 { data: [...] } 包装，统一解包 */
function unwrapList<T>(j: unknown): T[] {
  if (Array.isArray(j)) return j as T[]
  if (j && typeof j === "object" && Array.isArray((j as { data?: unknown }).data)) {
    return (j as { data: T[] }).data
  }
  return []
}

function unwrapObject<T>(j: unknown): T | null {
  if (j && typeof j === "object" && "data" in (j as object)) {
    return ((j as { data?: T }).data ?? null) as T | null
  }
  return (j as T) ?? null
}

/** GET /group — 可用群组列表 */
export async function fetchGroups(directory: string): Promise<GroupSummary[]> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/group`, directory)
  const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
  if (!res.ok) throw new Error(`GET /group failed: ${res.status}`)
  return unwrapList<GroupSummary>(await res.json())
}

/** POST /group/:id/start — 将（可选的）当前会话绑定到群组，返回总管 agent */
export async function startGroup(
  groupId: string,
  sessionId: string | undefined,
  directory: string,
): Promise<{ sessionId: string; coordinator?: string; displayName?: string } | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/group/${encodeURIComponent(groupId)}/start`, directory)
  const res = await agentrtFetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(sessionId ? { sessionId } : {}),
  })
  if (!res.ok) throw new Error(`POST /group/${groupId}/start failed: ${res.status}`)
  return unwrapObject<{ sessionId: string; coordinator?: string; displayName?: string }>(await res.json())
}

/** POST /group/stop — 解除会话群组绑定（切回单智能体） */
export async function stopGroupSession(sessionId: string, directory: string): Promise<void> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/group/stop`, directory)
  const res = await agentrtFetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify({ sessionId }),
  })
  if (!res.ok) throw new Error(`POST /group/stop failed: ${res.status}`)
}

/** GET /group/status — 会话当前绑定的群组（刷新后恢复「群组已选中」态） */
export async function fetchGroupStatus(
  sessionId: string,
  directory: string,
): Promise<{ bound: boolean; groupId?: string; group?: GroupSummary } | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/group/status?sessionId=${encodeURIComponent(sessionId)}`, directory)
  try {
    const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
    if (!res.ok) return null
    return unwrapObject<{ bound: boolean; groupId?: string; group?: GroupSummary }>(await res.json())
  } catch {
    return null
  }
}

export interface GroupUserQueueItem {
  id: string
  text: string
  createdAt: number
}

/** GET /group/user-queue — 用户消息队列 */
export async function fetchGroupUserQueue(
  sessionId: string,
  directory: string,
): Promise<{ depth: number; items: GroupUserQueueItem[] }> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(
    `${prefix}/group/user-queue?sessionId=${encodeURIComponent(sessionId)}`,
    directory,
  )
  const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
  if (!res.ok) return { depth: 0, items: [] }
  const data = unwrapObject<{ depth?: number; items?: GroupUserQueueItem[] }>(await res.json())
  return { depth: data?.depth ?? 0, items: data?.items ?? [] }
}

/** POST /group/user-queue — 会话运行中用户消息入队 */
export async function enqueueGroupUserMessage(
  sessionId: string,
  directory: string,
  text: string,
  groupRouting?: GroupRoutingPayload | null,
): Promise<{ depth: number }> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/group/user-queue`, directory)
  const body: Record<string, unknown> = { sessionId, text }
  if (groupRouting) body.groupRouting = groupRouting
  const res = await agentrtFetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(body),
  })
  if (!res.ok) {
    throw new Error(`enqueue user queue: ${res.status} ${await res.text()}`)
  }
  const data = unwrapObject<{ depth?: number }>(await res.json())
  return { depth: data?.depth ?? 0 }
}

/** 从 /group/status 解析会话绑定的 groupId（兼容 GSS 覆盖 groupId 为 null 的旧响应） */
export function resolveBoundGroupId(
  status: Pick<GroupSessionStatus, "groupId" | "group"> | null | undefined,
): string | undefined {
  const top = status?.groupId?.trim()
  if (top) return top
  const summary = status?.group?.id?.trim()
  return summary || undefined
}

/** GET /group/status — 扩展会商状态（含 controlMode / relayQueue） */
export interface GroupSessionStatus {
  bound: boolean
  groupId?: string
  group?: GroupSummary
  phase?: string
  controlMode?: string
  relayQueue?: string[]
  relayQueueRemaining?: number
  userQueueDepth?: number
  activeMember?: string
  hasActiveMemberTurn?: boolean
  shouldConverge?: boolean
  needsArbitration?: boolean
  convergenceReason?: string
  interrupted?: boolean
  round?: number
}

export async function fetchGroupSessionStatus(
  sessionId: string,
  directory: string,
): Promise<GroupSessionStatus | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/group/status?sessionId=${encodeURIComponent(sessionId)}`, directory)
  try {
    const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
    if (!res.ok) return null
    return unwrapObject<GroupSessionStatus>(await res.json())
  } catch {
    return null
  }
}

/** 发送 prompt 前确保群组已绑定：总管 agent 或已选群组但尚未 start 时补调 startGroup */
export async function ensureGroupBoundForSession(
  sessionId: string | undefined,
  directory: string,
  agentName: string | undefined,
  preferredGroupId?: string | null,
): Promise<void> {
  if (!sessionId || !directory) return
  const storageKey = pickerStorageKey(sessionId, directory)
  if (!isGroupPickerMode(sessionId, directory)) return
  const status = await fetchGroupStatus(sessionId, directory)
  if (status?.bound) return

  const groupId =
    preferredGroupId?.trim() ||
    readSessionPickerGroupId(storageKey) ||
    undefined
  if (!groupId) return
  await startGroup(groupId, sessionId, directory)
}

/** GET /group/:id — 含成员列表 */
export async function fetchGroupDetail(
  groupId: string,
  directory: string,
): Promise<{
  coordinator?: string
  displayName?: string
  members?: Array<{
    id: string
    role?: string
    displayName?: string
    avatarUrl?: string
    instanceId?: string
  }>
} | null> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/group/${encodeURIComponent(groupId)}`, directory)
  try {
    const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
    if (!res.ok) return null
    return unwrapObject<{
      coordinator?: string
      displayName?: string
      members?: Array<{
        id: string
        role?: string
        displayName?: string
        avatarUrl?: string
        instanceId?: string
      }>
    }>(await res.json())
  } catch {
    return null
  }
}

export async function fetchAgentrtConfig(directory: string): Promise<Record<string, unknown>> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/config`, directory)
  const res = await agentrtFetch(url, { method: "GET" })
  if (!res.ok) throw new Error(`GET /config failed: ${res.status}`)
  const j = await res.json()
  const data = unwrapObject<Record<string, unknown>>(j)
  return data ?? (typeof j === "object" && j !== null ? (j as Record<string, unknown>) : {})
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
  const res = await agentrtFetch(url, {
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
  const res = await agentrtFetch(url, {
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
  const res = await agentrtFetch(url, {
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
  const res = await agentrtFetch(url, {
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
    const res = await agentrtFetch(url, { method: "GET" })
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
  const res = await agentrtFetch(url, {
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

function restAuthBootstrapToPayload(ctx: RestAuthBootstrap): Record<string, unknown> {
  const payload: Record<string, unknown> = {}
  if (ctx.bearerToken) payload.bearerToken = ctx.bearerToken
  if (ctx.loginUrl) payload.loginUrl = ctx.loginUrl
  if (ctx.username) payload.username = ctx.username
  if (ctx.password) payload.password = ctx.password
  if (ctx.userCode) payload.userCode = ctx.userCode
  if (ctx.expiresIn != null) payload.expiresIn = ctx.expiresIn
  if (ctx.expireTimeEpochMs != null) payload.expireTimeEpochMs = ctx.expireTimeEpochMs
  if (ctx.currentOrgId) payload.currentOrgId = ctx.currentOrgId
  if (ctx.orgName) payload.orgName = ctx.orgName
  if (ctx.hospitalSoid) payload.hospitalSoid = ctx.hospitalSoid
  if (ctx.hospitalAreaId) payload.hospitalAreaId = ctx.hospitalAreaId
  if (ctx.loginTimeoutMs != null) payload.loginTimeoutMs = ctx.loginTimeoutMs
  if (!ctx.bearerToken) payload.plaintextCredentials = true
  return payload
}

function parseRestAuthResponse(raw: string, resOk: boolean): RestAuthResult {
  if (!resOk) {
    let msg = "HTTP error"
    try {
      const err = JSON.parse(raw) as Record<string, unknown>
      if (typeof err.error === "string") msg = String(err.error)
      else if (typeof err.message === "string") msg = String(err.message)
    } catch {
      msg = raw.length > 120 ? raw.slice(0, 120) + "…" : raw
    }
    return { ok: false, message: msg }
  }
  const j = JSON.parse(raw) as Record<string, unknown>
  const data = (j.data != null ? j.data : j) as Record<string, unknown>
  const status = typeof data.status === "string" ? data.status : ""
  return {
    ok: status === "logged_in" || resOk,
    message: typeof j.message === "string" ? j.message : undefined,
    userCode: typeof data.userCode === "string" ? data.userCode : undefined,
    expireTime: typeof data.expireTime === "string" ? data.expireTime : undefined,
  }
}

/** POST /session/:id/rest_auth — bearerToken 或凭据，写入运行时 REST 认证 cache */
export async function postRestAuthInject(
  directory: string,
  sessionId: string,
  ctx: RestAuthBootstrap,
): Promise<RestAuthResult> {
  if (!sessionId?.trim()) {
    return { ok: false, message: "sessionId is required" }
  }
  const hasBearer = !!ctx.bearerToken?.trim()
  const hasCreds = !!(ctx.loginUrl && ctx.username && ctx.password)
  if (!hasBearer && !hasCreds) {
    return { ok: false, message: "bearerToken 或 loginUrl/username/password 至少提供一种" }
  }
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/rest_auth`, directory)
  const res = await agentrtFetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(restAuthBootstrapToPayload(ctx)),
  })
  const raw = await res.text()
  return parseRestAuthResponse(raw, res.ok)
}

/** POST /session/:id/rest_auth — demo 凭据登录（confusion_login） */
export async function postRestAuthContext(
  auth: RestAuthDefaults,
  directory: string,
  sessionId: string,
): Promise<RestAuthResult> {
  if (!sessionId?.trim()) {
    return { ok: false, message: "sessionId is required" }
  }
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
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/rest_auth`, directory)
  const res = await agentrtFetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(payload),
  })
  const raw = await res.text()
  return parseRestAuthResponse(raw, res.ok)
}

/** POST /workspace/rest_auth — 工作区级 REST 登录（欢迎页无 sessionId 可用） */
export async function postWorkspaceRestAuthContext(
  auth: RestAuthDefaults,
  directory: string,
  connectorId?: string,
): Promise<RestAuthResult> {
  const prefix = getAgentrtHttpPrefix()
  const payload: Record<string, unknown> = {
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
  if (connectorId?.trim()) {
    payload.connectorId = connectorId.trim()
  }
  const url = withDirectory(`${prefix}/workspace/rest_auth`, directory)
  const res = await agentrtFetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify(payload),
  })
  const raw = await res.text()
  return parseRestAuthResponse(raw, res.ok)
}

/** GET /workspace/rest_auth — 读取工作区 REST 登录状态 */
export async function fetchWorkspaceRestAuth(directory: string): Promise<RestAuthResult> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/workspace/rest_auth`, directory)
  try {
    const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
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

/** POST /workspace/rest_auth/sync — 将工作区 REST 态同步到指定会话 */
export async function syncWorkspaceRestToSession(
  directory: string,
  sessionId: string,
): Promise<RestAuthResult> {
  if (!sessionId?.trim()) {
    return { ok: false, message: "sessionId is required" }
  }
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/workspace/rest_auth/sync`, directory)
  const res = await agentrtFetch(url, {
    method: "POST",
    headers: getHeaders(),
    body: JSON.stringify({ sessionId }),
  })
  const raw = await res.text()
  return parseRestAuthResponse(raw, res.ok)
}

/** GET /session/:id/rest_auth — 读取会话登录状态（不含 token） */
export async function fetchSessionRestAuth(sessionId: string, directory: string): Promise<RestAuthResult> {
  const prefix = getAgentrtHttpPrefix()
  const url = withDirectory(`${prefix}/session/${encodeURIComponent(sessionId)}/rest_auth`, directory)
  try {
    const res = await agentrtFetch(url, { method: "GET", headers: getHeaders() })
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
