export interface ResourceBindings {
  skills: string[]
  tools: string[]
  mcp: string[]
  a2ui: string[]
}

export interface ParsedAgentSummary {
  name: string | null
  displayName: string | null
  description: string | null
  mode: string | null
  model: string | null
  instanceId: string | null
  instanceName: string | null
  steps: number | null
  version: string | null
  welcomeMessage: string | null
  promptBody: string
}

export interface LocalAgentConfigDetail {
  kind: 'agent' | 'avatar'
  id: string
  directory: string
  syncedFromCenter: boolean
  readOnly: boolean
  configFiles: Record<string, string>
  parsed: ParsedAgentSummary
  bindings: ResourceBindings
  appearancePath?: string | null
  avatarUrl?: string | null
}

export interface LocalAgentConfigSaveRequest {
  kind: 'agent' | 'avatar'
  id: string
  userCode?: string
  configFiles: Record<string, string>
}

export type ConfigTabId =
  | 'overview'
  | 'basic'
  | 'identity'
  | 'userProfile'
  | 'soul'
  | 'behavior'
  | 'resources'
  | 'advanced'

export type LocalResourceType = 'skills' | 'tools' | 'mcp' | 'a2ui'

export interface LocalResourcePoolItem {
  name: string
  source: string
  sourceLabel: string
}

export interface LocalResourceCatalog {
  resourceType: LocalResourceType
  bound: string[]
  pool: LocalResourcePoolItem[]
}

export interface LocalResourceBindRequest {
  kind: 'agent' | 'avatar'
  id: string
  userCode?: string
  resourceType: LocalResourceType
  name: string
  source: string
}

export interface LocalResourceUnbindRequest {
  kind: 'agent' | 'avatar'
  id: string
  userCode?: string
  resourceType: LocalResourceType
  name: string
}

export interface LocalAvatarUploadResult {
  appearancePath: string
  avatarUrl: string
  fileName: string
}

export interface AgentBasicForm {
  displayName: string
  description: string
  mode: string
  version: string
  welcomeMessage: string
  model: string
  steps: string
  promptBody: string
}
