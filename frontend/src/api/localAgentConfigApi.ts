import type {
  LocalAgentConfigDetail,
  LocalAgentConfigSaveRequest,
  LocalAvatarUploadResult,
  LocalResourceBindRequest,
  LocalResourceCatalog,
  LocalResourceUnbindRequest,
} from '@/types/localAgentConfig'
import { useUserStore } from '@/stores/user'

const BACKEND_BASE = '/api'

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

export async function fetchLocalAgentConfig(
  kind: 'agent' | 'avatar',
  id: string,
  userCode?: string,
): Promise<LocalAgentConfigDetail> {
  const code = userCode ?? useUserStore().requireUserCode()
  const params = new URLSearchParams({ kind, id })
  if (kind === 'avatar') {
    params.set('userCode', code)
  }
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/agent-config?${params}`)
  if (!res.ok) {
    throw new Error(`加载配置失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<LocalAgentConfigDetail>
  if (!json.success || !json.data) {
    throw new Error(json.message || '加载配置失败')
  }
  return json.data
}

export async function saveLocalAgentConfig(
  payload: LocalAgentConfigSaveRequest,
): Promise<void> {
  const body: LocalAgentConfigSaveRequest = {
    ...payload,
    userCode: payload.userCode ?? useUserStore().requireUserCode(),
  }
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/agent-config`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!res.ok) {
    throw new Error(`保存配置失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<unknown>
  if (!json.success) {
    throw new Error(json.message || '保存配置失败')
  }
}

export async function fetchLocalResourceCatalog(
  kind: 'agent' | 'avatar',
  id: string,
  resourceType: LocalResourceCatalog['resourceType'],
  userCode?: string,
): Promise<LocalResourceCatalog> {
  const code = userCode ?? useUserStore().requireUserCode()
  const params = new URLSearchParams({ kind, id, resourceType })
  if (kind === 'avatar') {
    params.set('userCode', code)
  }
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/resource-catalog?${params}`)
  if (!res.ok) {
    throw new Error(`加载资源列表失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<LocalResourceCatalog>
  if (!json.success || !json.data) {
    throw new Error(json.message || '加载资源列表失败')
  }
  return json.data
}

export async function bindLocalResource(payload: LocalResourceBindRequest): Promise<void> {
  const body: LocalResourceBindRequest = {
    ...payload,
    userCode: payload.userCode ?? useUserStore().requireUserCode(),
  }
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/resource-bind`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!res.ok) {
    throw new Error(`绑定失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<unknown>
  if (!json.success) {
    throw new Error(json.message || '绑定失败')
  }
}

export async function unbindLocalResource(payload: LocalResourceUnbindRequest): Promise<void> {
  const code = payload.userCode ?? useUserStore().requireUserCode()
  const params = new URLSearchParams({
    kind: payload.kind,
    id: payload.id,
    resourceType: payload.resourceType,
    name: payload.name,
  })
  if (payload.kind === 'avatar') {
    params.set('userCode', code)
  }
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/resource-unbind?${params}`, {
    method: 'DELETE',
  })
  if (!res.ok) {
    throw new Error(`解绑失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<unknown>
  if (!json.success) {
    throw new Error(json.message || '解绑失败')
  }
}

export async function uploadLocalAgentAvatar(
  kind: 'agent' | 'avatar',
  id: string,
  file: File,
  userCode?: string,
): Promise<LocalAvatarUploadResult> {
  const code = userCode ?? useUserStore().requireUserCode()
  const form = new FormData()
  form.append('file', file)
  const params = new URLSearchParams({ kind, id })
  if (kind === 'avatar') {
    params.set('userCode', code)
  }
  const res = await fetch(`${BACKEND_BASE}/dgspace-local/agent-config/avatar?${params}`, {
    method: 'POST',
    body: form,
  })
  if (!res.ok) {
    throw new Error(`上传头像失败: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<LocalAvatarUploadResult>
  if (!json.success || !json.data) {
    throw new Error(json.message || '上传头像失败')
  }
  return json.data
}
