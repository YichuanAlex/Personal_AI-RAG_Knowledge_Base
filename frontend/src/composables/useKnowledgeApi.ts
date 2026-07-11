import type { DocItem, DocDetail, ParserStatus, UploadResult, IngestJob, ChunkTreeResponse, RetrieveDebugResponse, FullStageData, RetrievalTestHit, AblationBenchmark, BenchmarkData, GateResult, QualityReport, QualityIssue, TraceRow, AblationModeResult, StageHit, QueryPlan } from '../types'

export const UPLOAD_DIR = 'rag_uploads'
export const QUERY_DIR = '__all__'
export const COLLECTION = 'default'

export async function check(): Promise<{ online: boolean; health: Record<string, unknown> }> {
  try {
    const r = await fetch('/api/knowledge/health', { method: 'POST', headers: { 'Content-Type': 'application/json' } })
    if (!r.ok) throw new Error(String(r.status))
    const json = await r.json()
    return { online: true, health: json.data ?? json }
  } catch (e) {
    return { online: false, health: {} }
  }
}

export async function fetchParserStatus(): Promise<ParserStatus> {
  try {
    const r = await fetch('/api/knowledge/parser-status', { method: 'POST', headers: { 'Content-Type': 'application/json' } })
    if (!r.ok) throw new Error(String(r.status))
    const json = await r.json()
    return json.data ?? json
  } catch (e) {
    return { available: false, reason: e instanceof Error ? e.message : 'unknown' }
  }
}

export async function refreshDocs(directory: string): Promise<{ docs: DocItem[]; totalElements: number }> {
  const r = await fetch('/api/knowledge/list', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ directory, collection: COLLECTION, page: 1, pageSize: 500, size: 500 }),
  })
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
  const json = await r.json()
  const data = json.data ?? json
  const docs = Array.isArray(data) ? data : (data?.content ?? data?.records ?? data?.list ?? [])
  const pageResp = json.data
  let totalElements = docs.length
  if (pageResp && typeof pageResp.totalElements === 'number') {
    totalElements = pageResp.totalElements
  } else if (pageResp && typeof pageResp.total === 'number') {
    totalElements = pageResp.total
  }
  return { docs, totalElements }
}

export async function uploadOne(file: File, directory: string, addLog: (msg: string) => void): Promise<{ result: UploadResult; file: File }> {
  addLog(`上传开始: ${file.name} (${formatBytes(file.size)})`)
  const fd = new FormData()
  fd.append('directory', directory)
  fd.append('collection', COLLECTION)
  fd.append('file', file)
  const r = await fetch('/api/knowledge/upload-file-async', { method: 'POST', body: fd })
  let json: any = null
  try { json = await r.json() } catch { /* ignore */ }
  if (!r.ok) {
    const message = json?.message ?? `${r.status} ${r.statusText}`
    addLog(`上传失败: ${file.name} | ${message}`)
    throw new Error(message)
  }
  const jobId = (json.data ?? json)?.jobId
  if (!jobId) throw new Error('缺少 jobId')
  addLog(`后台解析任务已提交: ${file.name} | ${jobId}`)
  const job = await waitIngestJob(jobId, file.name, addLog)
  const result: UploadResult = job.result ?? {
    docId: job.docId ?? jobId,
    status: job.status ?? 'failed',
    failures: job.failures ?? (job.error ? [job.error] : ['ingest_failed']),
  }
  return { result, file }
}

export async function waitIngestJob(jobId: string, fileName: string, addLog: (msg: string) => void): Promise<IngestJob> {
  let lastStage = ''
  for (;;) {
    await new Promise((resolve) => window.setTimeout(resolve, 2000))
    const r = await fetch('/api/knowledge/ingest-status', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ docId: jobId }),
    })
    if (!r.ok) throw new Error(`任务状态查询失败: ${r.status}`)
    const json = await r.json()
    const job = (json.data ?? json) as IngestJob
    if (!job) throw new Error(`任务不存在: ${jobId}`)
    const stage = `${job.stage ?? job.status ?? '处理中'} ${job.percent ?? 0}%`
    if (stage !== lastStage) {
      addLog(`解析进度: ${fileName} | ${stage}`)
      lastStage = stage
    }
    if (job.finishedAt || ['success', 'partial', 'failed'].includes(job.status ?? '')) return job
  }
}

export async function fetchDocDetail(docId: string, directory: string): Promise<DocDetail> {
  const r = await fetch('/api/knowledge/detail', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ docId, directory, collection: COLLECTION }),
  })
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
  const json = await r.json()
  return (json.data ?? json) as DocDetail
}

export async function fetchBackendLogs(): Promise<string[]> {
  try {
    const t = await fetch('/api/debug/logs?lines=80&source=backend').then((r) => r.text())
    return t.split('\n').filter((line) => line.trim()).slice(-80)
  } catch {
    return []
  }
}

export async function fetchBenchmark(parserName?: string): Promise<BenchmarkData> {
  try {
    const params = parserName ? `?parserName=${encodeURIComponent(parserName)}` : ''
    const r = await fetch(`/api/rag-debug/parser/benchmark${params}`)
    if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
    const json = await r.json()
    return (json.data ?? json) as BenchmarkData
  } catch (e) {
    return {
      parserName: null, parserVersion: null, scoredAt: null,
      overallGate: null, metrics: null, allMetrics: null,
      thresholds: {}, passedDocs: 0, totalDocs: 0, failingDocs: [],
      _reason: e instanceof Error ? e.message : '获取失败',
    }
  }
}

export async function fetchChunkTree(docId: string): Promise<ChunkTreeResponse> {
  try {
    const r = await fetch(`/api/knowledge/chunks?docId=${encodeURIComponent(docId)}`)
    if (!r.ok) throw new Error(`${r.status}`)
    const json = await r.json()
    return (json.data ?? json) as ChunkTreeResponse
  } catch (e) {
    console.error('Chunk tree load failed:', e)
    throw e
  }
}

/** 拉取指定文档的真实 chunk 列表(/api/knowledge/chunks 返回 List<ChunkTreeNode>)。无 mock 回退。 */
export async function fetchDocChunks(docId: string): Promise<import('../types').ChunkFull[]> {
  const r = await fetch(`/api/knowledge/chunks?docId=${encodeURIComponent(docId)}`)
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
  const json = await r.json()
  const data = json.data ?? json
  const list = Array.isArray(data) ? data : (data?.nodes ?? [])
  return list.map((n: any) => ({
    id: n.id ?? `${docId}#${n.seq}`,
    seq: n.seq,
    chunkLevel: n.chunkLevel,
    content: n.content ?? '',
    tokenCount: n.tokenCount,
    blockRole: n.blockRole ?? '',
    headingPath: typeof n.headingPath === 'string' ? n.headingPath : JSON.stringify(n.headingPath ?? []),
    parentChunkId: n.parentChunkId ?? null,
    pageNo: n.pageNo,
    chunkRole: n.metadata?.chunkRole ?? '',
    statementOrdinal: n.metadata?.statementOrdinal ?? '',
    type: (n.metadata?.chunkRole === 'evidence' ? 'EVIDENCE'
      : n.metadata?.chunkRole === 'parent' ? 'PARENT' : 'NORMAL') as 'PARENT' | 'EVIDENCE' | 'NORMAL',
  }))
}

export async function doRetrieveDebug(query: string, topK: number, directory: string): Promise<RetrieveDebugResponse> {
  const r = await fetch('/api/knowledge/retrieve-debug', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ query, topK, directory, collection: COLLECTION, mode: 'hybrid_rerank' }),
  })
  if (!r.ok) throw new Error(`${r.status}`)
  const json = await r.json()
  return adaptRetrieveDebugResponse(json.data ?? json)
}

export async function fetchRetrieveTest(query: string, mode: string, topK: number, minScore: number, directory: string): Promise<RetrievalTestHit[]> {
  // SINGLE SOURCE OF TRUTH: 请求 mode 直接透传, 不再对 hybrid_rerank 省略字段(旧 bug 导致后端 fallback 到 hybrid)。
  const body: Record<string, any> = { query, topK, directory, collection: COLLECTION, mode: MODE_API_MAPPING[mode] ?? mode }
  if (minScore > 0) body.minScore = minScore
  const r = await fetch('/api/knowledge/retrieve-test', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
  const json = await r.json()
  const data = json.data ?? json
  return Array.isArray(data) ? data : []
}

/** 前端 mode 值 → 后端 enum 的唯一集中映射。禁止依赖后端默认 fallback。 */
export const MODE_API_MAPPING: Record<string, string> = {
  vector_only: 'vector_only',
  bm25_only: 'bm25_only',
  hybrid: 'hybrid',
  hybrid_rerank: 'hybrid_rerank',
}

/** 从后端返回的真实 scoreSource 推导运行真相(effectiveMode + rerankStatus)。 */
export function deriveRuntimeTruth(scoreSource: string | undefined): { effectiveMode: string; rerankStatus: string } {
  switch (scoreSource) {
    case 'reranker_relevance': return { effectiveMode: 'hybrid_rerank', rerankStatus: 'ACTIVE' }
    case 'rrf_fusion_rerank_degraded': return { effectiveMode: 'hybrid_rerank', rerankStatus: 'DEGRADED' }
    case 'rrf_fusion': return { effectiveMode: 'hybrid', rerankStatus: 'DISABLED' }
    case 'dense_cosine': return { effectiveMode: 'vector_only', rerankStatus: 'N/A' }
    case 'bm25': return { effectiveMode: 'bm25_only', rerankStatus: 'N/A' }
    default: return { effectiveMode: 'unknown', rerankStatus: 'UNKNOWN' }
  }
}

/** 阶段 rank 已是 1-based, 直接展示; <=0 显示 —。禁止再 +1。 */
export function formatRank(rank: number | undefined | null): string {
  return typeof rank === 'number' && rank > 0 ? `#${rank}` : '—'
}

export async function fetchAblationData(): Promise<AblationBenchmark | null> {
  try {
    const r = await fetch('/api/knowledge/benchmark', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
    })
    if (!r.ok) throw new Error(`${r.status}`)
    const json = await r.json()
    return (json.data ?? json) as AblationBenchmark
  } catch {
    try {
      const r2 = await fetch('/retrieval-benchmark.json')
      if (r2.ok) return await r2.json()
    } catch {}
    return null
  }
}

export function docId(d: DocItem) {
  return d.docId ?? d.id ?? ''
}

export function docTitle(d: DocItem) {
  return d.title ?? docId(d)
}

export function docFormat(d: DocItem) {
  const explicit = d.format?.trim()
  if (explicit) return explicit.toLowerCase()
  const uri = (d.sourceUri ?? '').toLowerCase()
  const match = uri.match(/\.([a-z0-9]+)(?:$|\?)/)
  return match?.[1] ?? '?'
}

export function isPdf(d: DocItem) {
  const uri = (d.sourceUri ?? '').toLowerCase()
  return uri.endsWith('.pdf') || docFormat(d) === 'pdf'
}

export function formatBytes(bytes?: number) {
  const value = Number(bytes ?? 0)
  if (value < 1024) return `${value} B`
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`
  return `${(value / 1024 / 1024).toFixed(1)} MB`
}

export function percent(value?: number) {
  if (typeof value !== 'number' || Number.isNaN(value)) return '--'
  return `${Math.round(value * 100)}%`
}

export function fixed(value?: number, digits = 2) {
  if (typeof value !== 'number' || Number.isNaN(value)) return '--'
  return value.toFixed(digits)
}

export function gateText(gate?: GateResult) {
  if (!gate) return '未生成验收报告'
  return gate.indexable ? '可入库' : '拒绝入库'
}

export function gateStatusText(report?: QualityReport | null) {
  if (!report?.gate) return '未生成报告'
  if (!report.gate.indexable) return '拒绝入库'
  const degraded = report.summary?.degradedBlockCount ?? 0
  const issues = report.issues?.length ?? 0
  return degraded > 0 || issues > 0 ? '可入库，需复核' : '可入库'
}

export function issueTone(issue: QualityIssue) {
  const severity = (issue.severity ?? '').toLowerCase()
  if (severity === 'error' || severity === 'fatal') return 'issue-error'
  if (severity === 'warn' || severity === 'warning') return 'issue-warn'
  return 'issue-info'
}

export function readyClass(value: unknown) {
  return value ? 'ok' : 'bad'
}

export function readyText(value: unknown) {
  return value ? 'OK' : 'FAIL'
}

export function logTone(line: string) {
  if (/失败|error|ERROR|FATAL|Exception|Broken pipe|parser_unavailable/.test(line)) return 'log-error'
  if (/完成|success|SUCCESS|上传完成|查看文档/.test(line)) return 'log-ok'
  if (/page:|解析进度|OCR|ParserEngine|Paddle/.test(line)) return 'log-page'
  if (/text:/.test(line)) return 'log-text'
  if (/table:/.test(line)) return 'log-table'
  if (/image:/.test(line)) return 'log-image'
  if (/上传开始|后台解析任务/.test(line)) return 'log-upload'
  return ''
}

export function cleanBackendLine(line: string) {
  if (/ClientAbortException|Broken pipe|OutputBuffer|SocketChannelImpl|TaskThread|ApplicationFilterChain|Coyote/.test(line)) return ''
  return line
}

export function scoreColor(s: number): string {
  if (s >= 0.8) return '#86efac'
  if (s >= 0.6) return '#4ade80'
  if (s >= 0.4) return '#fbbf24'
  if (s >= 0.2) return '#f87171'
  return '#52525b'
}

export function clip(s: string | undefined, n: number): string {
  if (!s) return ''
  return s.length > n ? s.slice(0, n) + '…' : s
}

export function modeLabel(m: string) {
  const map: Record<string, string> = { bm25_only: 'BM25', vector_only: 'Dense', hybrid: 'Hybrid RRF', hybrid_rerank: 'Hybrid+Rerank' }
  return map[m] ?? m
}

export function modeColor(m: string) {
  const map: Record<string, string> = {
    DENSE_ONLY: '#3b82f6', VECTOR_ONLY: '#3b82f6',
    LEXICAL_ONLY: '#f59e0b', BM25_ONLY: '#f59e0b',
    HYBRID_RRF: '#8b5cf6', HYBRID: '#8b5cf6',
    HYBRID_RRF_RERANK: '#22c55e', RERANK: '#06b6d4', FULL: '#22c55e',
  }
  return map[m] ?? '#71717a'
}

export function adaptRetrieveDebugResponse(raw: any): RetrieveDebugResponse {
  const stagesRaw: FullStageData[] = Array.isArray(raw.stages) ? raw.stages : []

  const pull = (name: string): any[] => {
    const s = stagesRaw.find(x => x.stageName === name)
    const d = s?.data
    if (Array.isArray(d)) return d
    if (d && Array.isArray(d.hits)) return d.hits
    if (d && Array.isArray(d.passages)) return d.passages
    if (d && Array.isArray(d.evidence)) return d.evidence
    return []
  }

  const toHit = (arr: any[]): StageHit[] => arr.map((h: any) => {
    const idRaw = h.chunkId ?? h.id ?? h.chunkSeq ?? h.seq ?? ''
    const docId = h.docId ?? (typeof h.id === 'string' ? h.id.split('#')[0] : undefined)
    return {
      chunkId: idRaw,
      docId,
      rank: typeof h.rank === 'number' ? h.rank : (typeof h.seq === 'number' ? h.seq : 0),
      score: typeof h.score === 'number' ? h.score : 0,
      source: h.source ?? h.stageName ?? 'unknown',
      content: h.content ?? '',
      headingPath: Array.isArray(h.headingPath)
        ? h.headingPath
        : (h.metadata?.headingPath ? safeJsonArray(h.metadata.headingPath) : []),
    }
  })

  const stageNames = [
    'queryPlan', 'denseCandidates', 'bm25Candidates', 'rrfCandidates',
    'diversityPooled', 'reranked', 'parentExpanded', 'selectedEvidence',
    'evidencePacket', 'finalPassages',
  ]
  const stages: Record<string, StageHit[]> = {}
  for (const n of stageNames) {
    if (n === 'queryPlan') continue
    stages[n] = toHit(pull(n))
  }

  const qpStage = stagesRaw.find(x => x.stageName === 'queryPlan')
  let queryPlan: QueryPlan = raw.queryPlan
  if (!queryPlan || typeof queryPlan !== 'object') {
    queryPlan = (qpStage && qpStage.data && typeof qpStage.data === 'object')
      ? (qpStage.data as QueryPlan)
      : { intent: '', filters: {} }
  }

  const traceStage = stagesRaw.find(x => x.stageName === 'retrievalTrace')
  const traceRaw = traceStage?.data
  const retrievalTrace = traceRaw && typeof traceRaw === 'object' ? (traceRaw as any) : null

  return {
    query: raw.query ?? '',
    queryPlan,
    topK: raw.topK ?? 5,
    abstained: raw.abstained ?? false,
    abstainReason: raw.abstainReason ?? null,
    stages,
    retrievalTrace,
  }
}

export function safeJsonArray(v: unknown): string[] {
  try {
    const p = JSON.parse(String(v))
    return Array.isArray(p) ? p.map(String) : []
  } catch {
    return []
  }
}

export function rankLabel(rank: number): string {
  return rank > 0 ? `#${rank}` : '—'
}

export function isPromoted(c: TraceRow): boolean {
  return c.reasonCodes.includes('RERANK_PROMOTED')
}

export function isDemoted(c: TraceRow): boolean {
  return c.reasonCodes.includes('RERANK_DEMOTED')
}

export function ablBestClass(metrics: Record<string, number>, key: string, allResults: AblationModeResult[]): string {
  const vals = allResults.map(r => r.metrics[key]).filter(v => v !== undefined && v !== null)
  const best = Math.max(...vals)
  return (metrics[key] ?? 0) >= best ? 'abl-best' : ''
}

export function fmtMetric(v: number | undefined | null, decimals = 3): string {
  if (v === null || v === undefined) return '--'
  return v.toFixed(decimals)
}