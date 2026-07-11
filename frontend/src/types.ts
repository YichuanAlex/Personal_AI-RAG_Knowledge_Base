export interface DocItem {
  docId?: string
  id?: string
  title?: string
  format?: string
  sourceUri?: string
  chunkCount?: number
  workspaceScope?: string
  collection?: string
}

export interface ChunkFull {
  id: string
  seq: number
  chunkLevel?: number
  content: string
  tokenCount?: number
  blockRole?: string
  headingPath?: string
  parentChunkId?: string | null
  pageNo?: number
  chunkRole?: string
  statementOrdinal?: string
  type?: 'PARENT' | 'EVIDENCE' | 'NORMAL'
}

export interface ChunkView {
  seq: number
  content: string
  contextPrefix: string
  tokenCount: number
}

export interface DocDetail {
  docId: string
  title: string
  collection: string
  sourceUri: string
  chunkCount: number
  sourceContent: string
  chunks: ChunkView[]
  qualityReport?: QualityReport
}

export interface QualityInfo {
  qualityScore?: number
  embeddingRatio?: number
  chineseCharRatio?: number
  avgChunkChars?: number
  maxChunkChars?: number
  shortChunks?: number
  emptyChunks?: number
  warnings?: string[]
}

export interface QualityReport {
  docId?: string
  parserName?: string
  status?: string
  qualityScore?: number
  summary?: QualitySummary
  issues?: QualityIssue[]
  gate?: GateResult
}

export interface QualitySummary {
  pageCount?: number
  blockCount?: number
  acceptedBlockCount?: number
  degradedBlockCount?: number
  rejectedBlockCount?: number
  tableCount?: number
  imageCount?: number
  ocrUsed?: boolean
}

export interface QualityIssue {
  stage?: string
  severity?: string
  code?: string
  message?: string
  page?: number
  blockId?: string
}

export interface GateResult {
  indexable?: boolean
  reason?: string
}

export interface BenchmarkMetric {
  value: number
  threshold: number
  passed: boolean
}

export interface BenchmarkData {
  parserName: string | null
  parserVersion: string | null
  scoredAt: string | null
  overallGate: string | null
  metrics: Record<string, BenchmarkMetric> | null
  allMetrics: Record<string, number> | null
  thresholds: Record<string, number>
  passedDocs: number
  totalDocs: number
  failingDocs: string[]
  _reason?: string
}

export interface ParserEngineInfo {
  name?: string
  version?: string
  description?: string
  healthy?: boolean
  mimeTypes?: string[]
}

export interface ParserStatus {
  available?: boolean
  reason?: string
  pdfEngine?: string
  pdfEngineHealthy?: boolean
  pdfEngineDescription?: string
  engineCount?: number
  engines?: ParserEngineInfo[]
}

export interface UploadResult {
  docId: string
  chunks?: number
  embedded?: number
  format?: string
  parsedChars?: number
  status?: string
  failures?: string[]
  parserName?: string
  parserVersion?: string
  parserAvailable?: boolean
  quality?: QualityInfo
}

export interface UploadRecord extends UploadResult {
  name: string
  size: number
  at: string
}

export interface IngestJob {
  jobId?: string
  docId?: string
  title?: string
  status?: string
  currentPage?: number
  totalPages?: number
  percent?: number
  stage?: string
  finishedAt?: number
  error?: string
  result?: UploadResult
  failures?: string[]
}

export interface ChunkTreeNode {
  seq: number
  chunkLevel: number
  headingPath: string[]
  tokenCount: number
  content: string
  type: 'TABLE' | 'HEADER' | 'BODY'
  parentSeq: number | null
  childrenSeqs: number[]
  collapsed?: boolean
}

export interface ChunkTreeResponse {
  docId: string
  title: string
  totalChunks: number
  nodes: ChunkTreeNode[]
}

export interface QueryPlan {
  intent: string
  filters: Record<string, string>
}

export interface StageHit {
  chunkId: string | number
  docId?: string
  rank: number
  score: number
  source?: string
  content?: string
  headingPath?: string[]
}

export interface RetrieveDebugResponse {
  query: string
  queryPlan: QueryPlan
  topK: number
  abstained: boolean
  abstainReason: string | null
  stages: Record<string, StageHit[]>
  retrievalTrace?: RetrievalTrace | null
}

export interface FullStageData {
  stageName: string
  data: any
}

export interface RetrievalTestHit {
  id: string
  docId: string
  content: string
  score: number
  sourceUri: string
  collection?: string
  metadata?: Record<string, any>
  scoreSource?: string
  denseRank?: number
  lexicalRank?: number
  rrfRank?: number
  rerankRank?: number
  finalRank?: number
  pageNo?: number
  headingPath?: string
}

export interface AblationModeResult {
  mode: string
  metrics: Record<string, number>
}

export interface AblationBenchmark {
  date: string
  corpus?: string
  embedder?: string
  reranker?: string
  golden?: string
  goldenUnresolvedIds?: number
  realBge?: boolean
  results: AblationModeResult[]
}

export interface TraceStageStat {
  executed: boolean
  candidateCount: number
  latencyMs: number
}

export interface TraceRrfStat {
  executed: boolean
  k: number
  denseWeight: number
  lexicalWeight: number
}

export interface TraceRerankStat {
  status: string
  inputCount: number
  outputCount: number
  latencyMs: number
}

export interface TraceSmallToBigStat {
  status: string
  expandedParentCount: number
}

export interface TraceCandidate {
  id: string
  docId: string
  pageNo: number
  regionIds: string[]
  headingPath: string | null
  parentChunkId: string | null
  denseRank: number
  denseScore: number
  lexicalRank: number
  lexicalScore: number
  rrfRank: number
  rrfScore: number
  denseContribution: number
  lexicalContribution: number
  rerankRank: number
  rerankScore: number
  finalRank: number
  reasonCodes: string[]
}

export interface RetrievalTrace {
  query: string
  profile: string
  effectiveMode: string
  dense: TraceStageStat
  lexical: TraceStageStat
  rrf: TraceRrfStat
  rerank: TraceRerankStat
  smallToBig: TraceSmallToBigStat
  finalTopK: number
  totalLatencyMs: number
  candidates: TraceCandidate[]
}

export interface TraceRow {
  id: string
  docId: string
  pageNo: number
  headingPath: string | null
  regionIds: string[]
  parentChunkId: string | null
  denseRank: number
  denseScore: number
  lexicalRank: number
  lexicalScore: number
  rrfRank: number
  rrfScore: number
  rerankRank: number
  rerankScore: number
  finalRank: number
  reasonCodes: string[]
  content: string
  expanded: boolean
}