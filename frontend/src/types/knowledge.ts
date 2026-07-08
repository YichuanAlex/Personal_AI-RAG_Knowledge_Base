// 检索模式
export type RetrieveMode = 'VECTOR_ONLY' | 'HYBRID' | 'HYBRID_RERANK'

// 挂载类型
export type MountFilter = 'all' | 'global' | 'workspace'

// 知识文档视图 — 与 Java KnowledgeDocView 1:1 对齐
export interface KnowledgeDocView {
  docId: string
  title: string
  collection: string
  workspaceScope: string
  mount: 'global' | 'workspace'
  mountLabel: string
  chunkCount: number
  sourceUri?: string
  sourceHint?: string
  summary: string
  parserName?: string
  parserVersion?: string
  parserAvailable?: boolean
  createdAt: number
  updatedAt: number
}

// 知识摘要统计
export interface KnowledgeSummaryView {
  directory: string
  totalDocCount: number
  totalChunkCount: number
  collectionCount: number
  collections: string[]
}

// 列表请求
export interface KnowledgeListRequest {
  directory: string
  keyword?: string
  collection?: string
  page?: number
  size?: number
}

// 上传请求
export interface KnowledgeUploadRequest {
  directory: string
  title?: string
  content?: string
  rawBytes?: number[]           // Base64 解码后的字节（PDF 等二进制格式）
  format?: string               // 格式：markdown/text/pdf/html
  collection?: string
}

// 上传结果
export interface KnowledgeUploadResult {
  docId: string
  chunks: number
  embedded: number
  format?: string
  parsedChars?: number
  status?: string
  failures?: string[]
  parserName?: string
  parserVersion?: string
  parserAvailable?: boolean
  quality?: QualityInfo
}

export interface QualityInfo {
  qualityScore: number
  embeddingRatio: number
  chineseCharRatio: number
  avgChunkChars: number
  maxChunkChars: number
  shortChunks: number
  emptyChunks: number
  warnings: string[]
}

// 删除请求
export interface KnowledgeIdRequest {
  docId: string
  directory: string
}

// 文档详情（含 chunks）
export interface DocumentDetailResponse {
  docId: string
  title: string
  collection: string
  sourceUri: string
  chunkCount: number
  sourceContent: string
  chunks: ChunkView[]
}

export interface ChunkView {
  seq: number
  content: string
  contextPrefix: string
  tokenCount: number
}

// 检索测试请求
export interface KnowledgeRetrieveTestRequest {
  directory: string
  query: string
  collection?: string
  topK?: number
  minScore?: number
  mode?: RetrieveMode
}

// 检索命中
export interface KnowledgeRetrieveHit {
  id: string
  docId: string
  content: string
  score: number
  sourceUri?: string
  collection?: string
}

// 分页响应
export interface PageResponse<T> {
  content: T[]
  totalElements: number
  totalPages: number
  size: number
  number: number
  first: boolean
  last: boolean
  empty: boolean
}
