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
}

export interface LocalSkillCardView {
  id: string
  name: string
  desc: string
  status: string
  scope: string
  scenes: string[]
  usedBy: string[]
  recent: string
}
