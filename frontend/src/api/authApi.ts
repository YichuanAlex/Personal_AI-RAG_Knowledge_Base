import type { AuthMeResponse, AuthUserProfile } from '@/types/auth'

const BASE = '/api/auth'

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

async function parseApiResponse<T>(res: Response): Promise<T> {
  let json: ApiResponse<T>
  try {
    json = (await res.json()) as ApiResponse<T>
  } catch {
    throw new Error(`HTTP ${res.status}`)
  }
  if (!json.success) {
    throw new Error(json.message || '请求失败')
  }
  return json.data
}

export async function postAuthLogin(username: string, password: string): Promise<AuthUserProfile> {
  const res = await fetch(`${BASE}/login`, {
    method: 'POST',
    credentials: 'include',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  return parseApiResponse<AuthUserProfile>(res)
}

export async function getAuthMe(): Promise<AuthMeResponse> {
  const res = await fetch(`${BASE}/me`, {
    method: 'GET',
    credentials: 'include',
  })
  return parseApiResponse<AuthMeResponse>(res)
}

export async function postAuthLogout(): Promise<void> {
  const res = await fetch(`${BASE}/logout`, {
    method: 'POST',
    credentials: 'include',
  })
  await parseApiResponse<null>(res)
}
