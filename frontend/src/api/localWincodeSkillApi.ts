import type {
  WincodeBatchInstallResult,
  WincodeInstallPayload,
  WincodeSkillBindings,
} from '@/types/wincodeSkill'
import { useUserStore } from '@/stores/user'

const BACKEND_BASE = '/api'

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

function requireUserCode(): string {
  return useUserStore().requireUserCode()
}

async function getBackendData<T>(path: string): Promise<T> {
  const res = await fetch(`${BACKEND_BASE}${path}`)
  if (!res.ok) {
    throw new Error(`请求失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<T>
  if (!json.success) {
    throw new Error(json.message || '请求失败')
  }
  return json.data
}

async function postBackendData<T>(path: string, body: unknown): Promise<{ data: T; message: string }> {
  const res = await fetch(`${BACKEND_BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  const json = (await res.json()) as ApiResponse<T>
  if (!res.ok || !json.success) {
    throw new Error(json.message || `请求失败: ${res.status}`)
  }
  return { data: json.data, message: json.message }
}

interface LocalWincodeInstallResult {
  results: Array<{
    remoteUrl: string
    targetType: string
    targetId: string
    success: boolean
    message: string
    packagePath?: string | null
  }>
}

interface LocalWincodeInstalledResponse {
  remoteUrls: string[]
}

interface LocalWincodeBindingReport {
  remoteUrl: string
  users: WincodeSkillBindings['users']
  avatars: WincodeSkillBindings['avatars']
  appAgents: WincodeSkillBindings['appAgents']
}

/** 本地 dgspace 已安装的 WinCode remoteUrl 列表。 */
export async function fetchInstalledWincodeSkills(userCode?: string): Promise<string[]> {
  const code = userCode ?? requireUserCode()
  const data = await getBackendData<LocalWincodeInstalledResponse>(
    `/dgspace-local/wincode/installed?userCode=${encodeURIComponent(code)}`,
  )
  return data.remoteUrls ?? []
}

/** 本地 dgspace 上 WinCode 技能绑定情况。 */
export async function fetchWincodeSkillBindings(
  item: { remoteUrl: string; repoId?: string; catalogCode?: string },
  userCode?: string,
): Promise<WincodeSkillBindings> {
  const code = userCode ?? requireUserCode()
  const query = new URLSearchParams({
    userCode: code,
    remoteUrl: item.remoteUrl,
  })
  const data = await getBackendData<LocalWincodeBindingReport>(
    `/dgspace-local/wincode/bindings?${query.toString()}`,
  )
  return {
    remoteUrl: data.remoteUrl,
    users: data.users ?? [],
    avatars: data.avatars ?? [],
    appAgents: data.appAgents ?? [],
  }
}

/** 安装 WinCode 技能到本地 dgspace（不写库、不同步 Git）。 */
export async function installWincodeSkill(
  payload: WincodeInstallPayload,
  userCode?: string,
): Promise<{ result: WincodeBatchInstallResult; message: string }> {
  const code = userCode ?? requireUserCode()
  const { data, message } = await postBackendData<LocalWincodeInstallResult>(
    `/dgspace-local/wincode/install?userCode=${encodeURIComponent(code)}`,
    payload,
  )
  return {
    result: {
      results: (data.results ?? []).map(item => ({
        remoteUrl: item.remoteUrl,
        targetType: item.targetType as WincodeBatchInstallResult['results'][number]['targetType'],
        targetId: item.targetId,
        success: item.success,
        message: item.message,
        skillId: item.packagePath ?? null,
      })),
    },
    message,
  }
}
