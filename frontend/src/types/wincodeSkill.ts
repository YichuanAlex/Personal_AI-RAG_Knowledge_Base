export interface WincodeSkillItem {
  id: string
  name: string
  code: string
  description: string
  defaultBranch: string
  collection: string
  project: string
  remoteUrl: string
  webUrl: string
}

export interface WincodeSkillCatalogResponse {
  enabled: boolean
  collection: string
  project: string
  page: {
    content: WincodeSkillItem[]
    totalElements: number
    totalPages: number
    size: number
    number: number
    first: boolean
    last: boolean
    empty: boolean
  }
  message?: string | null
}

export type WincodeInstallTargetType = 'USER' | 'APP_AGENT' | 'AVATAR'

export interface WincodeInstallTarget {
  type: WincodeInstallTargetType
  id: string
}

export interface WincodeSkillBindings {
  remoteUrl: string
  users: WincodeUserBinding[]
  avatars: WincodeAvatarBinding[]
  appAgents: WincodeAppAgentBinding[]
}

export interface WincodeUserBinding {
  skillId: string
  userId: string
  username?: string
  userCode?: string
  skillCode?: string
}

export interface WincodeAvatarBinding {
  skillId: string
  avatarInstanceId: string
  avatarCode?: string
  instanceName?: string
  ownerUserId?: string
}

export interface WincodeAppAgentBinding {
  skillId: string
  appAgentId: string
  agentCode?: string
  agentName?: string
}

export interface WincodeInstalledResponse {
  remoteUrls: string[]
}

export interface WincodeBatchInstallItemResult {
  remoteUrl: string
  targetType: WincodeInstallTargetType
  targetId: string
  success: boolean
  message: string
  skillId?: string | null
}

export interface WincodeBatchInstallResult {
  results: WincodeBatchInstallItemResult[]
}

export interface WincodeInstallPayload {
  remoteUrl: string
  defaultBranch?: string
  skillCode?: string
  skillName?: string
  description?: string
  repoId?: string
  targets: WincodeInstallTarget[]
}
