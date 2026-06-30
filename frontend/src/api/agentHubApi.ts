// 智能体中心 + 本地列表 API

import {
  formatActivityLabel,
  formatVersionNo,
  parseNameList,
  previewBindingNames,
  resolveCatalogIconUrl,
} from '@/utils/catalogDisplay'

const AGENTCC_BASE = '/agentcc'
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
/** agentrt /agent 列表里的 name：智能体=目录 code，分身=instanceId */
export function agentrtPickerAgentName(
  card: Pick<AgentCardData, 'id' | 'code' | 'kind' | 'resourceId'>,
): string {
  if (card.kind === 'avatar') {
    // 本地创建：id=目录名，resourceId=instance_id（agentrt name）；中心召唤：id 即 instanceId
    return (card.resourceId?.trim() || card.id).trim()
  }
  return (card.code?.trim() || card.id).trim()
}

export interface AgentCardData {
  /** 卡片唯一标识 — 中心智能体多为 appAgentId，分身为 avatarInstanceId；会话 picker 请用 agentrtPickerAgentName */
  id: string
  /** 显示名 */
  name: string
  description: string
  /** 目录编码（git_dspace 中的目录名，syncAgent/syncAvatar 用此值查找源目录） */
  code?: string
  /** 自定义图标 URL（data URL 或 http） */
  iconUrl?: string
  /** 'agent' | 'avatar' */
  kind: 'agent' | 'avatar'
  /** 来源：'center' | 'local' */
  source: 'center' | 'local'
  /** 是否已同步到本地（中心页签用） */
  synced?: boolean
  /** 是否来自中心（本地页签用） */
  syncedFromCenter?: boolean
  /** 标签（预留，当前卡片不展示） */
  tags?: string[]
  /** 关联资源（中心页签同步时透传给后端） */
  bindings?: Bindings
  versionNo?: string
  templateName?: string
  modelId?: string
  skillCount?: number
  toolCount?: number
  mcpCount?: number
  a2uiCount?: number
  skillNames?: string[]
  toolNames?: string[]
  mcpNames?: string[]
  a2uiNames?: string[]
  bindingPreview?: string[]
  capabilityTotal?: number
  recentActivity?: string
  /** 本地创建等来源提示 */
  sourceHint?: string
  /** 中心目录中的后端资源 ID（appAgentId / avatarInstanceId） */
  resourceId?: string
}

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

async function getJson<T>(url: string): Promise<T> {
  const res = await fetch(url, { method: 'GET' })
  if (!res.ok) throw new Error(`GET ${url} failed: ${res.status}`)
  return (await res.json()) as T
}

async function getAgentccData<T>(path: string): Promise<T> {
  const url = agentccUrl(path)
  const json = await getJson<ApiResponse<T>>(url)
  if (!json.success) throw new Error(json.message || `GET ${path} failed`)
  return json.data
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

/** AgentCC 客户端鉴权：userId 查询参数（或 Authorization JWT） */
function agentccUserId(): string {
  return (
    import.meta.env.VITE_AGENTCC_USER_ID?.trim() ||
    import.meta.env.VITE_DEFAULT_USER_ID?.trim() ||
    '1776648119377593'
  )
}

function agentccUrl(path: string): string {
  const userId = agentccUserId()
  const sep = path.includes('?') ? '&' : '?'
  return `${AGENTCC_BASE}${path}${sep}userId=${encodeURIComponent(userId)}`
}

// ── 中心数据（AgentCC /agentcc/*） ──

/** AgentCC ClientCatalogService.ClientAppAgentItem */
interface ClientAppAgentItem {
  appAgentId?: string
  agentCode?: string
  agentName?: string
  agentDesc?: string
  directory?: string
  iconConfig?: Record<string, unknown>
  versionNo?: string
  welcomeMessage?: string
  lastCalledAt?: string
  modifiedAt?: string
  skillCount?: number
  toolCount?: number
  mcpCount?: number
  a2uiCount?: number
  skillNames?: string[]
  toolNames?: string[]
  mcpNames?: string[]
  a2uiNames?: string[]
}

/** AgentCC ClientCatalogService.ClientAvatarItem */
interface ClientAvatarItem {
  avatarInstanceId?: string
  avatarCode?: string
  instanceName?: string
  instanceDesc?: string
  ownerUserId?: string
  ownerUsername?: string
  directory?: string
  iconConfig?: Record<string, unknown>
  agentName?: string
  templateName?: string
  modelId?: string
  lastActiveAt?: string
  modifiedAt?: string
  skillCount?: number
  toolCount?: number
  mcpCount?: number
  a2uiCount?: number
  skillNames?: string[]
  toolNames?: string[]
  mcpNames?: string[]
  a2uiNames?: string[]
}

interface ClientCatalogResponse {
  appAgents?: ClientAppAgentItem[]
  avatars?: ClientAvatarItem[]
}

/** 一次拉取已发布智能体 + 分身目录（GET /agentcc/catalog） */
export async function fetchCenterCatalog(): Promise<{
  agents: AgentCardData[]
  avatars: AgentCardData[]
}> {
  const raw = await getAgentccData<ClientCatalogResponse>('/catalog').catch(
    (): ClientCatalogResponse => ({}),
  )
  return {
    agents: toArray(raw.appAgents).map(normalizeCenterAgent),
    avatars: toArray(raw.avatars).map(normalizeCenterAvatar),
  }
}

export async function fetchCenterAgents(): Promise<AgentCardData[]> {
  const raw = await getAgentccData<ClientAppAgentItem[]>('/agents').catch(() => [])
  return toArray(raw).map(normalizeCenterAgent)
}

export async function fetchCenterAvatars(): Promise<AgentCardData[]> {
  const raw = await getAgentccData<ClientAvatarItem[]>('/avatars').catch(() => [])
  return toArray(raw).map(normalizeCenterAvatar)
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


function numberValue(raw: unknown, fallback = 0): number {
  if (typeof raw === 'number' && Number.isFinite(raw)) return raw
  if (typeof raw === 'string' && raw.trim()) {
    const parsed = Number(raw)
    if (Number.isFinite(parsed)) return parsed
  }
  return fallback
}

function bindingsFromCapability(capability: ReturnType<typeof buildCapabilityFields>): Bindings {
  return {
    skills: capability.skillNames.map(code => ({ code })),
    tools: capability.toolNames.map(code => ({ code })),
    mcp: capability.mcpNames.map(code => ({ code })),
    a2ui: capability.a2uiNames.map(code => ({ code })),
  }
}

function buildCapabilityFields(item: Record<string, any>) {
  const skillNames = parseNameList(item.skillNames)
  const toolNames = parseNameList(item.toolNames)
  const mcpNames = parseNameList(item.mcpNames)
  const a2uiNames = parseNameList(item.a2uiNames)
  return {
    skillCount: numberValue(item.skillCount),
    toolCount: numberValue(item.toolCount),
    mcpCount: numberValue(item.mcpCount),
    a2uiCount: numberValue(item.a2uiCount),
    skillNames,
    toolNames,
    mcpNames,
    a2uiNames,
    bindingPreview: previewBindingNames({ skillNames, toolNames, mcpNames, a2uiNames }),
  }
}

function resolveAgentActivity(item: Record<string, any>): string {
  const lastCalled = pick(item, ['lastCalledAt'])
  if (lastCalled) return formatActivityLabel('called', String(lastCalled))
  return ''
}

function normalizeCenterAgent(item: Record<string, any>): AgentCardData {
  const agentCode = pick(item, ['agentCode', 'code']) ?? ''
  const appAgentId = pick(item, ['appAgentId']) ?? ''
  const name = pick(item, ['agentName', 'name']) ?? agentCode
  const desc =
    pick(item, ['agentDesc', 'description', 'desc'])
    || pick(item, ['welcomeMessage'])
    || ''
  const iconConfig = item.iconConfig as Record<string, unknown> | undefined
  const capability = buildCapabilityFields(item)
  const activity = resolveAgentActivity(item)
  const versionNo = formatVersionNo(pick(item, ['versionNo']))
  return {
    id: appAgentId || agentCode,
    code: agentCode,
    resourceId: appAgentId || agentCode,
    name: String(name),
    description: String(desc),
    iconUrl: resolveCatalogIconUrl(iconConfig),
    kind: 'agent',
    source: 'center',
    bindings: bindingsFromCapability(capability),
    versionNo: versionNo || undefined,
    skillCount: capability.skillCount,
    toolCount: capability.toolCount,
    mcpCount: capability.mcpCount,
    a2uiCount: capability.a2uiCount,
    skillNames: capability.skillNames,
    toolNames: capability.toolNames,
    mcpNames: capability.mcpNames,
    a2uiNames: capability.a2uiNames,
    bindingPreview: capability.bindingPreview,
    recentActivity: activity,
  }
}

function normalizeCenterAvatar(item: Record<string, any>): AgentCardData {
  const avatarCode = pick(item, ['avatarCode', 'code']) ?? ''
  const avatarInstanceId = pick(item, ['avatarInstanceId']) ?? ''
  const name = pick(item, ['instanceName', 'agentName', 'name']) ?? avatarCode
  const desc = pick(item, ['instanceDesc', 'description', 'desc']) ?? ''
  const iconConfig = item.iconConfig as Record<string, unknown> | undefined
  const capability = buildCapabilityFields(item)
  const templateName = pick(item, ['templateName'])
  const modelId = pick(item, ['modelId'])
  return {
    id: avatarInstanceId || avatarCode,
    code: avatarCode,
    resourceId: avatarInstanceId || avatarCode,
    name: String(name),
    description: String(desc),
    iconUrl: resolveCatalogIconUrl(iconConfig),
    kind: 'avatar',
    source: 'center',
    bindings: bindingsFromCapability(capability),
    templateName: templateName ? String(templateName) : undefined,
    modelId: modelId ? String(modelId) : undefined,
    skillCount: capability.skillCount,
    toolCount: capability.toolCount,
    mcpCount: capability.mcpCount,
    a2uiCount: capability.a2uiCount,
    skillNames: capability.skillNames,
    toolNames: capability.toolNames,
    mcpNames: capability.mcpNames,
    a2uiNames: capability.a2uiNames,
    bindingPreview: capability.bindingPreview,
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
  /** agent.md instance_id，与 agentrt /agent 的 name 一致 */
  instanceId?: string | null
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

export interface PullResult {
  pulled: boolean
  scope: string
}

/** 前端进度条分步调用：先 git pull 再 sync。 */
export async function gitPull(scope: 'platform' | 'user' | 'all', userCode?: string): Promise<PullResult> {
  return postJson<PullResult>(`${BACKEND_BASE}/git-dspace/pull`, {
    scope,
    userCode,
  })
}

export interface SyncResult {
  synced: boolean
  localPath: string
  matchedBy: string
  resourcesCopied: string[]
  reloaded: boolean
}

export async function syncAgent(card: AgentCardData): Promise<SyncResult> {
  return postJson<SyncResult>(`${BACKEND_BASE}/git-dspace/sync-agent`, {
    code: card.code || card.id,
    name: card.name,
    ...card.bindings,
  })
}

export async function syncAvatar(card: AgentCardData, userCode: string, userId?: string): Promise<SyncResult> {
  return postJson<SyncResult>(`${BACKEND_BASE}/git-dspace/sync-avatar`, {
    code: card.code || card.id,
    name: card.name,
    userCode,
    userId: userId?.trim() || undefined,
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
