import type {
  WincodeBatchInstallResult,
  WincodeInstalledResponse,
  WincodeInstallPayload,
  WincodeSkillBindings,
  WincodeSkillCatalogResponse,
} from '@/types/wincodeSkill'
import { useUserStore } from '@/stores/user'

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

async function postAgentccData<T>(path: string, body: unknown): Promise<{ data: T; message: string }> {
  const res = await fetch(agentccUrl(path), {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  const json = (await res.json()) as ApiResponse<T>
  if (!res.ok || !json.success) {
    throw new Error(json.message || `POST ${path} failed: ${res.status}`)
  }
  return { data: json.data, message: json.message }
}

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

export async function fetchInstalledWincodeSkills(): Promise<string[]> {
  const data = await getAgentccData<WincodeInstalledResponse>('/wincode/skills/installed')
  return data.remoteUrls ?? []
}

export async function fetchWincodeSkillBindings(item: {
  remoteUrl: string
  repoId?: string
  catalogCode?: string
}): Promise<WincodeSkillBindings> {
  const query = new URLSearchParams({ remoteUrl: item.remoteUrl })
  if (item.repoId?.trim()) query.set('repoId', item.repoId.trim())
  if (item.catalogCode?.trim()) query.set('catalogCode', item.catalogCode.trim())
  return getAgentccData<WincodeSkillBindings>(`/wincode/skills/bindings?${query.toString()}`)
}

export async function installWincodeSkill(
  payload: WincodeInstallPayload,
): Promise<{ result: WincodeBatchInstallResult; message: string }> {
  const { data, message } = await postAgentccData<WincodeBatchInstallResult>('/wincode/skills/install', payload)
  return { result: data, message }
}
