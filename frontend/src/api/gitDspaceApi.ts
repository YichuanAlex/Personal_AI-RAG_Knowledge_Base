const BASE = '/api/git-dspace'

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

export interface GitDspaceRegisterUserResult {
  userCode: string
  firstRegister: boolean
  syncTriggered: boolean
}

/** POST /api/git-dspace/register-user — 注册 userCode，首次注册触发 doppel 仓同步 */
export async function registerGitDspaceUser(userCode: string, userId?: string): Promise<GitDspaceRegisterUserResult> {
  const res = await fetch(`${BASE}/register-user`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ userCode, userId: userId?.trim() || undefined }),
  })
  if (!res.ok) {
    throw new Error(`POST /register-user failed: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<GitDspaceRegisterUserResult>
  if (!json.success) {
    throw new Error(json.message || 'POST /register-user failed')
  }
  return json.data
}
