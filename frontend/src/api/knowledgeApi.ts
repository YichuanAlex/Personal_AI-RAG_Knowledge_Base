/** ★ SSOT: agt2java/docs/architecture/knowledge-api-contract.md | 后端: backend KnowledgeController | 不要调 /api/rag */
import type {
  KnowledgeDocView,
  KnowledgeSummaryView,
  KnowledgeListRequest,
  KnowledgeUploadRequest,
  KnowledgeUploadResult,
  KnowledgeIdRequest,
  KnowledgeRetrieveTestRequest,
  KnowledgeRetrieveHit,
  PageResponse,
} from '@/types/knowledge'

const BASE = '/api/knowledge'

interface ApiResponse<T> {
  success: boolean
  message: string
  data: T
}

export interface KnowledgePingResult {
  ok: boolean
  latencyMs: number
  model?: string
  message?: string
  error?: string
  embedderReady?: boolean
  rerankerReady?: boolean
  vectorStoreReady?: boolean
  lexicalReady?: boolean
  providerInfo?: string
}

async function post<T>(path: string, body: unknown, init?: Partial<RequestInit>): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
    ...init,
  })
  let json: ApiResponse<T> | null = null
  try { json = (await res.json()) as ApiResponse<T> } catch { /* ignore non-json error body */ }
  if (!res.ok) throw new Error(json?.message || `POST ${path} failed: ${res.status}`)
  if (!json?.success) throw new Error(json?.message || `POST ${path} failed`)
  return json.data
}

/** POST /api/knowledge/summary */
export async function getKnowledgeSummary(directory: string): Promise<KnowledgeSummaryView> {
  return post<KnowledgeSummaryView>('/summary', { directory })
}

/** POST /api/knowledge/list */
export async function listKnowledge(req: KnowledgeListRequest): Promise<PageResponse<KnowledgeDocView>> {
  return post<PageResponse<KnowledgeDocView>>('/list', req)
}

/** POST /api/knowledge/upload */
export async function uploadKnowledge(payload: KnowledgeUploadRequest): Promise<KnowledgeUploadResult> {
  return post<KnowledgeUploadResult>('/upload', payload)
}

/** POST /api/knowledge/upload-file — multipart */
export async function uploadKnowledgeFile(
  directory: string,
  file: File,
  title?: string,
  collection?: string
): Promise<KnowledgeUploadResult> {
  const formData = new FormData()
  formData.append('directory', directory)
  formData.append('file', file)
  if (title) formData.append('title', title)
  if (collection) formData.append('collection', collection)

  const res = await fetch(`${BASE}/upload-file`, {
    method: 'POST',
    body: formData,
  })
  if (!res.ok) throw new Error(`POST /upload-file failed: ${res.status}`)
  const json = (await res.json()) as ApiResponse<KnowledgeUploadResult>
  if (!json.success) throw new Error(json.message || 'POST /upload-file failed')
  return json.data
}

/** POST /api/knowledge/delete */
export async function deleteKnowledge(docId: string, directory: string): Promise<void> {
  return post<void>('/delete', { docId, directory } as KnowledgeIdRequest)
}

/** POST /api/knowledge/retrieve-test */
export async function retrieveTest(
  req: KnowledgeRetrieveTestRequest
): Promise<KnowledgeRetrieveHit[]> {
  return post<KnowledgeRetrieveHit[]>('/retrieve-test', req)
}

/** POST /api/knowledge/config */
export async function getKnowledgeConfig(): Promise<Record<string, unknown>> {
  return post<Record<string, unknown>>('/config', {})
}

/** POST /api/knowledge/config/save */
export async function saveKnowledgeConfig(config: Record<string, unknown>): Promise<void> {
  return post<void>('/config/save', config)
}

/**
 * 验活 — POST /api/knowledge/config/ping
 * 有请求体时用表单配置直连 provider；无请求体时检查当前运行实例。
 */
export async function pingKnowledge(config?: Record<string, unknown>, signal?: AbortSignal): Promise<KnowledgePingResult> {
  return post<KnowledgePingResult>('/config/ping', config || {}, { signal })
}
