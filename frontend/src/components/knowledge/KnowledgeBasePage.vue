<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import { Z } from '@/constants/zIndex'
import { C } from '@/theme/colors'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useKnowledgeList } from '@/composables/useKnowledgeList'
import { useKnowledgeHealth } from '@/composables/useKnowledgeHealth'
import { deleteKnowledge, retrieveTest, getKnowledgeConfig, saveKnowledgeConfig, pingKnowledge, getDocumentDetail, getParserStatus } from '@/api/knowledgeApi'
import type { KnowledgePingResult, ParserStatus } from '@/api/knowledgeApi'
import {
  formatRelativeTime, ALL_COLLECTIONS, formatScore, RETRIEVE_MODES,
} from '@/components/knowledge/knowledgeMeta'
import type { RetrieveMode, KnowledgeRetrieveHit, KnowledgeDocView, DocumentDetailResponse } from '@/types/knowledge'
import {
  Search, Trash2, FlaskConical, FileText, Settings,
  AlertTriangle, RotateCw, CheckCircle2, X,
  Activity, Package, Cpu, Eye, EyeOff, Save, Zap, ChevronDown,
  Plus, Loader2, Library, BookOpen, ScanText, ServerCog,
} from 'lucide-vue-next'
import KnowledgeUploadModal from './KnowledgeUploadModal.vue'

type KnowledgeTab = 'docs' | 'retrieval' | 'settings'
type DrawerMode = 'detail' | null

const tabs: { key: KnowledgeTab; label: string; icon: any }[] = [
  { key: 'docs', label: '文档', icon: FileText },
  { key: 'retrieval', label: '召回测试', icon: FlaskConical },
  { key: 'settings', label: '设置', icon: Settings },
]

const {
  items, summary, loading, loadError, keyword, collectionFilter, page, pageSize, totalElements,
  load, setKeyword, setCollectionFilter, setPage, setPageSize,
} = useKnowledgeList()

const { health, healthLoading, healthError, fetchHealth } = useKnowledgeHealth()

// ── 解析引擎状态 ──
interface ParserEngineInfo {
  name: string; version: string; available: boolean; mimeTypes: string[]
  serverUrl?: string; model?: string; dpi?: number; healthCheck?: { ok: boolean; latencyMs: number; error?: string }
}
const parserEngines = ref<ParserEngineInfo[]>([])
const parserStatusLoading = ref(false)
async function fetchParserStatus() {
  parserStatusLoading.value = true
  try {
    const res = await fetch('/api/knowledge/parser-status', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: '{}' })
    const json = await res.json()
    if (json.success) parserEngines.value = (json.data?.engines || []) as ParserEngineInfo[]
  } catch { /* ignore */ } finally { parserStatusLoading.value = false }
}
const primaryParser = computed(() => parserEngines.value.find(e => e.available) || parserEngines.value[0] || null)

const activeTab = ref<KnowledgeTab>('docs')
const deleting = ref<string | null>(null)
const searchPending = ref(false)

const drawerMode = ref<DrawerMode>(null)
const selectedDoc = ref<KnowledgeDocView | null>(null)
const docDetail = ref<DocumentDetailResponse | null>(null)
const detailLoading = ref(false)
const showUploadModal = ref(false)

// ── 知识库选择器 ──
const activeCollection = ref('default')
const newCollectionName = ref('')
const showNewCollectionInput = ref(false)

function switchCollection(name: string) {
  activeCollection.value = name
  setCollectionFilter(name === ALL_COLLECTIONS ? '' : name)
}

function confirmNewCollection() {
  const n = newCollectionName.value.trim()
  if (!n) { showNewCollectionInput.value = false; return }
  activeCollection.value = n
  setCollectionFilter(n)
  newCollectionName.value = ''
  showNewCollectionInput.value = false
}

function cancelNewCollection() {
  newCollectionName.value = ''
  showNewCollectionInput.value = false
}

// ── 召回测试 ──
const retrievalQuery = ref('')
const retrievalTopK = ref(5)
const retrievalMinScore = ref(0.3)
const retrievalMode = ref<RetrieveMode>('HYBRID')
const searching = ref(false)
const results = ref<KnowledgeRetrieveHit[]>([])
const searched = ref(false)
const retrievalError = ref('')
const retrievalLatency = ref(0)

// ── 设置 ──
const configLoading = ref(false)
const configSaving = ref(false)
const configSaveSuccess = ref(false)
const showApiKey = ref({ embedding: false, rerank: false })

const expandedCards = ref<Record<string, boolean>>({ embedding: true, rerank: false, search: false, chunk: false })
type CfgCardKey = keyof typeof expandedCards.value
function toggleCard(key: CfgCardKey) { expandedCards.value[key] = !expandedCards.value[key] }
function allExpanded() { return Object.values(expandedCards.value).every(Boolean) }
function toggleAll() {
  const next = !allExpanded()
  for (const k of Object.keys(expandedCards.value)) expandedCards.value[k as CfgCardKey] = next
}

type PingState = { loading: boolean; ok: boolean | null; latencyMs: number; error: string; model: string }
const cardPing = ref<Record<string, PingState>>({})
function getPing(key: string): PingState {
  if (!cardPing.value[key]) cardPing.value[key] = { loading: false, ok: null, latencyMs: -1, error: '', model: '' }
  return cardPing.value[key]
}
async function doCardPing(key: 'embedding' | 'rerank') {
  const s = getPing(key)
  s.loading = true; s.ok = null; s.error = ''; s.latencyMs = -1; s.model = ''
  const t0 = performance.now()
  const ctrl = new AbortController(); const timeout = setTimeout(() => ctrl.abort(), 8000)
  try {
    const rp = { ...cfg.value.rerank, apiKey: cfg.value.rerank.apiKey || cfg.value.embedding.apiKey }
    const p = key === 'embedding' ? { target: 'embedding', embedding: cfg.value.embedding } : { target: 'rerank', rerank: rp }
    const r: KnowledgePingResult = await pingKnowledge(p, ctrl.signal)
    s.latencyMs = r.latencyMs >= 0 ? r.latencyMs : Math.round(performance.now() - t0)
    s.ok = r.ok === true; s.model = r.model || ''
    if (!s.ok) s.error = r.error || '连接失败'
  } catch (e: unknown) {
    s.latencyMs = Math.round(performance.now() - t0); s.ok = false
    s.error = (e instanceof DOMException && e.name === 'AbortError') ? '连接超时（>8s）' : (e instanceof Error ? e.message : '连接失败')
  } finally { clearTimeout(timeout); s.loading = false }
}

function pingBadgeStyle(s: PingState) {
  if (s.loading) return { color: C.textMute, background: C.panelAlt, border: `1px solid ${C.border}` }
  if (s.ok === true) return { color: C.accentStrong, background: C.accentSoft, border: `1px solid ${C.accentStrong}30` }
  if (s.ok === false) return { color: C.danger, background: C.dangerSoft, border: `1px solid ${C.danger}30` }
  return { color: C.textMute, background: C.panelAlt, border: `1px solid ${C.border}` }
}
function pingBadgeText(key: 'embedding' | 'rerank') {
  const s = getPing(key); const fb = key === 'embedding' ? cfg.value.embedding.model : cfg.value.rerank.provider
  if (s.loading) return '测试中…'
  if (s.ok === true) return `${s.model || fb} · 可用 · ${s.latencyMs}ms`
  if (s.ok === false) return `${s.model || fb} · 不可用`
  return fb || '未配置模型'
}

const cfg = ref({
  embedding: { provider: 'bge', model: 'bge-m3', baseUrl: 'https://api.siliconflow.cn/v1', apiKey: '', dimension: 1024, batchSize: 32 },
  rerank: { enabled: false, provider: 'bge-reranker', baseUrl: 'https://api.siliconflow.cn', apiKey: '', topN: 5 },
  search: { defaultMode: 'hybrid', topK: 8, minScore: 0.5, vectorWeight: 0.7, bm25Weight: 0.3, mergeMode: 'rrf' },
  chunk: { sizeTokens: 500, overlapTokens: 80, contextualEnabled: true },
})

const collections = computed(() => {
  const set = new Set<string>(['default'])
  summary.value?.collections?.forEach(c => { if (c) set.add(c) })
  items.value.forEach(d => { if (d.collection) set.add(d.collection) })
  // 新建但无文档的知识库也显示在下拉中
  if (activeCollection.value && activeCollection.value !== 'default') set.add(activeCollection.value)
  return Array.from(set).sort()
})

function resolveDirectory(): string | null {
  const { resolveDirectory: rd } = useKnowledgeList()
  return rd()
}

function renderMarkdown(text: string): string {
  if (!text) return '<em style="opacity:.5">暂无内容</em>'
  try { return DOMPurify.sanitize(marked.parse(text) as string) } catch { return DOMPurify.sanitize(text) }
}

function clampTopK(v: number) { return Number.isFinite(v) ? Math.min(50, Math.max(1, Math.round(v))) : 5 }
function clampMinScore(v: number) { return Number.isFinite(v) ? Math.min(1, Math.max(0, Number(v.toFixed(2)))) : 0.1 }
function scoreColor(s: number) { return s > 0.8 ? C.accentStrong : s > 0.5 ? C.accent : s > 0.3 ? C.amber : C.textMute }
function scoreBarW(s: number) { return Math.min(100, Math.max(0, s * 100)) + '%' }

function openUpload() { showUploadModal.value = true }
async function openDetail(doc: KnowledgeDocView) {
  selectedDoc.value = doc; drawerMode.value = 'detail'; docDetail.value = null; detailLoading.value = true
  const dir = resolveDirectory()
  if (!dir) { detailLoading.value = false; return }
  try {
    docDetail.value = await getDocumentDetail(doc.docId, dir)
  } catch { /* ignore */ }
  finally { detailLoading.value = false }
}
function closeDrawer() { drawerMode.value = null }
function onUploadDone() { load() }

async function handleDelete(doc: KnowledgeDocView) {
  const dir = resolveDirectory()
  if (!dir) return
  try {
    await ElMessageBox.confirm(`确定删除「${doc.title}」及其全部片段吗？此操作不可恢复。`, '确认删除',
      { confirmButtonText: '删除', cancelButtonText: '取消', type: 'warning' })
    deleting.value = doc.docId
    await deleteKnowledge(doc.docId, dir)
    ElMessage.success('已删除')
    if (selectedDoc.value?.docId === doc.docId) drawerMode.value = null
    await load()
  } catch (e: any) {
    if (e !== 'cancel') ElMessage.error('删除失败: ' + (e.message || '未知'))
  } finally { deleting.value = null }
}

async function doRetrievalSearch() {
  const dir = resolveDirectory()
  if (!dir || !retrievalQuery.value.trim()) return
  retrievalTopK.value = clampTopK(retrievalTopK.value)
  retrievalMinScore.value = clampMinScore(retrievalMinScore.value)
  searching.value = true; retrievalError.value = ''; searched.value = true; results.value = []
  const t0 = performance.now()
  try {
    results.value = await retrieveTest({
      directory: dir, query: retrievalQuery.value,
      collection: activeCollection.value === 'default' ? undefined : activeCollection.value,
      topK: retrievalTopK.value, minScore: retrievalMinScore.value, mode: retrievalMode.value,
    })
    retrievalLatency.value = Math.round(performance.now() - t0)
  } catch (e: any) {
    retrievalError.value = e.message || '检索失败'
  } finally { searching.value = false }
}

watch(() => activeTab.value, (tab) => {
  if (tab === 'docs') load()
  if (tab === 'settings') { loadConfig(); fetchParserStatus() }
})

async function loadConfig() {
  configLoading.value = true
  try {
    const data = await getKnowledgeConfig()
    if (data.embedding && typeof data.embedding === 'object') Object.assign(cfg.value.embedding, data.embedding)
    if (data.rerank && typeof data.rerank === 'object') Object.assign(cfg.value.rerank, data.rerank)
    if (data.search && typeof data.search === 'object') Object.assign(cfg.value.search, data.search)
    if (data.chunk && typeof data.chunk === 'object') Object.assign(cfg.value.chunk, data.chunk)
  } catch (e: any) { ElMessage.error('加载配置失败: ' + (e.message || '未知')) }
  finally { configLoading.value = false }
}

async function doSaveConfig() {
  configSaving.value = true
  try {
    await saveKnowledgeConfig(cfg.value as unknown as Record<string, unknown>)
    configSaveSuccess.value = true
    ElMessage.success('已保存（临时覆盖，重启后恢复默认值）')
    setTimeout(() => { configSaveSuccess.value = false }, 2000)
  } catch (e: any) { ElMessage.error('保存失败: ' + (e.message || '未知')) }
  finally { configSaving.value = false }
}

let keywordTimer: ReturnType<typeof setTimeout> | null = null
function onKeywordInput(e: Event) {
  const v = (e.target as HTMLInputElement).value
  if (keywordTimer) clearTimeout(keywordTimer)
  searchPending.value = true
  setKeyword(v)
  keywordTimer = setTimeout(() => { searchPending.value = false }, 350)
}
</script>

<template>
  <div class="page-root">
    <!-- Header -->
    <div class="page-header">
      <div class="header-left">
        <Library :size="20" :style="{ color: C.accent }" />
        <h2 class="page-title">知识库管理</h2>
        <span v-if="summary" class="chip chip-accent">{{ summary.totalDocCount }} 文档</span>
        <span v-if="summary" class="chip chip-muted">{{ summary.totalChunkCount }} 片段</span>
        <!-- 解析引擎徽章 -->
        <span v-if="primaryParser" class="parser-status-badge" :class="primaryParser.available ? 'parser-status-ok' : 'parser-status-err'" :title="primaryParser.available ? primaryParser.name + ' 运行中' : primaryParser.name + ' 不可用'">
          <ScanText :size="11" />
          {{ primaryParser.name }}
          <span class="parser-status-dot" :class="primaryParser.available ? 'dot-ok' : 'dot-err'" />
        </span>
      </div>
      <div class="header-actions">
        <button class="btn btn-secondary" @click="load"><RotateCw :size="14" /> 刷新</button>
        <button class="btn btn-primary" @click="openUpload"><Plus :size="15" /> 添加文件</button>
      </div>
    </div>

    <!-- 知识库选择器 -->
    <div class="collection-bar">
      <div class="collection-bar-left">
        <BookOpen :size="14" :style="{ color: C.textMute, flexShrink: 0 }" />
        <span class="collection-label">当前知识库</span>
        <el-select :model-value="activeCollection" @change="switchCollection" style="width:180px">
          <el-option v-for="c in collections" :key="c" :label="c === 'default' ? '默认知识库' : c" :value="c" />
        </el-select>
        <template v-if="!showNewCollectionInput">
          <button class="btn btn-secondary btn-sm" @click="showNewCollectionInput = true" style="gap:3px;padding:4px 10px">
            <Plus :size="12" /> 新建
          </button>
        </template>
        <template v-else>
          <input v-model="newCollectionName" @keydown.enter="confirmNewCollection" @keydown.escape="cancelNewCollection"
            placeholder="输入知识库名称" class="input-base" style="width:160px;padding:5px 8px;font-size:12px" autofocus />
          <button class="btn btn-primary btn-sm" @click="confirmNewCollection" style="padding:4px 10px;font-size:11px">确定</button>
          <button class="btn btn-secondary btn-sm" @click="cancelNewCollection" style="padding:4px 10px;font-size:11px">取消</button>
        </template>
      </div>
      <span class="collection-hint">文档上传时指定知识库名称即可自动归类</span>
    </div>

    <!-- Tabs -->
    <div class="tab-bar">
      <button v-for="t in tabs" :key="t.key" :class="['tab-item', { active: activeTab === t.key }]" @click="activeTab = t.key">
        <component :is="t.icon" :size="15" />{{ t.label }}
      </button>
    </div>

    <!-- ===== 文档 Tab ===== -->
    <div v-if="activeTab === 'docs'" class="tab-content docs-root">
      <div class="docs-toolbar">
        <div class="search-box">
          <Search :size="15" class="search-icon" />
          <input :value="keyword" @input="onKeywordInput" placeholder="搜索文档…" class="input-base search-input" />
          <Loader2 v-if="searchPending" :size="13" class="search-spinner" />
        </div>
        <span v-if="!loading" class="file-count">{{ totalElements }} 个文件</span>
      </div>

      <div v-if="loading" class="state-msg">加载中…</div>
      <div v-else-if="loadError" class="state-msg error">
        <AlertTriangle :size="18" /><span>{{ loadError }}</span>
        <button class="btn btn-secondary" @click="load">重试</button>
      </div>
      <div v-else-if="items.length === 0" class="empty-state">
        <div class="empty-icon"><FileText :size="36" :style="{ color: C.textFaint }" /></div>
        <p class="empty-title">「{{ activeCollection === 'default' ? '默认知识库' : activeCollection }}」中暂无文档</p>
        <p class="empty-sub">上传文档后 Agent 即可基于知识库回答专业问题</p>
        <button class="btn btn-primary" @click="openUpload"><Plus :size="15" /> 添加文件</button>
      </div>
      <div v-else class="docs-table">
        <div class="table-header" :style="{ zIndex: Z.stickyHeader }">
          <span class="col-num">#</span>
          <span class="col-name">名称</span>
          <span class="col-center">字符数</span>
          <span class="col-center">上传时间</span>
          <span class="col-center">状态</span>
          <span class="col-act">操作</span>
        </div>
        <div v-for="(doc, idx) in items" :key="doc.docId" class="table-row" @click="openDetail(doc)">
          <span class="col-num">{{ (page - 1) * pageSize + idx + 1 }}</span>
          <div class="col-name">
            <FileText :size="15" class="doc-icon" />
            <span class="doc-title">{{ doc.title }}</span>
            <span v-if="doc.collection && doc.collection !== 'default'" class="collection-badge">{{ doc.collection }}</span>
            <span v-if="doc.parserName" :class="['parser-badge', doc.parserAvailable ? 'parser-ok' : 'parser-err']" :title="`解析引擎: ${doc.parserName} ${doc.parserVersion || ''}`">
              {{ doc.parserName }}
            </span>
          </div>
          <span class="col-center mute">{{ doc.summary?.length || '-' }}</span>
          <span class="col-center mute">{{ formatRelativeTime(doc.updatedAt) }}</span>
          <div class="col-center">
            <span :class="['status-badge', doc.chunkCount > 0 ? 'status-ok' : 'status-empty']">{{ doc.chunkCount > 0 ? doc.chunkCount + ' 块' : '空' }}</span>
          </div>
          <div class="col-act">
            <button class="btn-icon danger" :disabled="deleting === doc.docId" @click.stop="handleDelete(doc)" :aria-label="`删除 ${doc.title}`">
              <Trash2 :size="14" />
            </button>
          </div>
        </div>
      </div>
      <div v-if="totalElements > 0" class="pagination-row">
        <el-pagination background layout="total, sizes, prev, pager, next"
          :total="totalElements" :current-page="page" :page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]" @current-change="setPage" @size-change="setPageSize" />
      </div>
    </div>

    <!-- ===== 召回测试 Tab ===== -->
    <div v-if="activeTab === 'retrieval'" class="tab-content retrieval-root" :style="searched ? {} : { justifyContent: 'center', alignItems: 'center' }">
      <div v-if="retrievalError" class="error-banner" style="flex-shrink:0;width:100%"><AlertTriangle :size="14" />{{ retrievalError }}</div>
      <!-- 未搜索：居中大输入 -->
      <div v-if="!searched && !searching" class="retrieval-hero">
        <Search :size="40" class="retrieval-hero-icon" />
        <h3 class="retrieval-hero-title">检索知识库</h3>
        <p class="retrieval-hero-desc">输入自然语言查询，测试知识库的检索效果</p>
        <div class="retrieval-hero-input">
          <textarea v-model="retrievalQuery" @keydown="(e:KeyboardEvent) => { if (e.key==='Enter' && !e.shiftKey) { e.preventDefault(); doRetrievalSearch() } }"
            placeholder="输入检索 query，比如「糖尿病患者的血糖控制标准是什么」" class="input-base retrieval-textarea" rows="3" />
          <div class="retrieval-hero-actions">
            <div class="retrieval-hero-params">
              <el-select v-model="retrievalMode" style="width:150px" size="small">
                <el-option v-for="m in RETRIEVE_MODES" :key="m.value" :label="m.label" :value="m.value" />
              </el-select>
              <label class="param-label">topK<input v-model.number="retrievalTopK" type="number" min="1" max="50" class="input-base param-input" style="width:52px" /></label>
              <label class="param-label">minScore<input v-model.number="retrievalMinScore" type="number" min="0" max="1" step="0.01" class="input-base param-input" style="width:60px" /></label>
            </div>
            <button class="btn btn-primary" @click="doRetrievalSearch" :disabled="!retrievalQuery.trim()">
              <Search :size="15" /> 检索
            </button>
          </div>
        </div>
      </div>
      <!-- 搜索中 -->
      <div v-if="searching" class="state-msg" style="flex:1;justify-content:center;align-items:center">检索中…</div>
      <!-- 搜索完成 → 左右布局 -->
      <div v-else-if="searched" class="retrieval-panel">
        <!-- 左侧：输入区 -->
        <div class="retrieval-sidebar">
          <div class="retrieval-sidebar-header">
            <Search :size="16" :style="{ color: C.accent }" />
            <span class="retrieval-sidebar-title">查询</span>
          </div>
          <textarea v-model="retrievalQuery" @keydown="(e:KeyboardEvent) => { if (e.key==='Enter' && !e.shiftKey) { e.preventDefault(); doRetrievalSearch() } }"
            placeholder="输入检索 query…" class="input-base retrieval-sidebar-textarea" rows="4" />
          <div class="retrieval-sidebar-params">
            <div class="param-group">
              <label class="param-group-label">检索模式</label>
              <el-select v-model="retrievalMode" style="width:100%" size="small">
                <el-option v-for="m in RETRIEVE_MODES" :key="m.value" :label="m.label" :value="m.value" />
              </el-select>
            </div>
            <div class="param-group">
              <label class="param-group-label">topK</label>
              <input v-model.number="retrievalTopK" type="number" min="1" max="50" class="input-base param-input" style="width:100%" />
            </div>
            <div class="param-group">
              <label class="param-group-label">minScore</label>
              <input v-model.number="retrievalMinScore" type="number" min="0" max="1" step="0.01" class="input-base param-input" style="width:100%" />
            </div>
          </div>
          <button class="btn btn-primary" @click="doRetrievalSearch" :disabled="searching || !retrievalQuery.trim()" style="width:100%;justify-content:center">
            <Search :size="14" /> {{ searching ? '检索中…' : '检索' }}
          </button>
          <div v-if="results.length === 0" class="retrieval-sidebar-empty">
            <Search :size="28" :style="{ color: C.textFaint }" />
            <p>无匹配结果</p>
            <p class="state-sub">调整 minScore 或 topK 重试</p>
          </div>
        </div>
        <!-- 右侧：结果区 -->
        <div class="retrieval-main">
          <div class="results-header">
            <span>{{ results.length }} 条结果 · {{ retrievalLatency }}ms · {{ RETRIEVE_MODES.find(m => m.value === retrievalMode)?.label }}</span>
          </div>
          <div v-if="results.length === 0" class="state-msg" style="flex:1;justify-content:center">
            <Search :size="32" :style="{ color: C.textFaint, marginBottom: '12px' }" />
            <span>无匹配结果</span>
          </div>
          <div v-else class="retrieval-list">
            <div v-for="(r, i) in results" :key="r.id" class="retrieval-hit" :style="{ borderLeftColor: scoreColor(r.score) }">
              <div class="hit-meta">
                <span class="hit-score" :style="{ color: scoreColor(r.score) }">score: {{ formatScore(r.score) }}</span>
                <span class="hit-source">{{ r.sourceUri || r.docId }}</span>
              </div>
              <div class="hit-bar"><div class="hit-bar-fill" :style="{ width: scoreBarW(r.score), background: scoreColor(r.score) }" /></div>
              <div class="hit-content">{{ r.content }}</div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- ===== 设置 Tab ===== -->
    <div v-if="activeTab === 'settings'" class="tab-content settings-root">
      <div class="settings-bar">
        <div class="settings-bar-left">
          <Settings :size="15" :style="{ color: C.accent }" />
          <span class="settings-bar-title">模型台配置</span>
        </div>
        <div class="settings-bar-right">
          <button class="btn btn-secondary btn-sm" @click="toggleAll">{{ allExpanded() ? '收起全部' : '展开全部' }}</button>
          <button class="btn btn-primary btn-sm" @click="doSaveConfig" :disabled="configSaving || configLoading">
            <CheckCircle2 v-if="configSaveSuccess" :size="13" />
            <Save v-else :size="13" />
            {{ configSaving ? '保存中…' : configSaveSuccess ? '已保存' : '保存配置' }}
          </button>
        </div>
      </div>
      <div class="settings-body">
        <!-- ⓪ 解析引擎状态 -->
        <div class="cfg-card parser-engine-card">
          <div class="cfg-card-header" style="cursor:default">
            <ScanText :size="15" class="cfg-card-icon" />
            <span class="cfg-card-title">文档解析引擎</span>
            <span v-if="parserStatusLoading" class="chip chip-muted" style="font-size:11px">加载中…</span>
            <button class="btn btn-secondary btn-xs" style="margin-left:auto" @click="fetchParserStatus" :disabled="parserStatusLoading">
              <RotateCw :size="12" :class="parserStatusLoading ? 'spin' : ''" /> 刷新
            </button>
          </div>
          <div class="parser-engine-body">
            <div v-if="parserEngines.length === 0 && !parserStatusLoading" class="parser-engine-empty">
              <ServerCog :size="28" :style="{ color: C.textFaint }" />
              <span>未检测到解析引擎</span>
            </div>
            <div v-for="eng in parserEngines" :key="eng.name" class="parser-engine-row">
              <div class="parser-engine-left">
                <span class="parser-engine-dot" :class="eng.available ? 'dot-ok' : 'dot-err'" />
                <span class="parser-engine-name">{{ eng.name }}</span>
                <span class="parser-engine-ver">v{{ eng.version }}</span>
              </div>
              <div class="parser-engine-desc">{{ eng.description }}</div>
              <div class="parser-engine-tags">
                <span v-for="m in eng.mimeTypes.slice(0,4)" :key="m" class="mime-tag">{{ m.split('/')[1] || m }}</span>
                <span v-if="eng.mimeTypes.length > 4" class="mime-tag">+{{ eng.mimeTypes.length - 4 }}</span>
              </div>
              <span class="parser-engine-status" :class="eng.available ? 'status-ok' : 'status-err'">
                <component :is="eng.available ? CheckCircle2 : AlertTriangle" :size="12" />
                {{ eng.available ? '运行中' : '不可用' }}
              </span>
            </div>
          </div>
          <!-- OCR Server 启动命令提示 -->
          <div v-if="parserEngines.some(e => !e.available)" class="parser-engine-hint">
            <AlertTriangle :size="12" />
            OCR Server 未运行。启动命令：
            <code>cd .run/models/paddleocr-vl && nohup llama-server -m PaddleOCR-VL-1.6.gguf --mmproj PaddleOCR-VL-1.6-mmproj.gguf --port 8127 --temp 0 -ngl 99 --jinja -c 16384 --parallel 1 > ~/.run/logs/paddleocr-vl-server.log 2>&1 &</code>
          </div>
        </div>

        <!-- ① Embedding -->
        <div class="cfg-card">
          <div class="cfg-card-header" :class="{ expanded: expandedCards.embedding }" role="button" tabindex="0"
            @click="toggleCard('embedding')" @keydown.enter.prevent="toggleCard('embedding')" @keydown.space.prevent="toggleCard('embedding')">
            <Cpu :size="15" class="cfg-card-icon" />
            <span class="cfg-card-title">Embedding 模型</span>
            <span class="ping-badge" :style="pingBadgeStyle(getPing('embedding'))" :title="getPing('embedding').error || pingBadgeText('embedding')">
              <component :is="getPing('embedding').ok === false ? AlertTriangle : CheckCircle2" :size="11" />
              <span class="ping-badge-text">{{ pingBadgeText('embedding') }}</span>
            </span>
            <button class="btn btn-secondary btn-xs ping-btn" :disabled="getPing('embedding').loading" @click.stop="doCardPing('embedding')">
              <Loader2 v-if="getPing('embedding').loading" :size="12" class="animate-spin" />
              <Zap v-else :size="12" />
              {{ getPing('embedding').loading ? '测试中…' : '测试连接' }}
            </button>
            <ChevronDown :size="15" class="cfg-card-chevron" :class="{ open: expandedCards.embedding }" />
          </div>
          <div v-if="getPing('embedding').ok === false" class="ping-error"><AlertTriangle :size="13" />{{ getPing('embedding').error }}</div>
          <div v-show="expandedCards.embedding" class="cfg-card-body">
            <div><label class="cfg-label">Provider</label><el-select v-model="cfg.embedding.provider" style="width:100%"><el-option value="bge" label="BGE (SiliconFlow)" /><el-option value="openai" label="OpenAI" /><el-option value="ollama" label="Ollama (本地)" /><el-option value="mock" label="Mock (仅测试)" /></el-select></div>
            <div><label class="cfg-label">模型名称</label><input v-model="cfg.embedding.model" class="cfg-input" placeholder="如 bge-m3" /></div>
            <div style="grid-column:1/-1"><label class="cfg-label">Base URL</label><input v-model="cfg.embedding.baseUrl" class="cfg-input" placeholder="https://api.siliconflow.cn/v1" /></div>
            <div style="grid-column:1/-1;position:relative">
              <label class="cfg-label" style="display:flex;gap:6px">API Key<span v-if="cfg.embedding.apiKey" style="font-size:10px;color:var(--lx-accent-strong)">已填写</span></label>
              <div class="api-key-wrap"><input v-model="cfg.embedding.apiKey" :type="showApiKey.embedding ? 'text' : 'password'" class="cfg-input" :placeholder="cfg.embedding.apiKey ? '●●●●●●●●' : '留空保持现有密钥不变'" style="paddingRight:36px" /><button class="api-key-toggle" @click="showApiKey.embedding = !showApiKey.embedding"><component :is="showApiKey.embedding ? EyeOff : Eye" :size="14" /></button></div>
            </div>
            <div><label class="cfg-label">向量维度</label><input v-model.number="cfg.embedding.dimension" type="number" class="cfg-input" placeholder="1024" /></div>
            <div><label class="cfg-label">批处理大小</label><input v-model.number="cfg.embedding.batchSize" type="number" class="cfg-input" placeholder="32" /></div>
          </div>
        </div>
        <!-- ② Rerank -->
        <div class="cfg-card">
          <div class="cfg-card-header" :class="{ expanded: expandedCards.rerank }" role="button" tabindex="0"
            @click="toggleCard('rerank')" @keydown.enter.prevent="toggleCard('rerank')" @keydown.space.prevent="toggleCard('rerank')">
            <Activity :size="15" class="cfg-card-icon" />
            <span class="cfg-card-title">Rerank 模型</span>
            <span class="ping-badge" :style="pingBadgeStyle(getPing('rerank'))" :title="getPing('rerank').error || pingBadgeText('rerank')">
              <component :is="getPing('rerank').ok === false ? AlertTriangle : CheckCircle2" :size="11" />
              <span class="ping-badge-text">{{ pingBadgeText('rerank') }}</span>
            </span>
            <button class="btn btn-secondary btn-xs ping-btn" :disabled="getPing('rerank').loading" @click.stop="doCardPing('rerank')">
              <Loader2 v-if="getPing('rerank').loading" :size="12" class="animate-spin" />
              <Zap v-else :size="12" />
              {{ getPing('rerank').loading ? '测试中…' : '测试连接' }}
            </button>
            <label class="cfg-check-label" @click.stop><input type="checkbox" v-model="cfg.rerank.enabled" />启用</label>
            <ChevronDown :size="15" class="cfg-card-chevron" :class="{ open: expandedCards.rerank }" />
          </div>
          <div v-if="getPing('rerank').ok === false" class="ping-error"><AlertTriangle :size="13" />{{ getPing('rerank').error }}</div>
          <div v-show="expandedCards.rerank" class="cfg-card-body" :class="{ dimmed: !cfg.rerank.enabled }">
            <div><label class="cfg-label">Provider</label><input v-model="cfg.rerank.provider" class="cfg-input" placeholder="bge-reranker" :disabled="!cfg.rerank.enabled" /></div>
            <div><label class="cfg-label">topN</label><input v-model.number="cfg.rerank.topN" type="number" class="cfg-input" placeholder="5" :disabled="!cfg.rerank.enabled" /></div>
            <div style="grid-column:1/-1"><label class="cfg-label">Base URL</label><input v-model="cfg.rerank.baseUrl" class="cfg-input" placeholder="https://api.siliconflow.cn" :disabled="!cfg.rerank.enabled" /></div>
            <div style="grid-column:1/-1;position:relative">
              <label class="cfg-label" style="display:flex;gap:6px">API Key<span v-if="cfg.rerank.apiKey" style="font-size:10px;color:var(--lx-accent-strong)">已填写</span></label>
              <div class="api-key-wrap"><input v-model="cfg.rerank.apiKey" :type="showApiKey.rerank ? 'text' : 'password'" class="cfg-input" :placeholder="cfg.rerank.apiKey ? '●●●●●●●●' : '留空保持现有密钥不变'" :disabled="!cfg.rerank.enabled" style="paddingRight:36px" /><button class="api-key-toggle" @click="showApiKey.rerank = !showApiKey.rerank"><component :is="showApiKey.rerank ? EyeOff : Eye" :size="14" /></button></div>
            </div>
          </div>
        </div>
        <!-- ③ 检索默认参数 -->
        <div class="cfg-card">
          <button class="cfg-card-header" :class="{ expanded: expandedCards.search }" @click="toggleCard('search')">
            <FlaskConical :size="15" class="cfg-card-icon" />
            <span class="cfg-card-title">检索默认参数</span>
            <span class="cfg-card-summary">{{ cfg.search.defaultMode }} · topK {{ cfg.search.topK }} · minScore {{ cfg.search.minScore }}</span>
            <ChevronDown :size="15" class="cfg-card-chevron" :class="{ open: expandedCards.search }" />
          </button>
          <div v-show="expandedCards.search" class="cfg-card-body">
            <div><label class="cfg-label">默认模式</label><el-select v-model="cfg.search.defaultMode" style="width:100%"><el-option value="hybrid" label="混合 (Hybrid)" /><el-option value="vector" label="纯向量" /><el-option value="bm25" label="BM25" /></el-select></div>
            <div><label class="cfg-label">topK</label><input v-model.number="cfg.search.topK" type="number" min="1" max="50" class="cfg-input" /></div>
            <div><label class="cfg-label">minScore</label><input v-model.number="cfg.search.minScore" type="number" min="0" max="1" step="0.01" class="cfg-input" /></div>
            <div><label class="cfg-label">向量权重</label><input v-model.number="cfg.search.vectorWeight" type="number" min="0" max="1" step="0.05" class="cfg-input" /></div>
            <div><label class="cfg-label">BM25 权重</label><input v-model.number="cfg.search.bm25Weight" type="number" min="0" max="1" step="0.05" class="cfg-input" /></div>
            <div><label class="cfg-label">融合模式</label><el-select v-model="cfg.search.mergeMode" style="width:100%"><el-option value="rrf" label="RRF" /><el-option value="weighted" label="加权" /><el-option value="union" label="union" /></el-select></div>
          </div>
        </div>
        <!-- ④ 切块配置 -->
        <div class="cfg-card">
          <button class="cfg-card-header" :class="{ expanded: expandedCards.chunk }" @click="toggleCard('chunk')">
            <Package :size="15" class="cfg-card-icon" />
            <span class="cfg-card-title">切块配置</span>
            <span class="cfg-card-summary">size {{ cfg.chunk.sizeTokens }} · overlap {{ cfg.chunk.overlapTokens }}{{ cfg.chunk.contextualEnabled ? ' · Contextual' : '' }}</span>
            <ChevronDown :size="15" class="cfg-card-chevron" :class="{ open: expandedCards.chunk }" />
          </button>
          <div v-show="expandedCards.chunk" class="cfg-card-body" style="alignItems:start">
            <div><label class="cfg-label">块大小 (tokens)</label><input v-model.number="cfg.chunk.sizeTokens" type="number" min="50" max="2000" class="cfg-input" /></div>
            <div><label class="cfg-label">重叠 (tokens)</label><input v-model.number="cfg.chunk.overlapTokens" type="number" min="0" max="500" class="cfg-input" /></div>
            <div><label class="cfg-label" style="visibility:hidden">-</label><label class="cfg-check-label"><input type="checkbox" v-model="cfg.chunk.contextualEnabled" />上下文增强 (Contextual)</label></div>
          </div>
        </div>
        <div class="cfg-footer-note"><AlertTriangle :size="11" />配置在服务重启后恢复默认值。</div>
      </div>
    </div>
  </div>

  <KnowledgeUploadModal :visible="showUploadModal" :directory="resolveDirectory() || ''" :collections="collections" :activeCollection="activeCollection" @update:visible="showUploadModal = $event" @done="onUploadDone" />

  <!-- 详情抽屉 -->
  <Teleport to="body">
    <Transition name="drawer-fade">
      <div v-if="drawerMode === 'detail'" class="drawer-overlay" @click.self="closeDrawer">
        <Transition name="drawer-slide">
          <div v-if="drawerMode === 'detail'" class="drawer-panel-wide" :style="{ zIndex: Z.drawer }">
            <div class="drawer-header">
              <h3>{{ selectedDoc?.title || '文档详情' }}</h3>
              <button class="btn-icon" @click="closeDrawer"><X :size="18" /></button>
            </div>
            <div v-if="selectedDoc" class="drawer-body-wide">
              <div class="drawer-tags">
                <span class="chip chip-accent">{{ selectedDoc.collection }}</span>
                <span class="chip chip-muted">{{ selectedDoc.mountLabel }}</span>
                <span class="chip chip-muted">{{ docDetail?.chunkCount ?? selectedDoc.chunkCount }} 片段</span>
                <span class="chip chip-muted">{{ formatRelativeTime(selectedDoc.updatedAt) }}</span>
              </div>
              <div v-if="detailLoading" class="detail-loading">加载中…</div>
              <div v-else-if="docDetail" class="detail-split">
                <div class="detail-left">
                  <div class="detail-panel-title">源文件</div>
                  <pre class="detail-source">{{ docDetail.sourceContent || '(空)' }}</pre>
                </div>
                <div class="detail-right">
                  <div class="detail-panel-title">处理后 Markdown</div>
                  <div class="detail-chunks">
                    <div v-for="c in docDetail.chunks" :key="c.seq" class="detail-chunk">
                      <div v-if="c.contextPrefix" class="chunk-prefix">{{ c.contextPrefix }}</div>
                      <div class="rag-md" v-html="renderMarkdown(c.content)" />
                    </div>
                  </div>
                </div>
              </div>
              <div v-else class="detail-loading">无法加载文档详情</div>
            </div>
            <div v-if="selectedDoc" class="drawer-footer">
              <button class="btn btn-danger" :disabled="deleting === selectedDoc.docId" @click="handleDelete(selectedDoc)">
                <Trash2 :size="13" />{{ deleting === selectedDoc.docId ? '删除中…' : '删除文档' }}
              </button>
              <button class="btn btn-secondary" @click="closeDrawer">关闭</button>
            </div>
          </div>
        </Transition>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.page-root { padding: 24px 32px; flex: 1; min-height: 0; display: flex; flex-direction: column; width: 100%; }
.page-header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }
.header-left { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.header-actions { display: flex; gap: 8px; }
.page-title { margin: 0; font-size: 19px; font-weight: 700; color: var(--lx-text); }
.chip { font-size: 12px; border-radius: 999px; padding: 4px 10px; }
.chip-accent { color: var(--lx-accent-strong); background: var(--lx-accent-soft); }
.chip-muted { color: var(--lx-text-dim); background: var(--lx-panel-alt); }

.btn { display: inline-flex; align-items: center; gap: 6px; padding: 8px 14px; border-radius: 8px; font-size: 13px; font-weight: 500; cursor: pointer; border: none; transition: background 0.15s, filter 0.15s, transform 0.1s, opacity 0.15s; }
.btn:focus-visible { outline: 2px solid var(--lx-accent); outline-offset: 2px; border-radius: 6px; }
.btn:hover { filter: brightness(0.96); }
.btn:active { filter: brightness(0.92); transform: scale(0.985); }
.btn:disabled { filter: none; transform: none; opacity: 0.5; cursor: not-allowed; }
.btn-primary { background: var(--lx-accent); color: var(--lx-on-dark); }
.btn-secondary { background: var(--lx-panel); color: var(--lx-text-dim); border: 1px solid var(--lx-border); }
.btn-danger { background: var(--lx-danger-soft); color: var(--lx-danger); }
.btn-sm { padding: 6px 12px; font-size: 12px; border-radius: 6px; }
.btn-xs { padding: 6px 14px; font-size: 12px; border-radius: 5px; }
.btn-icon { display: inline-flex; align-items: center; justify-content: center; min-width: 44px; min-height: 44px; padding: 10px; border: none; background: none; cursor: pointer; color: var(--lx-text-mute); border-radius: 6px; transition: background 0.15s, color 0.15s; }
.btn-icon:hover { background: var(--lx-hover); color: var(--lx-text-dim); }
.btn-icon:active { background: var(--lx-hover-strong); }
.btn-icon:disabled { opacity: 0.4; cursor: not-allowed; }
.btn-icon.danger:hover { color: var(--lx-danger); background: var(--lx-danger-soft); }

.input-base { padding: 7px 10px; font-size: 13px; border: 1px solid var(--lx-border); border-radius: 6px; background: var(--lx-panel); color: var(--lx-text); outline: none; transition: border-color 0.15s, box-shadow 0.15s; box-sizing: border-box; }
.input-base:focus { border-color: var(--lx-accent); box-shadow: 0 0 0 2px rgba(31,143,99,0.15); }
.input-base::placeholder { color: var(--lx-text-faint); }

.collection-bar { display: flex; justify-content: space-between; align-items: center; padding: 10px 14px; background: var(--lx-panel-alt); border: 1px solid var(--lx-border); border-radius: 8px; margin-bottom: 16px; }
.collection-bar-left { display: flex; align-items: center; gap: 8px; }
.collection-label { font-size: 12px; font-weight: 600; color: var(--lx-text-dim); white-space: nowrap; }
.collection-hint { font-size: 11px; color: var(--lx-text-faint); }

.tab-bar { display: flex; border-bottom: 1px solid var(--lx-border); margin-bottom: 16px; }
.tab-item { padding: 10px 20px; font-size: 14px; font-weight: 500; border: none; background: transparent; cursor: pointer; color: var(--lx-text-dim); border-bottom: 2px solid transparent; display: flex; align-items: center; gap: 6px; transition: color 0.15s, border-color 0.15s; }
.tab-item:hover { color: var(--lx-accent); }
.tab-item.active { color: var(--lx-accent); border-bottom-color: var(--lx-accent); }
.tab-content { flex: 1; min-height: 0; display: flex; flex-direction: column; overflow: hidden; }

.docs-root { gap: 12px; }
.docs-toolbar { display: flex; gap: 10px; align-items: center; }
.search-box { position: relative; flex: 1; max-width: 400px; }
.search-icon { position: absolute; left: 10px; top: 50%; transform: translateY(-50%); color: var(--lx-text-mute); pointer-events: none; }
.search-input { width: 100%; padding: 7px 10px 7px 32px; }
.search-spinner { position: absolute; right: 10px; top: 50%; transform: translateY(-50%); color: var(--lx-text-mute); animation: spin 0.8s linear infinite; }
.file-count { font-size: 12px; color: var(--lx-text-mute); flex-shrink: 0; }

.state-msg { text-align: center; padding: 60px; color: var(--lx-text-mute); display: flex; flex-direction: column; align-items: center; gap: 8px; }
.state-msg.error { color: var(--lx-danger); }
.state-sub { font-size: 12px; color: var(--lx-text-faint); }

.empty-state { flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 16px; color: var(--lx-text-mute); padding: 40px; }
.empty-icon { opacity: 0.5; }
.empty-title { font-size: 15px; font-weight: 600; margin: 0; color: var(--lx-text-dim); }
.empty-sub { font-size: 12px; color: var(--lx-text-faint); margin: 0; }
.error-banner { padding: 10px 14px; border-radius: 6px; background: var(--lx-danger-soft); color: var(--lx-danger); font-size: 12px; display: flex; gap: 8px; align-items: center; }

.docs-table { flex: 1; overflow: auto; border: 1px solid var(--lx-border); border-radius: 8px; background: var(--lx-panel); }
.table-header { display: flex; padding: 10px 16px; border-bottom: 1px solid var(--lx-border); background: var(--lx-panel-alt); font-size: 12px; font-weight: 600; color: var(--lx-text-mute); position: sticky; top: 0; }
.table-row { display: flex; align-items: center; padding: 11px 16px; border-bottom: 1px solid var(--lx-border); cursor: pointer; font-size: 13px; background: var(--lx-panel); transition: background 0.12s; }
.table-row:hover { background: var(--lx-panel-alt); }
.table-row:nth-child(even) { background: rgba(24,33,22,0.015); }
.table-row:nth-child(even):hover { background: var(--lx-panel-alt); }
.col-num { width: 40px; flex-shrink: 0; color: var(--lx-text-mute); font-size: 12px; }
.col-name { flex: 2; min-width: 0; display: flex; align-items: center; gap: 8px; }
.col-center { flex: 1; min-width: 60px; text-align: center; }
.col-act { width: 60px; flex-shrink: 0; display: flex; justify-content: center; }
.mute { font-size: 12px; color: var(--lx-text-mute); }
.doc-icon { color: var(--lx-accent); flex-shrink: 0; }
.doc-title { font-size: 13px; font-weight: 500; color: var(--lx-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.collection-badge { font-size: 10px; color: var(--lx-accent-strong); background: var(--lx-accent-soft); padding: 1px 6px; border-radius: 3px; flex-shrink: 0; }
.status-badge { font-size: 11px; font-weight: 500; color: var(--lx-accent-strong); background: var(--lx-accent-soft); padding: 2px 8px; border-radius: 999px; }
.status-badge.status-ok { color: #059669; background: #d1fae5; }
.status-badge.status-empty { color: var(--lx-text-dim); background: var(--lx-panel-alt); }
.parser-badge { font-size: 10px; font-weight: 500; padding: 1px 6px; border-radius: 3px; flex-shrink: 0; }
.parser-badge.parser-ok { color: #059669; background: #d1fae5; }
.parser-badge.parser-err { color: #dc2626; background: #fee2e2; }
.pagination-row { display: flex; justify-content: flex-end; }

.retrieval-root { gap: 0; flex: 1; min-height:0; display: flex; flex-direction: column; overflow: hidden; }
.retrieval-hero { display: flex; flex-direction: column; align-items: center; gap: 16px; padding: 60px 40px; max-width: 700px; width: 100%; margin: auto; text-align: center; }
.retrieval-hero-icon { color: var(--lx-text-faint); }
.retrieval-hero-title { font-size: 22px; font-weight: 700; color: var(--lx-text); margin: 0; }
.retrieval-hero-desc { font-size: 13px; color: var(--lx-text-mute); margin: 0; }
.retrieval-hero-input { width: 100%; display: flex; flex-direction: column; gap: 12px; }
.retrieval-textarea { width: 100%; padding: 14px 16px; font-size: 14px; border-radius: 10px; resize: vertical; min-height: 80px; line-height: 1.6; }
.retrieval-hero-actions { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
.retrieval-hero-params { display: flex; gap: 10px; align-items: center; }

/* 搜索后: 左右布局 */
.retrieval-panel { flex: 1; min-height: 0; display: flex; gap: 0; overflow: hidden; }
.retrieval-sidebar { width: 280px; flex-shrink: 0; display: flex; flex-direction: column; gap: 12px; padding: 8px 16px 16px 0; border-right: 1px solid var(--lx-border); overflow-y: auto; }
.retrieval-sidebar-header { display: flex; align-items: center; gap: 7px; margin-bottom: 2px; }
.retrieval-sidebar-title { font-size: 13px; font-weight: 700; color: var(--lx-text); }
.retrieval-sidebar-textarea { width: 100%; padding: 10px 12px; font-size: 13px; border-radius: 8px; resize: vertical; min-height: 80px; line-height: 1.5; box-sizing: border-box; }
.retrieval-sidebar-params { display: flex; flex-direction: column; gap: 10px; }
.param-group { display: flex; flex-direction: column; gap: 4px; }
.param-group-label { font-size: 11px; font-weight: 600; color: var(--lx-text-mute); text-transform: uppercase; letter-spacing: 0.05em; }
.retrieval-sidebar-empty { flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 8px; text-align: center; color: var(--lx-text-mute); padding: 20px 0; }
.retrieval-sidebar-empty p { margin: 0; font-size: 13px; }

.retrieval-main { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 10px; padding-left: 16px; overflow: hidden; }
.results-header { font-size: 12px; color: var(--lx-text-mute); padding: 8px 0 4px; flex-shrink: 0; }

.retrieval-list { flex: 1; overflow: auto; display: flex; flex-direction: column; gap: 10px; padding-right: 4px; }
.retrieval-hit { padding: 10px 14px; border-radius: 6px; border: 1px solid var(--lx-border); border-left: 3px solid var(--lx-accent); display: flex; flex-direction: column; gap: 6px; background: var(--lx-panel); }
.hit-meta { display: flex; justify-content: space-between; align-items: center; }
.hit-score { font-size: 12px; font-weight: 700; }
.hit-source { font-size: 10px; color: var(--lx-text-mute); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 200px; }
.hit-bar { height: 3px; border-radius: 2px; background: var(--lx-border); }
.hit-bar-fill { height: 100%; border-radius: 2px; transition: width 0.3s; }
.hit-content { font-size: 13px; color: var(--lx-text); line-height: 1.6; max-height: 150px; overflow: auto; }

.settings-root { overflow: hidden; }
.settings-bar { display: flex; justify-content: space-between; align-items: center; padding-bottom: 10px; border-bottom: 1px solid var(--lx-border); flex-shrink: 0; }
.settings-bar-left { display: flex; align-items: center; gap: 10px; }
.settings-bar-right { display: flex; gap: 8px; }
.settings-bar-title { font-size: 14px; font-weight: 600; color: var(--lx-text); }
.settings-body { flex: 1; min-height: 0; overflow-y: auto; padding: 16px 8px 24px 0; }

.cfg-card { border: 1px solid var(--lx-border); border-radius: 10px; background: var(--lx-panel); overflow: hidden; margin-bottom: 12px; }
.cfg-card-header { width: 100%; padding: 13px 16px; border: none; background: var(--lx-panel); cursor: pointer; display: flex; align-items: center; gap: 8px; color: var(--lx-text); transition: background 0.15s; box-sizing: border-box; }
.cfg-card-header.expanded { background: var(--lx-panel-alt); }
.cfg-card-header:hover { background: var(--lx-panel-alt); }
.cfg-card-header:active { background: var(--lx-hover-strong); }
.cfg-card-header:focus-visible { outline: 2px solid var(--lx-accent); outline-offset: -2px; border-radius: 6px; }
.cfg-card-icon { color: var(--lx-accent); flex-shrink: 0; }
.cfg-card-title { font-size: 13px; font-weight: 700; flex: 1; text-align: left; }
.cfg-card-summary { font-size: 11px; color: var(--lx-text-mute); margin-right: 6px; flex-shrink: 0; }
.cfg-card-chevron { color: var(--lx-text-mute); transition: transform 0.2s; flex-shrink: 0; }
.cfg-card-chevron.open { transform: rotate(180deg); }
.cfg-card-body { border-top: 1px solid var(--lx-border); padding: 16px; display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 12px; }
.cfg-card-body.dimmed { opacity: 0.4; transition: opacity 0.2s; }
.cfg-check-label { display: flex; align-items: center; gap: 6px; font-size: 12px; color: var(--lx-text-dim); cursor: pointer; margin-right: 6px; flex-shrink: 0; }
.cfg-footer-note { font-size: 11px; color: var(--lx-text-faint); padding: 4px 0 0; display: flex; align-items: center; gap: 6px; }
.ping-badge { font-size: 11px; margin-right: 6px; display: flex; align-items: center; gap: 4px; padding: 3px 8px; border-radius: 999px; flex-shrink: 0; max-width: 215px; }
.ping-badge-text { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ping-btn { margin-right: 4px; flex-shrink: 0; }
.ping-error { border-top: 1px solid var(--lx-border); padding: 8px 16px; background: var(--lx-danger-soft); color: var(--lx-danger); font-size: 12px; line-height: 1.5; display: flex; gap: 6px; align-items: flex-start; }
.api-key-wrap { position: relative; }
.api-key-toggle { position: absolute; right: 8px; top: 50%; transform: translateY(-50%); border: none; background: none; cursor: pointer; color: var(--lx-text-mute); padding: 6px; min-width: 32px; min-height: 32px; border-radius: 4px; display: flex; align-items: center; justify-content: center; }
.api-key-toggle:hover { color: var(--lx-text-dim); }

.cfg-label { display: block; font-size: 12px; color: var(--lx-text-mute); margin-bottom: 5px; font-weight: 500; }
.cfg-input { width: 100%; padding: 8px 10px; font-size: 13px; border: 1px solid var(--lx-border); border-radius: 6px; background: var(--lx-panel); color: var(--lx-text); box-sizing: border-box; outline: none; transition: border-color 0.15s, box-shadow 0.15s; }
.cfg-input:focus { border-color: var(--lx-accent); box-shadow: 0 0 0 2px rgba(31,143,99,0.15); }
.cfg-input:disabled { opacity: 0.4; cursor: not-allowed; }

.drawer-overlay { position: fixed; inset: 0; z-index: 40; display: flex; justify-content: flex-end; }
.drawer-overlay::before { content: ''; position: absolute; inset: 0; background: rgba(0,0,0,0.18); }
.drawer-panel { position: relative; width: 480px; max-width: 92vw; height: 100%; background: var(--lx-panel); box-shadow: -4px 0 24px rgba(0,0,0,0.10); display: flex; flex-direction: column; overflow: hidden; }
.drawer-header { display: flex; justify-content: space-between; align-items: center; padding: 18px 24px; border-bottom: 1px solid var(--lx-border); flex-shrink: 0; }
.drawer-header h3 { margin: 0; font-size: 16px; font-weight: 600; color: var(--lx-text); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 380px; }
.drawer-body { flex: 1; overflow: auto; padding: 24px; display: flex; flex-direction: column; gap: 16px; }
.drawer-tags { display: flex; gap: 8px; flex-wrap: wrap; }
.drawer-meta { padding: 12px; border-radius: 6px; background: var(--lx-panel-alt); font-size: 12px; color: var(--lx-text-dim); line-height: 1.8; }
.drawer-meta .meta-label { color: var(--lx-text-mute); }
.drawer-section-title { font-size: 12px; font-weight: 600; color: var(--lx-text-mute); margin-bottom: 8px; }
.drawer-content { font-size: 13px; color: var(--lx-text); line-height: 1.7; padding: 16px; border-radius: 8px; background: var(--lx-panel-alt); border: 1px solid var(--lx-border); overflow: auto; max-height: 100%; }
.drawer-footer { padding: 14px 20px; border-top: 1px solid var(--lx-border); display: flex; justify-content: space-between; align-items: center; flex-shrink: 0; }

.drawer-fade-enter-active, .drawer-fade-leave-active { transition: opacity 0.2s; }
.drawer-fade-enter-from, .drawer-fade-leave-to { opacity: 0; }
.drawer-slide-enter-active { transition: transform 0.25s cubic-bezier(0,0,0.2,1); }
.drawer-slide-leave-active { transition: transform 0.2s cubic-bezier(0.4,0,1,1); }
.drawer-slide-enter-from, .drawer-slide-leave-to { transform: translateX(100%); }

.drawer-panel-wide { position: relative; width: 860px; max-width: 94vw; height: 100%; background: var(--lx-panel); box-shadow: -4px 0 24px rgba(0,0,0,0.10); display: flex; flex-direction: column; overflow: hidden; }
.drawer-body-wide { flex: 1; overflow: hidden; padding: 16px 24px 0; display: flex; flex-direction: column; gap: 12px; }
.detail-loading { flex: 1; display: flex; align-items: center; justify-content: center; color: var(--lx-text-mute); font-size: 13px; }
.detail-split { flex: 1; min-height: 0; display: grid; grid-template-columns: 1fr 1fr; gap: 16px; overflow: hidden; }
.detail-left, .detail-right { min-height: 0; display: flex; flex-direction: column; overflow: hidden; }
.detail-panel-title { font-size: 11px; font-weight: 700; color: var(--lx-text-mute); text-transform: uppercase; letter-spacing: .06em; padding-bottom: 6px; border-bottom: 1px solid var(--lx-border); margin-bottom: 8px; flex-shrink: 0; }
.detail-source { flex: 1; overflow: auto; padding: 12px; border-radius: 6px; background: var(--lx-panel-alt); border: 1px solid var(--lx-border); font-size: 12px; font-family: 'SF Mono', 'Cascadia Code', 'Fira Code', monospace; color: var(--lx-text-dim); line-height: 1.6; white-space: pre-wrap; word-break: break-all; margin: 0; }
.detail-chunks { flex: 1; overflow: auto; display: flex; flex-direction: column; gap: 12px; padding-right: 4px; }
.detail-chunk { padding: 12px; border-radius: 6px; background: var(--lx-panel-alt); border: 1px solid var(--lx-border); }
.chunk-prefix { font-size: 10px; font-weight: 600; color: var(--lx-accent-strong); padding: 3px 8px; border-radius: 4px; background: var(--lx-accent-soft); margin-bottom: 8px; display: inline-block; }
.rag-md { font-size: 13px; color: var(--lx-text); line-height: 1.7; word-break: break-word; }
.rag-md :deep(h1), .rag-md :deep(h2), .rag-md :deep(h3) { margin: 8px 0 4px; font-weight: 600; color: var(--lx-text); }
.rag-md :deep(p) { margin: 4px 0; }
.rag-md :deep(code) { background: var(--lx-panel); padding: 2px 5px; border-radius: 3px; font-size: 12px; }
.rag-md :deep(pre) { background: var(--lx-panel); padding: 10px; border-radius: 6px; overflow-x: auto; font-size: 12px; }

.rag-md :deep(h1), .rag-md :deep(h2), .rag-md :deep(h3) { margin: .6em 0 .3em; font-weight: 600; }
.rag-md :deep(p) { margin: .3em 0; }
.rag-md :deep(ul), .rag-md :deep(ol) { padding-left: 1.4em; margin: .3em 0; }
.rag-md :deep(code) { background: rgba(0,0,0,.06); padding: 1px 5px; border-radius: 3px; font-size: .9em; }
.rag-md :deep(pre) { background: rgba(0,0,0,.05); padding: 10px; border-radius: 6px; overflow-x: auto; }
.rag-md :deep(blockquote) { border-left: 3px solid rgba(0,0,0,.15); padding-left: 10px; color: #666; margin: .3em 0; }

@keyframes spin { to { transform: rotate(360deg); } }
.animate-spin { animation: spin 0.8s linear infinite; }
.spin { animation: spin 0.8s linear infinite; }

/* ── Header 解析引擎徽章 ── */
.parser-status-badge { display: inline-flex; align-items: center; gap: 5px; font-size: 11px; font-weight: 600; padding: 3px 9px; border-radius: 999px; flex-shrink: 0; }
.parser-status-ok { color: #059669; background: #d1fae5; border: 1px solid #6ee7b730; }
.parser-status-err { color: #dc2626; background: #fee2e2; border: 1px solid #fca5a530; }
.parser-status-dot { width: 6px; height: 6px; border-radius: 50%; flex-shrink: 0; }
.dot-ok { background: #10b981; box-shadow: 0 0 4px #10b98180; }
.dot-err { background: #ef4444; }

/* ── 解析引擎卡片 ── */
.parser-engine-card { border-color: var(--lx-border); }
.parser-engine-body { padding: 8px 16px 12px; display: flex; flex-direction: column; gap: 6px; border-top: 1px solid var(--lx-border); }
.parser-engine-empty { display: flex; flex-direction: column; align-items: center; gap: 8px; padding: 24px; color: var(--lx-text-mute); font-size: 12px; }
.parser-engine-row { display: flex; align-items: center; gap: 10px; padding: 9px 12px; border-radius: 8px; background: var(--lx-panel-alt); border: 1px solid var(--lx-border); flex-wrap: wrap; }
.parser-engine-left { display: flex; align-items: center; gap: 8px; flex-shrink: 0; }
.parser-engine-name { font-size: 13px; font-weight: 700; color: var(--lx-text); }
.parser-engine-ver { font-size: 11px; color: var(--lx-text-mute); }
.parser-engine-desc { flex: 1; min-width: 0; font-size: 12px; color: var(--lx-text-dim); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.parser-engine-tags { display: flex; gap: 4px; flex-wrap: wrap; flex-shrink: 0; }
.mime-tag { font-size: 10px; background: var(--lx-panel); border: 1px solid var(--lx-border); color: var(--lx-text-mute); padding: 1px 6px; border-radius: 3px; }
.parser-engine-status { display: flex; align-items: center; gap: 4px; font-size: 11px; font-weight: 600; flex-shrink: 0; padding: 2px 8px; border-radius: 999px; }
.parser-engine-status.status-ok { color: #059669; background: #d1fae5; }
.parser-engine-status.status-err { color: #dc2626; background: #fee2e2; }
.parser-engine-hint { margin: 0 16px 12px; padding: 10px 12px; border-radius: 7px; background: #fef3c7; border: 1px solid #fcd34d40; font-size: 11px; color: #92400e; display: flex; gap: 6px; align-items: flex-start; }
.parser-engine-hint code { font-family: 'SF Mono', 'Cascadia Code', monospace; font-size: 10px; background: rgba(0,0,0,.06); padding: 2px 4px; border-radius: 3px; word-break: break-all; }
</style>
