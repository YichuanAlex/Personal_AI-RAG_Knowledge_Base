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

async function post<T>(path: string, body: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!res.ok) throw new Error(`POST ${path} failed: ${res.status}`)
  const json = (await res.json()) as ApiResponse<T>
  if (!json.success) throw new Error(json.message || `POST ${path} failed`)
  return json.data
}

export async function getKnowledgeSummary(directory: string): Promise<KnowledgeSummaryView> {
  return post<KnowledgeSummaryView>('/summary', { directory })
}

export async function listKnowledge(req: KnowledgeListRequest): Promise<PageResponse<KnowledgeDocView>> {
  return post<PageResponse<KnowledgeDocView>>('/list', req)
}

export async function uploadKnowledge(payload: KnowledgeUploadRequest): Promise<KnowledgeUploadResult> {
  return post<KnowledgeUploadResult>('/upload', payload)
}

/** FormData 文件上传通路（支持 .md/.txt/.pdf/.html）。 */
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

export async function deleteKnowledge(docId: string, directory: string): Promise<void> {
  return post<void>('/delete', { docId, directory } as KnowledgeIdRequest)
}

export async function retrieveTest(
  req: KnowledgeRetrieveTestRequest
): Promise<KnowledgeRetrieveHit[]> {
  return post<KnowledgeRetrieveHit[]>('/retrieve-test', req)
}
