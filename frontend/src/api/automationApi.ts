import type { AutomationUpsertPayload, AutomationRunView, AutomationView } from '@/types/automation'

const BASE = '/api/automations'

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

async function post<T>(path: string, body: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!res.ok) {
    throw new Error(`POST ${path} failed: ${res.status}`)
  }
  const json = (await res.json()) as ApiResponse<T>
  if (!json.success) {
    throw new Error(json.message || `POST ${path} failed`)
  }
  return json.data
}

export async function listAutomations(directory?: string): Promise<AutomationView[]> {
  return post<AutomationView[]>('/list', directory ? { directory } : {})
}

export async function getAutomationDetail(jobKey: string, directory: string): Promise<AutomationView> {
  return post<AutomationView>('/detail', { jobKey, directory })
}

export async function upsertAutomation(payload: AutomationUpsertPayload): Promise<AutomationView> {
  return post<AutomationView>('/upsert', payload)
}

export interface AutomationYamlUpdatePayload {
  jobKey: string
  displayName: string
  prompt: string
  scheduleMode: string
  cronExpr?: string
  intervalExpr?: string
  onceAtMs?: number
  enabled?: boolean
}

export async function updateYamlAutomation(payload: AutomationYamlUpdatePayload): Promise<AutomationView> {
  return post<AutomationView>('/update-yaml', payload)
}

export async function enableAutomation(jobKey: string, enabled: boolean, directory: string): Promise<void> {
  await post<null>('/enable', { jobKey, enabled, directory })
}

export async function deleteAutomation(jobKey: string, directory: string): Promise<void> {
  await post<null>('/delete', { jobKey, directory })
}

export async function triggerAutomation(jobKey: string, directory: string): Promise<string> {
  const data = await post<{ todoId: string }>('/trigger', { jobKey, directory })
  return data.todoId
}

export async function listAutomationTodos(jobKey: string, limit = 50): Promise<Record<string, unknown>[]> {
  return post<Record<string, unknown>[]>('/todos', { jobKey, limit })
}

export async function listAutomationRuns(jobKey: string, limit = 50): Promise<AutomationRunView[]> {
  return post<AutomationRunView[]>('/runs', { jobKey, limit })
}
