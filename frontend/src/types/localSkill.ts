export interface LocalSkillItem {
  id: string
  name: string
  description: string
  status: '已启用' | '试运行' | string
  scope: string
  source: string
  ownerId: string | null
  scenes: string[]
  usedBy: string[]
  directory: string
  loaded: boolean
}

export interface LocalSkillCardView {
  id: string
  name: string
  desc: string
  status: string
  scope: string
  ownerId: string | null
  scenes: string[]
  usedBy: string[]
  recent: string
  loaded: boolean
  directory: string
}

export interface SkillMetadataDetail {
  category: string | null
  trigger: string | null
  tags: string[]
  priority: number
  model: string | null
  modelFallback: string | null
  modelCapability: string[]
  requiresMcp: string[]
  requiresSkill: string[]
  hidden: boolean
  enabled: boolean
  agents: string[]
  version: string | null
  systemPrompt: string | null
}

export interface LocalSkillDetail extends LocalSkillItem {
  body: string
  metadata: SkillMetadataDetail
  files: string[]
}
