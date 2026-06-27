// 智能体中心 + 本地列表 API

const CLIENT_BASE = '/api/client'
const BACKEND_BASE = '/api'

export interface ItemRef {
  code: string
}

export interface Bindings {
  skills: ItemRef[]
  tools: ItemRef[]
  mcp: ItemRef[]
  a2ui: ItemRef[]
}

/** 统一卡片数据形状 — 中心与本地共用 */
export interface AgentCardData {
  /** 唯一标识（中心用 code，本地用 id） */
  id: string
  /** 显示名 */
  name: string
  description: string
  /** 'agent' | 'avatar' */
  kind: 'agent' | 'avatar'
  /** 来源：'center' | 'local' */
  source: 'center' | 'local'
  /** 是否已同步到本地（中心页签用） */
  synced?: boolean
  /** 是否来自中心（本地页签用） */
  syncedFromCenter?: boolean
  /** 标签 */
  tags: string[]
  /** 关联资源（中心页签同步时透传给后端） */
  bindings?: Bindings
  /** 原始状态文字（中心可能为空） */
  statusLabel?: string
}

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

async function getJson<T>(url: string, headers?: Record<string, string>): Promise<T> {
  const res = await fetch(url, { method: 'GET', headers })
  if (!res.ok) throw new Error(`GET ${url} failed: ${res.status}`)
  return (await res.json()) as T
}

async function postJson<T>(url: string, body: unknown): Promise<T> {
  const res = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!res.ok) throw new Error(`POST ${url} failed: ${res.status}`)
  const json = (await res.json()) as ApiResponse<T>
  if (!json.success) throw new Error(json.message || `POST ${url} failed`)
  return json.data
}

/** 8087 AgentCC 请求头：用户 ID + 医院 soid */
function agentccHeaders(): Record<string, string> {
  const userId =
    import.meta.env.VITE_AGENTCC_USER_ID?.trim() ||
    import.meta.env.VITE_DEFAULT_USER_ID?.trim() ||
    '1776648119377593'
  const hospitalSoid = import.meta.env.VITE_AGENTCC_HOSPITAL_SOID?.trim()
  const headers: Record<string, string> = {
    'X-Agentrt-User-Id': userId,
  }
  if (hospitalSoid) {
    headers['X-Hospital-Soid'] = hospitalSoid
  }
  return headers
}

// ── 中心数据（8087 AgentCC） ──

/**
 * 从 8087 拉智能体列表，归一化为 AgentCardData。
 * 首版按 backend app-agents 字段假设；8087 真实字段不同时在此调整。
 */
export async function fetchCenterAgents(): Promise<AgentCardData[]> {
  const raw = await getJson<unknown[]>(`${CLIENT_BASE}/agents`, agentccHeaders()).catch(() => [])
  const list = toArray(raw)
  return list.map(normalizeCenterAgent)
}

export async function fetchCenterAvatars(): Promise<AgentCardData[]> {
  const raw = await getJson<unknown[]>(`${CLIENT_BASE}/avatars`, agentccHeaders()).catch(() => [])
  const list = toArray(raw)
  return list.map(normalizeCenterAvatar)
}

function toArray(raw: unknown): Record<string, any>[] {
  if (Array.isArray(raw)) return raw as Record<string, any>[]
  // 兼容 {data: [...]} / {content: [...]} / {list: [...]}
  if (raw && typeof raw === 'object') {
    const obj = raw as Record<string, any>
    if (Array.isArray(obj.data)) return obj.data
    if (Array.isArray(obj.content)) return obj.content
    if (Array.isArray(obj.list)) return obj.list
    if (Array.isArray(obj.agents)) return obj.agents
    if (Array.isArray(obj.avatars)) return obj.avatars
  }
  return []
}

function pick(item: Record<string, any>, keys: string[]): any {
  for (const k of keys) {
    if (item[k] !== undefined && item[k] !== null && item[k] !== '') return item[k]
  }
  return undefined
}

function toRefList(raw: any): ItemRef[] {
  if (!Array.isArray(raw)) return []
  return raw
    .map((r: any) => (typeof r === 'string' ? { code: r } : { code: pick(r, ['code', 'skillCode', 'toolCode', 'serviceCode', 'templateCode']) }))
    .filter((r: ItemRef) => r.code)
}

function normalizeCenterAgent(item: Record<string, any>): AgentCardData {
  const code = pick(item, ['agentCode', 'code', 'id']) ?? ''
  const name = pick(item, ['agentName', 'name', 'displayName', 'display_name']) ?? code
  const desc = pick(item, ['agentDesc', 'description', 'desc']) ?? ''
  const bindings: Bindings = {
    skills: toRefList(pick(item, ['boundSkills', 'skills'])),
    tools: toRefList(pick(item, ['boundTools', 'tools'])),
    mcp: toRefList(pick(item, ['boundMcp', 'mcp'])),
    a2ui: toRefList(pick(item, ['boundA2ui', 'a2ui'])),
  }
  return {
    id: String(code),
    name: String(name),
    description: String(desc),
    kind: 'agent',
    source: 'center',
    tags: bindings.skills.map((s) => s.code).slice(0, 3),
    bindings,
    statusLabel: pick(item, ['agentStatus', 'status']) != null ? String(pick(item, ['agentStatus', 'status'])) : undefined,
  }
}

function normalizeCenterAvatar(item: Record<string, any>): AgentCardData {
  const code = pick(item, ['avatarCode', 'code', 'id']) ?? ''
  const name = pick(item, ['instanceName', 'name', 'displayName', 'display_name']) ?? code
  const desc = pick(item, ['instanceDesc', 'description', 'desc']) ?? ''
  const bindings: Bindings = {
    skills: toRefList(pick(item, ['skills', 'boundSkills'])),
    tools: toRefList(pick(item, ['tools', 'boundTools'])),
    mcp: toRefList(pick(item, ['mcpServices', 'boundMcp', 'mcp'])),
    a2ui: toRefList(pick(item, ['a2uiTemplates', 'boundA2ui', 'a2ui'])),
  }
  return {
    id: String(code),
    name: String(name),
    description: String(desc),
    kind: 'avatar',
    source: 'center',
    tags: bindings.skills.map((s) => s.code).slice(0, 3),
    bindings,
    statusLabel: pick(item, ['instanceStatus', 'status']) != null ? String(pick(item, ['instanceStatus', 'status'])) : undefined,
  }
}

// ── 本地数据（backend 扫描 dgspace） ──

export interface LocalItem {
  id: string
  name: string
  description: string | null
  kind: 'agent' | 'avatar'
  syncedFromCenter: boolean
  sourceInfo: Record<string, any> | null
}

export interface SyncedCodes {
  codes: string[]
  avatarCodes: string[]
}

export async function fetchLocalList(userCode: string): Promise<LocalItem[]> {
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/list?userCode=${encodeURIComponent(userCode)}`)
  if (!res.ok) return []
  const json = (await res.json()) as ApiResponse<LocalItem[]>
  return json.data ?? []
}

export async function fetchSyncedCodes(userCode: string): Promise<SyncedCodes> {
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/synced-codes?userCode=${encodeURIComponent(userCode)}`)
  if (!res.ok) return { codes: [], avatarCodes: [] }
  const json = (await res.json()) as ApiResponse<SyncedCodes>
  return json.data ?? { codes: [], avatarCodes: [] }
}

// ── 同步操作 ──

export interface SyncResult {
  synced: boolean
  localPath: string
  matchedBy: string
  resourcesCopied: string[]
  reloaded: boolean
}

export async function syncAgent(card: AgentCardData): Promise<SyncResult> {
  return postJson<SyncResult>(`${BACKEND_BASE}/git-dspace/sync-agent`, {
    code: card.id,
    name: card.name,
    ...card.bindings,
  })
}

export async function syncAvatar(card: AgentCardData, userCode: string): Promise<SyncResult> {
  return postJson<SyncResult>(`${BACKEND_BASE}/git-dspace/sync-avatar`, {
    code: card.id,
    name: card.name,
    userCode,
    ...card.bindings,
  })
}

export interface DeleteResult {
  deleted: boolean
  path: string
  reloaded: boolean
}

/** 删除本地创建的 agent/avatar 目录（后端会拒绝删除中心召唤项）。 */
export async function deleteLocal(card: AgentCardData, userCode: string): Promise<DeleteResult> {
  const params = new URLSearchParams({ kind: card.kind, id: card.id })
  if (card.kind === 'avatar') params.set('userCode', userCode)
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/delete?${params.toString()}`, {
    method: 'DELETE',
  })
  if (!res.ok) throw new Error(`DELETE failed: ${res.status}`)
  const json = (await res.json()) as ApiResponse<DeleteResult>
  if (!json.success) throw new Error(json.message || '删除失败')
  return json.data
}
