import type { LocalSkillDetail, LocalSkillItem } from '@/types/localSkill'
import { useUserStore } from '@/stores/user'

const BACKEND_BASE = '/api'

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

export async function fetchLocalSkills(userCode?: string): Promise<LocalSkillItem[]> {
  const code = userCode ?? useUserStore().requireUserCode()
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/skills?userCode=${encodeURIComponent(code)}`)
  if (!res.ok) {
    throw new Error(`加载本地技能失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<LocalSkillItem[]>
  if (!json.success) {
    throw new Error(json.message || '加载本地技能失败')
  }
  return json.data ?? []
}

export async function fetchLocalSkillDetail(directory: string, userCode?: string): Promise<LocalSkillDetail> {
  const code = userCode ?? useUserStore().requireUserCode()
  const params = new URLSearchParams({
    directory,
    userCode: code,
  })
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/skills/detail?${params}`)
  if (!res.ok) {
    throw new Error(`加载技能详情失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<LocalSkillDetail>
  if (!json.success || !json.data) {
    throw new Error(json.message || '加载技能详情失败')
  }
  return json.data
}
