<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { renderChunkMd } from './composables/useMarkdown'
import * as api from './composables/useKnowledgeApi'
import type {
  DocItem, DocDetail, BenchmarkData, ParserStatus, UploadRecord,
  ChunkTreeResponse, RetrieveDebugResponse, RetrievalTestHit,
  AblationBenchmark, RetrievalTrace, TraceRow,
} from './types'
import CorpusTab from './components/tabs/CorpusTab.vue'
import RetrievalTestTab from './components/tabs/RetrievalTestTab.vue'
import ChunkPreviewTab from './components/tabs/ChunkPreviewTab.vue'
import ReplayTab from './components/tabs/ReplayTab.vue'
import AblationTab from './components/tabs/AblationTab.vue'

const online = ref<boolean | null>(null)
const health = ref<Record<string, unknown>>({})
const parserStatus = ref<ParserStatus>({})
const docs = ref<DocItem[]>([])
const totalElements = ref(0)
const docsLoading = ref(false)
const uploading = ref(false)
const uploadError = ref('')

const selectedDoc = ref<DocItem | null>(null)
const docDetail = ref<DocDetail | null>(null)
const detailLoading = ref(false)
const detailError = ref('')

const uploadedFiles = ref<Map<string, File>>(new Map())
const pdfBlobUrls = ref<Map<string, string>>(new Map())
const staticPdfMap = ref<Record<string, string>>({})
const uploadHistory = ref<UploadRecord[]>([])

const directory = '__all__'
const frontendLogs = ref<string[]>([])
const backendLogs = ref<string[]>([])
const benchmark = ref<BenchmarkData | null>(null)
const benchmarkLoading = ref(false)
let logTimer: number | null = null

const activeTab = ref<'corpus' | 'chunkPreview' | 'retrievalTest' | 'replay' | 'ablation'>('corpus')

const chunkTreeDocId = ref('')
const chunkTreeResp = ref<ChunkTreeResponse | null>(null)
const chunkTreeLoading = ref(false)

const retrieveQuery = ref('')
const retrieveTopK = ref(5)
const retrieveResp = ref<RetrieveDebugResponse | null>(null)
const retrieveLoading = ref(false)
const retrieveError = ref('')
const showChunkTree = ref(false)

const testQuery = ref('')
const testMode = ref<'bm25_only' | 'vector_only' | 'hybrid' | 'hybrid_rerank'>('hybrid_rerank')
const testTopK = ref(5)
const testMinScore = ref(0.0)
const testResp = ref<RetrievalTestHit[]>([])
const testLoading = ref(false)
const testError = ref('')
// 检索范围: 当前文档 / 当前知识库(scope) / 全部
const retrievalScope = ref<'current_document' | 'current_scope' | 'all'>('current_document')
const docChunks = ref<import('./types').ChunkFull[]>([])
const docChunksLoading = ref(false)
const locateChunkSeq = ref<number | null>(null)

const ablationData = ref<AblationBenchmark | null>(null)
const ablationLoading = ref(false)

const deleting = ref<string | null>(null)

const providerInfo = computed(() => {
  const v = health.value.providerInfo
  return typeof v === 'string' ? v : ''
})

const embedderLabel = computed(() => {
  const info = providerInfo.value
  if (!info) return 'BGE'
  const m = info.match(/embed=(\S+)/)
  return m ? m[1] : 'BGE'
})

const rerankerLabel = computed(() => {
  const info = providerInfo.value
  if (!info) return '--'
  const m = info.match(/rerank=(\S+)/)
  return m ? m[1] : '--'
})

const docTotal = computed(() => docs.value.length)
const chunkTotal = computed(() => docs.value.reduce((s, d) => s + Number(d.chunkCount ?? 0), 0))

const pdfParserMode = computed(() => {
  const name = parserStatus.value.pdfEngine || 'none'
  if (name === 'paddleocr-vl') return 'OCR: PaddleOCR-VL'
  if (name === 'none') return '无 PDF 引擎'
  return name
})

const pdfParserDetail = computed(() => {
  const desc = parserStatus.value.pdfEngineDescription || parserStatus.value.reason || ''
  const count = parserStatus.value.engineCount ?? parserStatus.value.engines?.length ?? 0
  return desc ? `${desc} · ${count} engine` : `${count} engine`
})

const selectedUpload = computed(() => {
  if (!selectedDoc.value) return null
  const id = api.docId(selectedDoc.value)
  return uploadHistory.value.find((item) => item.docId === id) ?? null
})

const selectedQuality = computed(() => selectedUpload.value?.quality ?? null)
const selectedQualityReport = computed(() => docDetail.value?.qualityReport ?? null)

const formatStats = computed(() => {
  const map = new Map<string, { format: string; count: number; chunks: number }>()
  for (const doc of docs.value) {
    const fmt = api.docFormat(doc)
    const item = map.get(fmt) ?? { format: fmt, count: 0, chunks: 0 }
    item.count += 1; item.chunks += Number(doc.chunkCount ?? 0)
    map.set(fmt, item)
  }
  return [...map.values()].sort((a, b) => b.count - a.count)
})

const parsedMarkdown = computed(() => {
  if (!docDetail.value) return ''
  if (docDetail.value.sourceContent) return docDetail.value.sourceContent
  return docDetail.value.chunks.map((c) => c.content).join('\n\n')
})

const renderedHtml = computed(() => {
  if (!parsedMarkdown.value) return ''
  const cid = selectedDoc.value ? api.docId(selectedDoc.value) : ''
  return renderChunkMd(parsedMarkdown.value, cid || undefined)
})

const pdfBlobUrl = computed(() => {
  if (!selectedDoc.value) return null
  const id = api.docId(selectedDoc.value)
  const cached = pdfBlobUrls.value.get(id)
  if (cached) return cached
  const file = uploadedFiles.value.get(id)
  if (file) {
    const url = URL.createObjectURL(file)
    pdfBlobUrls.value.set(id, url)
    return url
  }
  const staticPath = staticPdfMap.value[id]
  if (staticPath) {
    return window.location.origin + '/' + staticPath
  }
  return null
})

const filterText = computed(() => {
  const f = retrieveResp.value?.queryPlan?.filters
  if (!f) return '—'
  return Object.entries(f).map(([k, v]) => `${k}:${v}`).join(' · ')
})

const traceRows = computed<TraceRow[]>(() => {
  const data = retrieveResp.value
  if (!data || !data.retrievalTrace) return []
  const finalHits = data.stages?.finalPassages ?? []
  const contentById = new Map<string, string>()
  for (const h of finalHits) contentById.set(String(h.chunkId), h.content ?? '')
  return data.retrievalTrace.candidates.map(c => ({
    id: c.id, docId: c.docId, pageNo: c.pageNo, headingPath: c.headingPath ?? null,
    regionIds: Array.isArray(c.regionIds) ? c.regionIds : [], parentChunkId: c.parentChunkId ?? null,
    denseRank: c.denseRank, denseScore: c.denseScore, lexicalRank: c.lexicalRank, lexicalScore: c.lexicalScore,
    rrfRank: c.rrfRank, rrfScore: c.rrfScore, rerankRank: c.rerankRank, rerankScore: c.rerankScore,
    finalRank: c.finalRank, reasonCodes: Array.isArray(c.reasonCodes) ? c.reasonCodes : [],
    content: contentById.get(c.id) ?? '', expanded: false,
  }))
})

const trace = computed<RetrievalTrace | null>(() => retrieveResp.value?.retrievalTrace ?? null)

const rerankStatusClass = computed(() => {
  const s = trace.value?.rerank.status
  if (s === 'RERANK_ACTIVE') return 'st-ok'
  if (s === 'RERANK_DEGRADED') return 'st-warn'
  return 'st-off'
})

const s2bStatusClass = computed(() => {
  const s = trace.value?.smallToBig.status
  if (s === 'S2B_ACTIVE') return 'st-ok'
  if (s === 'S2B_ACTIVE_BUT_NOT_TRIGGERED') return 'st-warn'
  return 'st-off'
})

const s2bStatusText = computed(() => {
  const s = trace.value?.smallToBig.status
  if (s === 'S2B_ACTIVE') return 'ACTIVE（本次触发父块合并）'
  if (s === 'S2B_ACTIVE_BUT_NOT_TRIGGERED') return 'ACTIVE_BUT_NOT_TRIGGERED（启用但未触发）'
  return 'DISABLED（未启用）'
})

const rerankStatusText = computed(() => {
  const s = trace.value?.rerank.status
  if (s === 'RERANK_ACTIVE') return 'ACTIVE（真重排）'
  if (s === 'RERANK_DEGRADED') return 'DEGRADED（请求但降级，禁止谎称已重排）'
  return 'DISABLED（未请求）'
})

const isRealBge = computed(() => { const e = ablationData.value?.embedder ?? ''; return /real/i.test(e) })
const lexicalOnlyRecall = computed(() => { const r = ablationData.value?.results?.find(x => x.mode === 'LEXICAL_ONLY'); return r ? (r.metrics['recall@5'] ?? 0) : null })

onBeforeUnmount(() => {
  for (const url of pdfBlobUrls.value.values()) URL.revokeObjectURL(url)
  if (logTimer) clearInterval(logTimer)
})

onMounted(async () => {
  await doCheck()
  await doFetchParserStatus()
  await doRefreshDocs()
  void doFetchBenchmark()
  void doFetchAblationData()
  void fetchStaticPdfMap()
  logTimer = window.setInterval(doFetchBackendLogs, 3000)
  void doFetchBackendLogs()
})

function addLog(text: string) {
  const t = new Date().toLocaleTimeString()
  frontendLogs.value.push(`[${t}] ${text}`)
  while (frontendLogs.value.length > 120) frontendLogs.value.shift()
}

async function fetchStaticPdfMap() {
  try {
    const r = await fetch('/original-pdf-map.json')
    if (r.ok) staticPdfMap.value = await r.json()
  } catch { /* 文件不存在则忽略 */ }
}

const visibleBackendLogs = computed(() => backendLogs.value.map(api.cleanBackendLine).filter(Boolean).slice(-50))

async function doCheck() {
  const { online: o, health: h } = await api.check()
  online.value = o; health.value = h
  if (!o) addLog('健康检查失败')
}

async function doFetchParserStatus() {
  parserStatus.value = await api.fetchParserStatus()
  if (!parserStatus.value.available) addLog(`解析状态获取失败: ${parserStatus.value.reason ?? 'unknown'}`)
}

async function doRefreshDocs() {
  docsLoading.value = true
  try {
    const r = await api.refreshDocs(directory)
    docs.value = r.docs; totalElements.value = r.totalElements
  } catch (e) {
    addLog(`文档列表刷新失败: ${e instanceof Error ? e.message : 'unknown'}`)
  } finally { docsLoading.value = false }
}

async function onUpload(e: Event) {
  const input = e.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  if (!files.length) return
  uploading.value = true; uploadError.value = ''
  let lastDocId = ''
  try {
    for (const file of files) {
      const { result } = await api.uploadOne(file, directory, addLog)
      lastDocId = result.docId || lastDocId
      if (file.type === 'application/pdf' || file.name.toLowerCase().endsWith('.pdf')) uploadedFiles.value.set(result.docId, file)
      uploadHistory.value.unshift({ ...result, name: file.name, size: file.size, at: new Date().toLocaleTimeString() })
      uploadHistory.value = uploadHistory.value.slice(0, 30)
      addLog(`上传完成: ${file.name} | status=${result.status ?? '--'}`)
    }
    input.value = ''
    await doRefreshDocs()
    const found = docs.value.find((x) => api.docId(x) === lastDocId)
    if (found) await selectDoc(found)
  } catch (err) { uploadError.value = err instanceof Error ? err.message : '上传失败' }
  finally { uploading.value = false }
}

async function selectDoc(d: DocItem) {
  selectedDoc.value = d; docDetail.value = null; detailLoading.value = true; detailError.value = ''
  // 文档切换: 清空上一轮检索结果 + chunk 选中态, 重新加载 chunks
  testResp.value = []; testError.value = ''; locateChunkSeq.value = null
  docChunks.value = []
  addLog(`查看文档: ${api.docTitle(d)} (${api.docId(d)})`)
  try { docDetail.value = await api.fetchDocDetail(api.docId(d), directory) }
  catch (e) { detailError.value = e instanceof Error ? e.message : '详情加载失败' }
  finally { detailLoading.value = false }
  void loadDocChunks(api.docId(d))
}

async function loadDocChunks(id: string) {
  if (!id) return
  docChunksLoading.value = true
  try { docChunks.value = await api.fetchDocChunks(id) }
  catch (e) { docChunks.value = []; addLog(`chunk 加载失败: ${e instanceof Error ? e.message : 'unknown'}`) }
  finally { docChunksLoading.value = false }
}

/** 检索范围 → directory(scope)解析。 */
function resolveRetrievalDirectory(): string {
  if (retrievalScope.value === 'all') return '__all__'
  const scope = (selectedDoc.value as any)?.workspaceScope
  return scope && scope.length ? scope : '__all__'
}

function onTestModeChange(m: string) {
  testMode.value = m as any
  testResp.value = []; testError.value = ''   // mode 变更清空旧结果, 避免误认新结果
}
function onScopeChange(s: string) {
  retrievalScope.value = s as any
  testResp.value = []; testError.value = ''
}

async function deleteDoc(d: DocItem) {
  const id = api.docId(d)
  if (!id) return
  deleting.value = id
  addLog(`删除文档: ${api.docTitle(d)} (${id})`)
  try {
    const r = await fetch('/api/knowledge/delete', {
      method: 'POST', headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ docId: id, directory }),
    })
    if (!r.ok) throw new Error(`${r.status} ${r.statusText}`)
    addLog(`删除成功: ${api.docTitle(d)}`)
    if (selectedDoc.value && api.docId(selectedDoc.value) === id) selectedDoc.value = null
    uploadHistory.value = uploadHistory.value.filter((item) => item.docId !== id)
    await doRefreshDocs()
  } catch (e) {
    addLog(`删除失败: ${e instanceof Error ? e.message : 'unknown'}`)
  } finally { deleting.value = null }
}

async function doFetchBackendLogs() { backendLogs.value = await api.fetchBackendLogs() }
async function doFetchBenchmark() { benchmarkLoading.value = true; try { benchmark.value = await api.fetchBenchmark() } finally { benchmarkLoading.value = false } }

async function doFetchChunkTree() {
  const id = chunkTreeDocId.value.trim()
  if (!id) return
  chunkTreeLoading.value = true
  try { chunkTreeResp.value = await api.fetchChunkTree(id) } finally { chunkTreeLoading.value = false }
}

async function doRetrieveDebug() {
  const q = retrieveQuery.value.trim()
  if (!q) return
  retrieveLoading.value = true; retrieveResp.value = null; retrieveError.value = ''
  try { retrieveResp.value = await api.doRetrieveDebug(q, retrieveTopK.value, directory) }
  catch (e) { retrieveError.value = e instanceof Error ? e.message : '检索回放失败'; retrieveResp.value = null }
  finally { retrieveLoading.value = false }
}

async function demoQuery(q: string) {
  retrieveQuery.value = q
  retrieveLoading.value = true; retrieveResp.value = null; retrieveError.value = ''
  try { retrieveResp.value = await api.doRetrieveDebug(q, retrieveTopK.value, directory) }
  catch (e) { retrieveError.value = e instanceof Error ? e.message : '检索回放失败'; retrieveResp.value = null }
  finally { retrieveLoading.value = false }
}

function toggleCollapse(seq: number) {
  if (!chunkTreeResp.value) return
  const node = chunkTreeResp.value.nodes.find(n => n.seq === seq)
  if (node) node.collapsed = !node.collapsed
}

async function doFetchRetrieveTest() {
  const q = testQuery.value.trim()
  if (!q) return
  testLoading.value = true; testResp.value = []; testError.value = ''
  const scopeMode = retrievalScope.value
  const dir = resolveRetrievalDirectory()
  const curDocId = selectedDoc.value ? api.docId(selectedDoc.value) : ''
  // 当前文档模式: 需要 doc 选中; 内部多取候选再按 docId 过滤, 保证 topK 名额不被同 scope 其它文档挤占
  const wantDocFilter = scopeMode === 'current_document' && curDocId
  const fetchK = wantDocFilter ? Math.max(testTopK.value * 5, 20) : testTopK.value
  try {
    let hits = await api.fetchRetrieveTest(q, testMode.value, fetchK, testMinScore.value, dir)
    if (wantDocFilter) {
      hits = hits.filter(h => h.docId === curDocId).slice(0, testTopK.value)
      // 过滤后 finalRank 重新编号, 保持展示连续
      hits = hits.map((h, i) => ({ ...h, finalRank: i + 1 }))
    }
    testResp.value = hits
    if (!hits.length) testError.value = wantDocFilter ? '当前文档范围内无命中(可切换到"当前知识库/全部")' : '无命中结果'
  } catch (e) {
    testResp.value = []
    testError.value = e instanceof Error ? e.message : '检索失败'
  } finally { testLoading.value = false }
}

function onLocateChunk(seq: number) {
  if (Number.isNaN(seq)) return
  activeTab.value = 'chunkPreview'
  // 强制触发 watch(即使 seq 相同)
  locateChunkSeq.value = null
  nextTick(() => { locateChunkSeq.value = seq })
}

async function doFetchAblationData() { ablationLoading.value = true; try { ablationData.value = await api.fetchAblationData() } finally { ablationLoading.value = false } }
</script>

<template>
  <div class="shell">
    <header class="status-bar">
      <div class="sb-left">
        <div class="brand-mark" :class="online ? 'on' : 'off'" />
        <span class="sb-title">RAG 工业级调试台</span>
        <span class="sb-sep" />
        <span class="sb-chip"><svg width="10" height="10" viewBox="0 0 10 10" fill="none"><circle cx="5" cy="5" r="4" stroke="currentColor" stroke-width="1.2"/></svg>Embed: {{ embedderLabel }}</span>
        <span class="sb-chip"><svg width="10" height="10" viewBox="0 0 10 10" fill="none"><path d="M2 3l3 4 3-4" stroke="currentColor" stroke-width="1.2" fill="none"/></svg>Rerank: {{ rerankerLabel }}</span>
      </div>
      <div class="sb-right">
        <span class="sb-chip">文档 {{ docTotal }}</span>
        <span class="sb-chip">Chunks {{ chunkTotal }}</span>
        <span class="sb-chip" :class="api.readyClass(parserStatus.pdfEngineHealthy)"><svg width="10" height="10" viewBox="0 0 10 10" fill="none"><rect x="1.5" y="1.5" width="7" height="7" rx="1" stroke="currentColor" stroke-width="1.2"/><line x1="3.5" y1="5" x2="6.5" y2="5" stroke="currentColor" stroke-width="1.2"/></svg>{{ pdfParserMode }}</span>
        <span class="sb-chip" :class="online ? 'ok' : 'bad'">{{ online ? '在线' : '离线' }}</span>
      </div>
    </header>
    <div class="app-body">
    <aside class="side">
      <div class="brand">
        <div class="brand-mark" :class="online ? 'on' : 'off'" />
        <div>
          <div class="title">RAG 文档解析调试台</div>
          <div class="sub">{{ online ? (providerInfo || '后端在线') : '后端离线' }}</div>
        </div>
      </div>
      <section class="block">
        <div class="label">服务状态</div>
        <div class="kv"><span>向量库</span><b :class="api.readyClass(health.vectorStoreReady)">{{ api.readyText(health.vectorStoreReady) }}</b></div>
        <div class="kv"><span>Embedding</span><b :class="api.readyClass(health.embedderReady)">{{ api.readyText(health.embedderReady) }}</b></div>
        <div class="kv"><span>Reranker</span><b :class="api.readyClass(health.rerankerReady)">{{ api.readyText(health.rerankerReady) }}</b></div>
        <div class="kv"><span>全文检索</span><b :class="api.readyClass(health.lexicalReady)">{{ api.readyText(health.lexicalReady) }}</b></div>
      </section>
      <section class="block">
        <div class="label label-row"><span>解析方案状态</span><button class="btn-xs" @click="doFetchParserStatus">刷新</button></div>
        <div class="kv"><span>PDF 方案</span><b :class="api.readyClass(parserStatus.pdfEngineHealthy)">{{ pdfParserMode }}</b></div>
        <div class="parser-desc">{{ pdfParserDetail }}</div>
        <div class="engine-list"><div v-for="engine in parserStatus.engines ?? []" :key="engine.name" class="engine-row"><span>{{ engine.name }}{{ engine.version ? ' v' + engine.version : '' }}</span><b :class="api.readyClass(engine.healthy)">{{ api.readyText(engine.healthy) }}</b></div></div>
      </section>
      <section class="block">
        <div class="label">上传不同格式文档</div>
        <label class="drop" :class="{ busy: uploading }"><input type="file" multiple accept=".pdf,.md,.txt,.html,.docx,.xlsx,.pptx,.csv" :disabled="uploading" @change="onUpload" /><span v-if="uploading">处理中...</span><span v-else>选择 PDF / MD / TXT / HTML / Office</span></label>
        <div class="upload-note">目标目录: {{ directory }}</div>
        <div v-if="uploadError" class="err-msg">{{ uploadError }}</div>
      </section>
      <section class="block doc-block">
        <div class="label label-row"><span>已入库文档 ({{ docs.length }})</span><span v-if="totalElements > 0" class="total-hint">共 {{ totalElements }} 篇</span><button class="btn-xs" :disabled="docsLoading" @click="doRefreshDocs">{{ docsLoading ? '刷新中' : '刷新' }}</button></div>
        <div class="doclist">
          <div v-for="d in docs" :key="api.docId(d)" class="drow" :class="{ active: selectedDoc && api.docId(selectedDoc) === api.docId(d) }" role="button" tabindex="0" @click="selectDoc(d)" @keydown.enter="selectDoc(d)" @keydown.space.prevent="selectDoc(d)">
            <span class="dname">{{ api.docTitle(d) }}</span><span class="tag">{{ api.docFormat(d) }}</span>
            <button class="btn-del" :disabled="deleting === api.docId(d)" @click.stop="deleteDoc(d)" :title="'删除 ' + api.docTitle(d)">{{ deleting === api.docId(d) ? '...' : 'X' }}</button>
          </div>
          <div v-if="!docs.length" class="none">暂无文档，先上传一个 PDF 试试</div>
        </div>
      </section>
    </aside>
    <main class="main">
      <div class="tab-bar">
        <button class="tab-btn" :class="{ on: activeTab === 'corpus' }" @click="activeTab = 'corpus'"><svg width="14" height="14" viewBox="0 0 14 14" fill="none"><rect x="1.5" y="2.5" width="11" height="9" rx="1.5" stroke="currentColor" stroke-width="1.2"/><line x1="1.5" y1="5.5" x2="12.5" y2="5.5" stroke="currentColor" stroke-width="1.2"/></svg>语料总览</button>
        <button class="tab-btn" :class="{ on: activeTab === 'chunkPreview' }" @click="activeTab = 'chunkPreview'"><svg width="14" height="14" viewBox="0 0 14 14" fill="none"><rect x="1.5" y="1.5" width="11" height="4" rx="1" stroke="currentColor" stroke-width="1.2"/><rect x="3.5" y="8.5" width="9" height="4" rx="1" stroke="currentColor" stroke-width="1.2"/><line x1="3" y1="5.5" x2="3" y2="10.5" stroke="currentColor" stroke-width="1.2"/></svg>切块预览</button>
        <button class="tab-btn" :class="{ on: activeTab === 'retrievalTest' }" @click="activeTab = 'retrievalTest'"><svg width="14" height="14" viewBox="0 0 14 14" fill="none"><circle cx="6" cy="6" r="4" stroke="currentColor" stroke-width="1.2"/><line x1="9" y1="9" x2="12.5" y2="12.5" stroke="currentColor" stroke-width="1.2" stroke-linecap="round"/></svg>召回测试</button>
      </div>
      <CorpusTab v-if="activeTab === 'corpus'" :selected-doc="selectedDoc" :doc-detail="docDetail" :detail-loading="detailLoading" :detail-error="detailError" :show-chunk-tree="showChunkTree" :chunk-tree-doc-id="chunkTreeDocId" :chunk-tree-resp="chunkTreeResp" :chunk-tree-loading="chunkTreeLoading" :rendered-html="renderedHtml" :pdf-blob-url="pdfBlobUrl" :parsed-markdown="parsedMarkdown" :uploading="uploading" :upload-error="uploadError" :directory="directory" :selected-upload="selectedUpload" :selected-quality="selectedQuality" :selected-quality-report="selectedQualityReport" @close="selectedDoc = null" @refresh="selectDoc(selectedDoc!)" @toggle-view="showChunkTree = !showChunkTree" @update:chunk-tree-doc-id="chunkTreeDocId = $event" @fetch-chunk-tree="doFetchChunkTree" @toggle-collapse="toggleCollapse" />
      <ChunkPreviewTab v-if="activeTab === 'chunkPreview'" :selected-doc="selectedDoc" :doc-chunks="docChunks" :doc-chunks-loading="docChunksLoading" :test-resp="testResp" :locate-seq="locateChunkSeq" @back="activeTab = 'retrievalTest'" />
      <RetrievalTestTab v-if="activeTab === 'retrievalTest'" :test-query="testQuery" :test-mode="testMode" :test-top-k="testTopK" :test-resp="testResp" :test-loading="testLoading" :test-error="testError" :retrieval-scope="retrievalScope" :selected-doc="selectedDoc" :doc-chunks="docChunks" :doc-chunks-loading="docChunksLoading" @update:test-query="testQuery = $event" @update:test-mode="onTestModeChange" @update:test-top-k="testTopK = $event" @update:retrieval-scope="onScopeChange" @fetch="doFetchRetrieveTest" @locate="onLocateChunk" />
      <ReplayTab v-if="activeTab === 'replay'" :retrieve-query="retrieveQuery" :retrieve-top-k="retrieveTopK" :retrieve-resp="retrieveResp" :retrieve-loading="retrieveLoading" :retrieve-error="retrieveError" :trace="trace" :trace-rows="traceRows" :filter-text="filterText" :rerank-status-class="rerankStatusClass" :s2b-status-class="s2bStatusClass" :s2b-status-text="s2bStatusText" :rerank-status-text="rerankStatusText" @update:retrieve-query="retrieveQuery = $event" @update:retrieve-top-k="retrieveTopK = $event" @fetch="doRetrieveDebug" @demo-query="demoQuery" />
      <AblationTab v-if="activeTab === 'ablation'" :ablation-data="ablationData" :ablation-loading="ablationLoading" :is-real-bge="isRealBge" :lexical-only-recall="lexicalOnlyRecall" @refresh="doFetchAblationData" />
    </main>
    <aside class="inspector">
      <section class="block">
        <div class="label">当前文档入库门禁</div>
        <template v-if="selectedDoc">
          <div class="score-line"><span>门禁状态</span><b class="status-text">{{ api.gateStatusText(selectedQualityReport) }}</b></div>
          <div class="metric-note">单文档入库检查，不代表 OmniDocBench / golden benchmark 验收已通过</div>
          <div class="gate-line" :class="selectedQualityReport?.gate?.indexable ? 'parser-ok' : 'parser-err'">{{ api.gateText(selectedQualityReport?.gate) }}<span v-if="selectedQualityReport?.gate?.reason"> · {{ selectedQualityReport.gate.reason }}</span></div>
          <div class="metric-grid"><div><span>页数</span><b>{{ selectedQualityReport?.summary?.pageCount ?? '--' }}</b></div><div><span>块数</span><b>{{ selectedQualityReport?.summary?.blockCount ?? docDetail?.chunkCount ?? '--' }}</b></div><div><span>通过块</span><b>{{ selectedQualityReport?.summary?.acceptedBlockCount ?? '--' }}</b></div><div><span>需复核块</span><b>{{ selectedQualityReport?.summary?.degradedBlockCount ?? '--' }}</b></div><div><span>拒绝块</span><b>{{ selectedQualityReport?.summary?.rejectedBlockCount ?? '--' }}</b></div><div><span>问题数</span><b>{{ selectedQualityReport?.issues?.length ?? '--' }}</b></div><div><span>表格</span><b>{{ selectedQualityReport?.summary?.tableCount ?? '--' }}</b></div><div><span>图片</span><b>{{ selectedQualityReport?.summary?.imageCount ?? '--' }}</b></div></div>
          <div v-if="selectedQualityReport?.parserName" class="parser-line parser-ok">解析引擎: {{ selectedQualityReport.parserName }} · {{ selectedQualityReport.status ?? '--' }}</div>
          <div v-if="selectedUpload" class="metric-grid ingest-grid"><div><span>入库 chunks</span><b>{{ selectedUpload.chunks ?? '--' }}</b></div><div><span>embedded</span><b>{{ selectedUpload.embedded ?? '--' }}</b></div><div><span>嵌入率</span><b>{{ api.percent(selectedQuality?.embeddingRatio) }}</b></div><div><span>解析字符</span><b>{{ selectedUpload.parsedChars ?? '--' }}</b></div></div>
          <div v-if="selectedQuality?.warnings?.length || selectedUpload?.failures?.length" class="warning-list"><div v-for="w in selectedQuality?.warnings ?? []" :key="w">{{ w }}</div><div v-for="f in selectedUpload?.failures ?? []" :key="f">{{ f }}</div></div>
          <div v-if="selectedQualityReport?.issues?.length" class="issue-list"><div v-for="issue in selectedQualityReport.issues" :key="issue.code + '-' + issue.page" :class="api.issueTone(issue)">{{ issue.severity ?? 'info' }} · {{ issue.code ?? '--' }} · p{{ issue.page ?? '-' }} · {{ issue.message ?? '--' }}</div></div>
        </template>
        <div v-else class="none left">选择文档后显示入库门禁分、Gate、块级指标和问题列表</div>
      </section>
      <section class="block">
        <div class="label label-row"><span>Golden Benchmark 验收</span><button class="btn-xs" :disabled="benchmarkLoading" @click="doFetchBenchmark">{{ benchmarkLoading ? '加载中' : '刷新' }}</button></div>
        <template v-if="benchmark">
          <div v-if="benchmark._reason" class="none left">{{ benchmark._reason }}</div>
          <template v-else>
            <div class="score-line"><span>解析方案</span><b>{{ benchmark.parserName ?? '--' }}{{ benchmark.parserVersion ? ' v' + benchmark.parserVersion : '' }}</b></div>
            <div class="gate-line" :class="benchmark.overallGate === 'PASS' ? 'parser-ok' : 'parser-err'">overallGate: {{ benchmark.overallGate ?? 'N/A' }}<span v-if="benchmark.totalDocs > 0"> · {{ benchmark.passedDocs }}/{{ benchmark.totalDocs }} 文档通过</span></div>
            <div v-if="benchmark.metrics" class="bench-metrics">
              <div v-for="(m, key) in benchmark.metrics" :key="key" class="bench-row" :class="m.passed ? 'bench-pass' : 'bench-fail'">
                <span class="bench-name">{{ key }}</span><span class="bench-bar"><span class="bench-fill" :style="{ width: (m.value / m.threshold) * 100 + '%' }" /></span><span class="bench-val">{{ (m.value * 100).toFixed(1) }}%</span><span class="bench-target">目标 {{ (m.threshold * 100).toFixed(0) }}%</span><span class="bench-badge">{{ m.passed ? 'PASS' : 'FAIL' }}</span>
              </div>
            </div>
            <div v-if="benchmark.failingDocs?.length" class="warning-list"><div v-for="doc in benchmark.failingDocs" :key="doc">{{ doc }}</div></div>
          </template>
        </template>
        <div v-else class="none left">加载 benchmark 数据...</div>
      </section>
      <section class="block"><div class="label">格式对比</div><div v-if="formatStats.length" class="format-list"><div v-for="item in formatStats" :key="item.format" class="format-row"><span class="tag">{{ item.format }}</span><span>{{ item.count }} 份</span><span>{{ item.chunks }} chunks</span></div></div><div v-else class="none left">暂无统计</div></section>
      <section class="block">
        <div class="label">上传记录</div>
        <div class="history-list"><div v-for="item in uploadHistory" :key="item.at + item.docId" class="history-row"><div class="history-name">{{ item.name }}</div><div class="history-meta">{{ item.at }} · {{ item.format ?? '?' }} · {{ api.formatBytes(item.size) }} · {{ item.chunks ?? '--' }} chunks</div></div><div v-if="!uploadHistory.length" class="none left">还没有上传记录</div></div>
      </section>
      <section class="block log-block">
        <div class="label label-row"><span>前端日志</span><button class="btn-xs" @click="frontendLogs = []">清空</button></div>
        <div class="log-box"><div v-for="(line, i) in frontendLogs.slice(-40)" :key="'f' + i" class="log-line" :class="api.logTone(line)">{{ line }}</div><div v-if="!frontendLogs.length" class="none">--</div></div>
      </section>
      <section class="block log-block">
        <div class="label label-row"><span>后端日志</span><button class="btn-xs" @click="doFetchBackendLogs">刷新</button></div>
        <div class="log-box"><div v-for="(line, i) in visibleBackendLogs" :key="'b' + i" class="log-line" :class="api.logTone(line)">{{ line }}</div><div v-if="!visibleBackendLogs.length" class="none">接口无日志或不可用</div></div>
      </section>
    </aside>
  </div>
</div>
</template>

<style>
* { box-sizing: border-box; margin: 0; padding: 0; }
body { background: #0a0a0f; color: #d4d4d8; font: 13px -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; overflow: hidden; }
button, input { font: inherit; }
::-webkit-scrollbar { width: 6px; height: 6px; }
::-webkit-scrollbar-track { background: transparent; }
::-webkit-scrollbar-thumb { background: #2a2a31; border-radius: 3px; }
.shell { display: flex; flex-direction: column; height: 100vh; min-width: 1100px; background: #0a0a0f; }
.side, .inspector { display: flex; flex-direction: column; gap: 10px; min-height: 0; overflow-y: auto; padding: 14px 12px; background: #0b0b11; }
.side { border-right: 1px solid #1c1c21; }
.inspector { border-left: 1px solid #1c1c21; }
.main { display: flex; flex-direction: column; min-width: 0; min-height: 0; overflow: hidden; }
.brand { display: flex; align-items: center; gap: 10px; padding: 2px 4px 12px; border-bottom: 1px solid #1c1c21; }
.brand-mark { width: 10px; height: 10px; border-radius: 50%; flex: 0 0 auto; }
.brand-mark.on { background: #22c55e; box-shadow: 0 0 8px rgba(34, 197, 94, .8); }
.brand-mark.off { background: #ef4444; box-shadow: 0 0 8px rgba(239, 68, 68, .8); }
.title { font-size: 15px; font-weight: 700; color: #f4f4f5; }
.sub { max-width: 260px; margin-top: 3px; overflow: hidden; color: #71717a; font-family: "JetBrains Mono", "Fira Code", monospace; font-size: 11px; text-overflow: ellipsis; white-space: nowrap; }
.block { flex-shrink: 0; padding: 12px; border: 1px solid #1c1c21; border-radius: 8px; background: #111117; }
.doc-block { flex: 1; min-height: 260px; display: flex; flex-direction: column; }
.label { margin-bottom: 8px; color: #71717a; font-size: 11px; font-weight: 700; letter-spacing: .08em; text-transform: uppercase; }
.label-row { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.kv { display: flex; justify-content: space-between; padding: 4px 0; font-size: 12px; }
.kv span { color: #a1a1aa; }
.ok { color: #86efac; }
.bad { color: #fca5a5; }
.drop { display: flex; align-items: center; justify-content: center; min-height: 82px; padding: 14px; border: 2px dashed #2a2a31; border-radius: 8px; color: #a1a1aa; cursor: pointer; text-align: center; transition: border-color .15s; }
.drop:hover { border-color: #2563eb; color: #bfdbfe; background: rgba(37, 99, 235, .08); }
.drop input { display: none; }
.drop.busy { border-color: #eab308; color: #fde68a; background: rgba(234, 179, 8, .08); cursor: wait; }
.upload-note { margin-top: 8px; color: #71717a; font-size: 11px; }
.err-msg { margin-top: 8px; padding: 8px 10px; border-radius: 5px; background: #450a0a; color: #fca5a5; font-size: 12px; word-break: break-word; }
.doclist { flex: 1; min-height: 0; overflow-y: auto; }
.drow { display: grid; grid-template-columns: minmax(0, 1fr) auto auto; align-items: center; gap: 6px; width: 100%; margin-bottom: 2px; padding: 8px 8px; border: 0; border-radius: 5px; background: transparent; color: #e4e4e7; cursor: pointer; text-align: left; }
.drow:hover { background: #181825; }
.drow.active { background: #102033; box-shadow: inset 3px 0 #2563eb; }
.dname { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.btn-del { flex: 0 0 auto; width: 22px; height: 22px; border: 0; border-radius: 4px; background: transparent; color: #52525b; cursor: pointer; font-size: 11px; font-weight: 700; display: flex; align-items: center; justify-content: center; padding: 0; }
.btn-del:hover:not(:disabled) { background: #450a0a; color: #fca5a5; }
.btn-del:disabled { opacity: .3; cursor: not-allowed; }
.tag { flex: 0 0 auto; padding: 2px 7px; border-radius: 4px; background: #202029; color: #a1a1aa; font-size: 10px; line-height: 1.4; }
.none { color: #52525b; font-size: 12px; padding: 12px; text-align: center; }
.total-hint { color: #a1a1aa; font-size: 11px; margin-left: 4px; }
.none.left { padding: 2px 0; text-align: left; line-height: 1.5; }
.btn-xs { padding: 3px 9px; border: 1px solid #2a2a31; border-radius: 4px; background: #181820; color: #a1a1aa; cursor: pointer; font-size: 11px; }
.btn-xs:hover:not(:disabled) { background: #242431; color: #e4e4e7; }
.btn-xs:disabled { opacity: .45; cursor: not-allowed; }
.tab-bar { display: flex; gap: 0; flex-shrink: 0; border-bottom: 1px solid #1c1c21; background: #0b0b11; }
.tab-btn { display: flex; align-items: center; gap: 6px; padding: 10px 16px; border: 0; border-bottom: 2px solid transparent; background: transparent; color: #71717a; cursor: pointer; font-size: 12px; font-weight: 600; }
.tab-btn:hover { color: #d4d4d8; }
.tab-btn.on { color: #f4f4f5; border-bottom-color: #2563eb; }
.status-bar { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-shrink: 0; padding: 7px 14px; border-bottom: 1px solid #1c1c21; background: #0b0b11; z-index: 10; }
.sb-left, .sb-right { display: flex; align-items: center; gap: 8px; min-width: 0; }
.sb-title { color: #f4f4f5; font-size: 13px; font-weight: 700; }
.sb-sep { width: 1px; height: 16px; background: #1c1c21; flex: 0 0 auto; }
.sb-chip { display: inline-flex; align-items: center; gap: 4px; padding: 2px 8px; border: 1px solid #1c1c21; border-radius: 4px; color: #a1a1aa; font-size: 10px; font-weight: 600; white-space: nowrap; }
.sb-chip svg { flex: 0 0 auto; }
.sb-chip.ok { color: #86efac; border-color: rgba(34, 197, 94, .25); }
.sb-chip.bad { color: #fca5a5; border-color: rgba(239, 68, 68, .25); }
.app-body { display: grid; grid-template-columns: 320px minmax(0, 1fr) 360px; flex: 1; min-height: 0; }
.score-line { display: flex; justify-content: space-between; align-items: baseline; margin-bottom: 10px; }
.score-line span { color: #a1a1aa; }
.score-line b { color: #d4d4d8; font-size: 16px; }
.score-line .status-text { color: #fbbf24; }
.metric-note { margin: -4px 0 10px; color: #71717a; font-size: 11px; line-height: 1.45; }
.gate-line { margin-bottom: 10px; padding: 7px 9px; border-radius: 6px; font-size: 12px; font-weight: 700; }
.parser-ok { color: #059669; background: rgba(5, 150, 105, .08); }
.parser-err { color: #fca5a5; background: rgba(239, 68, 68, .08); }
.metric-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.ingest-grid { margin-top: 10px; }
.metric-grid div { min-width: 0; padding: 8px; border-radius: 6px; background: #0b0b11; }
.metric-grid span, .history-meta { display: block; color: #71717a; font-size: 11px; }
.metric-grid b { display: block; margin-top: 3px; color: #e4e4e7; font-size: 13px; }
.warning-list { margin-top: 10px; display: flex; flex-direction: column; gap: 5px; color: #fde68a; font-size: 12px; line-height: 1.4; }
.issue-list { margin-top: 10px; display: flex; flex-direction: column; gap: 5px; max-height: 180px; overflow-y: auto; font-size: 11px; line-height: 1.45; }
.issue-list div { padding: 6px 7px; border-radius: 5px; background: #0b0b11; color: #a1a1aa; }
.issue-list .issue-warn { color: #fde68a; }
.issue-list .issue-error { color: #fca5a5; }
.issue-list .issue-info { color: #93c5fd; }
.parser-line { margin-top: 10px; padding: 6px 10px; border-radius: 6px; font-size: 11px; font-weight: 600; }
.parser-desc { margin: 4px 0 8px; color: #71717a; font-size: 11px; line-height: 1.45; }
.engine-list { display: flex; flex-direction: column; gap: 4px; }
.engine-row { display: flex; justify-content: space-between; gap: 8px; color: #a1a1aa; font-size: 11px; }
.engine-row span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.format-list, .history-list { display: flex; flex-direction: column; gap: 6px; }
.format-row { display: grid; grid-template-columns: 70px 1fr 1fr; align-items: center; gap: 8px; color: #c4c4cc; font-size: 12px; }
.history-row { padding-bottom: 7px; border-bottom: 1px solid #1c1c21; }
.history-name { overflow: hidden; color: #e4e4e7; text-overflow: ellipsis; white-space: nowrap; }
.log-block { min-height: 150px; }
.log-box { max-height: 180px; overflow-y: auto; padding: 7px 8px; border-radius: 5px; background: #09090e; }
.log-line { color: #8b8b96; font-family: "JetBrains Mono", "Fira Code", monospace; font-size: 10px; line-height: 1.55; white-space: pre-wrap; word-break: break-all; }
.log-line.log-upload { color: #94a3b8; }
.log-line.log-page { color: #c4b5fd; }
.log-line.log-text { color: #67e8f9; }
.log-line.log-table { color: #fdba74; }
.log-line.log-image { color: #86efac; }
.log-line.log-ok { color: #86efac; }
.log-line.log-error { color: #fca5a5; }
.bench-metrics { display: flex; flex-direction: column; gap: 6px; margin-top: 8px; }
.bench-row { display: grid; grid-template-columns: 110px minmax(0, 1fr) 50px 60px 40px; align-items: center; gap: 6px; padding: 6px 8px; border-radius: 5px; background: #0b0b11; font-size: 11px; }
.bench-pass { border-left: 2px solid #22c55e; }
.bench-fail { border-left: 2px solid #ef4444; }
.bench-name { color: #d4d4d8; font-family: "JetBrains Mono", monospace; font-size: 10px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.bench-bar { min-width: 40px; height: 6px; border-radius: 3px; background: #1c1c21; overflow: hidden; }
.bench-fill { display: block; height: 100%; border-radius: 3px; background: #6366f1; }
.bench-row.bench-fail .bench-fill { background: #ef4444; }
.bench-val { color: #e4e4e7; font-family: "JetBrains Mono", monospace; font-size: 10px; text-align: right; }
.bench-target { color: #71717a; font-size: 10px; }
.bench-badge { padding: 1px 5px; border-radius: 3px; font-size: 9px; font-weight: 700; text-align: center; }
.bench-pass .bench-badge { color: #22c55e; background: rgba(34, 197, 94, .12); }
.bench-fail .bench-badge { color: #ef4444; background: rgba(239, 68, 68, .12); }
.md-chunk { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; font-size: 12px; line-height: 1.7; color: #d4d4d8; word-break: break-word; }
.md-chunk h1 { font-size: 16px; font-weight: 700; color: #f4f4f5; margin: 12px 0 6px; }
.md-chunk h2 { font-size: 14px; font-weight: 700; color: #e4e4e7; margin: 10px 0 5px; }
.md-chunk h3 { font-size: 13px; font-weight: 600; color: #d4d4d8; margin: 8px 0 4px; }
.md-chunk p { margin: 4px 0; }
.md-chunk strong { color: #f4f4f5; }
.md-chunk ul, .md-chunk ol { margin: 4px 0; padding-left: 20px; }
.md-chunk li { margin: 2px 0; }
.md-chunk blockquote { margin: 6px 0; padding: 4px 12px; border-left: 3px solid #2563eb; background: rgba(37, 99, 235, .06); color: #a1a1aa; }
.md-chunk pre { margin: 6px 0; padding: 8px 10px; border-radius: 5px; background: #0b0b11; color: #a1a1aa; font-family: "JetBrains Mono", "Fira Code", monospace; font-size: 11px; line-height: 1.5; overflow-x: auto; white-space: pre-wrap; word-break: break-word; }
.md-chunk code { font-family: "JetBrains Mono", "Fira Code", monospace; font-size: 11px; background: #181825; padding: 1px 4px; border-radius: 3px; }
.md-chunk pre code { background: transparent; padding: 0; }
.md-chunk table { display: block; overflow-x: auto; max-width: 100%; border-collapse: collapse; margin: 6px 0; }
.md-chunk table th, .md-chunk table td { padding: 4px 8px; border: 1px solid #2a2a31; font-size: 11px; }
.md-chunk table th { background: #181825; color: #e4e4e7; font-weight: 700; }
.md-chunk table td { color: #d4d4d8; }
.md-chunk img { max-width: 100%; border-radius: 4px; border: 1px solid #1c1c21; margin: 6px 0; }
.md-chunk a { color: #60a5fa; text-decoration: underline; }
.md-rendered { width: 100%; height: 100%; overflow: auto; padding: 16px 20px; background: #09090e; color: #d4d4d8; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; font-size: 13px; line-height: 1.8; word-break: break-word; }
.md-rendered h1 { font-size: 20px; font-weight: 700; color: #f4f4f5; margin: 18px 0 10px; }
.md-rendered h2 { font-size: 17px; font-weight: 700; color: #e4e4e7; margin: 14px 0 8px; }
.md-rendered h3 { font-size: 15px; font-weight: 600; color: #d4d4d8; margin: 12px 0 6px; }
.md-rendered p { margin: 6px 0; }
.md-rendered strong { color: #f4f4f5; }
.md-rendered blockquote { margin: 8px 0; padding: 6px 14px; border-left: 3px solid #2563eb; background: rgba(37, 99, 235, .06); color: #a1a1aa; }
.md-rendered img { max-width: 100%; border-radius: 6px; border: 1px solid #1c1c21; margin: 10px 0; }
.md-rendered a { color: #60a5fa; text-decoration: underline; }
mark.hl { background: rgba(234,179,8,.25); color: #fde68a; padding: 0 2px; border-radius: 2px; font-weight: 600; }
</style>
