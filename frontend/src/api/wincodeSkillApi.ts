import type {
  WincodeBatchInstallResult,
  WincodeInstallPayload,
  WincodeSkillBindings,
  WincodeSkillCatalogResponse,
} from '@/types/wincodeSkill'
import { useUserStore } from '@/stores/user'
import {
  fetchInstalledWincodeSkills as fetchLocalInstalledWincodeSkills,
  fetchWincodeSkillBindings as fetchLocalWincodeSkillBindings,
  installWincodeSkill as installLocalWincodeSkill,
} from '@/api/localWincodeSkillApi'

const AGENTCC_BASE = '/agentcc'

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

function agentccUserId(): string {
  try {
    const store = useUserStore()
    store.init()
    if (store.userId) return store.userId
  } catch {
    /* pinia 未就绪时回退 */
  }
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

async function getAgentccData<T>(path: string): Promise<T> {
  const res = await fetch(agentccUrl(path), { method: 'GET' })
  if (!res.ok) throw new Error(`GET ${path} failed: ${res.status}`)
  const json = (await res.json()) as ApiResponse<T>
  if (!json.success) throw new Error(json.message || `GET ${path} failed`)
  return json.data
}

/** WinCode 技能目录仍从 AgentCC 读取（只读浏览）。 */
export async function fetchWincodeSkillCatalog(params: {
  keyword?: string
  page?: number
  size?: number
}): Promise<WincodeSkillCatalogResponse> {
  const query = new URLSearchParams()
  if (params.keyword?.trim()) query.set('keyword', params.keyword.trim())
  query.set('page', String(params.page ?? 1))
  query.set('size', String(params.size ?? 20))
  const qs = query.toString()
  return getAgentccData<WincodeSkillCatalogResponse>(`/wincode/skills?${qs}`)
}

/** 本地 dgspace 已安装 WinCode 列表。 */
export async function fetchInstalledWincodeSkills(): Promise<string[]> {
  return fetchLocalInstalledWincodeSkills()
}

/** 本地 dgspace 绑定情况。 */
export async function fetchWincodeSkillBindings(item: {
  remoteUrl: string
  repoId?: string
  catalogCode?: string
}): Promise<WincodeSkillBindings> {
  return fetchLocalWincodeSkillBindings(item)
}

/** 安装到本地 dgspace（不写库、不同步 Git）。 */
export async function installWincodeSkill(
  payload: WincodeInstallPayload,
): Promise<{ result: WincodeBatchInstallResult; message: string }> {
  return installLocalWincodeSkill(payload)
}
