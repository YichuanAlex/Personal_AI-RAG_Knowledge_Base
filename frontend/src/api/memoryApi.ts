import type {
  DurationFilter,
  MemoryCreatePayload,
  MemoryListRequest,
  MemoryTabId,
  MemoryTypeEnum,
  MemoryUpdatePayload,
  MemoryView,
  MemorySummaryView,
  MountFilter,
  PageResponse,
} from '@/types/memory'

const BASE = '/api/memories'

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

export async function getMemorySummary(directory: string, userId?: string): Promise<MemorySummaryView> {
  return post<MemorySummaryView>('/summary', { directory, userId })
}

export async function listMemories(req: MemoryListRequest): Promise<PageResponse<MemoryView>> {
  return post<PageResponse<MemoryView>>('/list', req)
}

export async function getMemoryDetail(id: string, directory: string): Promise<MemoryView> {
  return post<MemoryView>('/detail', { id, directory })
}

export async function createMemory(payload: MemoryCreatePayload): Promise<MemoryView> {
  return post<MemoryView>('/create', payload)
}

export async function updateMemory(payload: MemoryUpdatePayload): Promise<MemoryView> {
  return post<MemoryView>('/update', payload)
}

export async function archiveMemory(id: string): Promise<void> {
  await post<null>('/archive', { id })
}

export async function restoreMemory(id: string): Promise<void> {
  await post<null>('/restore', { id })
}

export async function deleteMemory(id: string): Promise<void> {
  await post<null>('/delete', { id })
}

export type {
  DurationFilter,
  MemoryCreatePayload,
  MemoryListRequest,
  MemoryTabId,
  MemoryTypeEnum,
  MemoryUpdatePayload,
  MemoryView,
  MemorySummaryView,
  MountFilter,
  PageResponse,
}
