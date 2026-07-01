<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { marked } from 'marked'
import { C } from '@/theme/colors'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useKnowledgeList } from '@/composables/useKnowledgeList'
import { useKnowledgeHealth } from '@/composables/useKnowledgeHealth'
import { deleteKnowledge, uploadKnowledge, uploadKnowledgeFile, retrieveTest } from '@/api/knowledgeApi'
import {
  formatRelativeTime, ALL_COLLECTIONS, formatScore, MOCK_BANNER_TEXT,
} from '@/components/knowledge/knowledgeMeta'
import type { RetrieveMode, KnowledgeRetrieveHit, KnowledgeDocView, KnowledgeUploadResult } from '@/types/knowledge'
import {
  Search, Trash2, FlaskConical, FileText, Settings, Upload,
  AlertTriangle, FileUp, RotateCw, CheckCircle2, X, ChevronRight,
  Activity, Package, Cpu,
} from 'lucide-vue-next'

type KnowledgeTab = 'docs' | 'retrieval' | 'settings'
type DrawerMode = 'upload' | 'detail' | null

const tabs: { key: KnowledgeTab; label: string; icon: any }[] = [
  { key: 'docs', label: '文档', icon: FileText },
  { key: 'retrieval', label: '召回测试', icon: FlaskConical },
  { key: 'settings', label: '设置', icon: Settings },
]

const {
  items, summary, loading, loadError, keyword, collectionFilter, page, pageSize, totalElements,
  load, setKeyword, setCollectionFilter, setPage, setPageSize, resolveDirectory,
} = useKnowledgeList()

const { health, healthLoading, healthError, fetchHealth } = useKnowledgeHealth()

const activeTab = ref<KnowledgeTab>('docs')
const deleting = ref<string | null>(null)

const drawerMode = ref<DrawerMode>(null)
const selectedDoc = ref<KnowledgeDocView | null>(null)

const uploadTitle = ref('')
const uploadCollection = ref('default')
const uploadContent = ref('')
const selectedFiles = ref<File[]>([])
const fileInput = ref<HTMLInputElement | null>(null)
const dragging = ref(false)
const uploading = ref(false)
const uploadResults = ref<{ name: string; result: KnowledgeUploadResult | null; error?: string }[]>([])

const retrievalQuery = ref('')
const retrievalTopK = ref(5)
const retrievalMinScore = ref(0.1)
const retrievalCollection = ref('')
const searching = ref(false)
const resultsVector = ref<KnowledgeRetrieveHit[]>([])
const resultsHybrid = ref<KnowledgeRetrieveHit[]>([])
const resultsRerank = ref<KnowledgeRetrieveHit[]>([])
const searched = ref(false)
const retrievalError = ref('')

const collections = computed(() => {
  const set = new Set<string>()
  summary.value?.collections?.forEach(c => { if (c) set.add(c) })
  items.value.forEach(d => { if (d.collection) set.add(d.collection) })
  return Array.from(set).sort()
})

const uploadDisabled = computed(() =>
  uploading.value || (selectedFiles.value.length === 0 && !uploadContent.value.trim())
)

const isMockMode = computed(() => {
  if (!health.value) return null
  const info = (health.value.providerInfo || '').toLowerCase()
  return info.includes('mock') || (!health.value.embedderReady && !healthLoading.value)
})

function renderMarkdown(text: string): string {
  if (!text) return '<em style="opacity:.5">暂无内容</em>'
  try { return marked.parse(text) as string } catch { return text }
}

function clampTopK(v: number) { return Number.isFinite(v) ? Math.min(50, Math.max(1, Math.round(v))) : 5 }
function clampMinScore(v: number) { return Number.isFinite(v) ? Math.min(1, Math.max(0, Number(v.toFixed(2)))) : 0.1 }
function scoreColor(s: number) {
  return s > 0.8 ? C.accentStrong : s > 0.5 ? C.accent : s > 0.3 ? C.amber : C.textMute
}
function scoreBarW(s: number) { return Math.min(100, Math.max(0, s * 100)) + '%' }
function resultBg(i: number) { return i === 0 ? C.accentSoft : C.panelAlt }

function openUpload() {
  uploadTitle.value = ''
  uploadCollection.value = 'default'
  uploadContent.value = ''
  selectedFiles.value = []
  uploadResults.value = []
  drawerMode.value = 'upload'
}
function openDetail(doc: KnowledgeDocView) {
  selectedDoc.value = doc
  drawerMode.value = 'detail'
}
function closeDrawer() { drawerMode.value = null }

function onPickFile() { fileInput.value?.click() }

function addFiles(files: FileList | null) {
  if (!files) return
  const list = Array.from(files)
  selectedFiles.value = [...selectedFiles.value, ...list]
  if (list.length === 1 && !uploadTitle.value.trim()) {
    uploadTitle.value = list[0].name.replace(/\.[^.]+$/, '')
  }
  if (fileInput.value) fileInput.value.value = ''
}

function removeFile(i: number) {
  selectedFiles.value = selectedFiles.value.filter((_, idx) => idx !== i)
  if (selectedFiles.value.length === 0) uploadTitle.value = ''
}

function onFileChange(e: Event) { addFiles((e.target as HTMLInputElement).files) }
function onDrop(e: DragEvent) { dragging.value = false; addFiles(e.dataTransfer?.files ?? null) }

async function handleUpload() {
  const dir = resolveDirectory()
  if (!dir) { ElMessage.error('请先选择工作空间'); return }
  if (selectedFiles.value.length === 0 && !uploadContent.value.trim()) {
    ElMessage.error('请选择文件或粘贴内容'); return
  }
  uploading.value = true
  uploadResults.value = []
  try {
    if (selectedFiles.value.length > 0) {
      const results: typeof uploadResults.value = []
      for (const file of selectedFiles.value) {
        try {
          const r = await uploadKnowledgeFile(dir, file, selectedFiles.value.length === 1 ? uploadTitle.value || undefined : undefined, uploadCollection.value || 'default')
          results.push({ name: file.name, result: r })
        } catch (e: any) {
          results.push({ name: file.name, result: null, error: e.message || '上传失败' })
        }
      }
      uploadResults.value = results
      const ok = results.filter(r => r.result && r.result.status !== 'failed').length
      if (ok === results.length) ElMessage.success(`已上传解析 ${results.length} 个文件`)
      else ElMessage.warning(`${ok}/${results.length} 个文件上传成功`)
    } else {
      const r = await uploadKnowledge({ directory: dir, title: uploadTitle.value || undefined, content: uploadContent.value, collection: uploadCollection.value || 'default' })
      uploadResults.value = [{ name: uploadTitle.value || '文本', result: r }]
      if (r.status === 'failed') ElMessage.error('解析失败: ' + (r.failures?.join('；') || '未知'))
      else ElMessage.success(`上传解析完成：${r.chunks} 片段，${r.embedded} 已向量化`)
    }
    selectedFiles.value = []
    uploadTitle.value = ''
    uploadContent.value = ''
    await load()
  } finally { uploading.value = false }
}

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
  searching.value = true; retrievalError.value = ''; searched.value = true
  const run = async (mode: RetrieveMode) => {
    try {
      return { hits: await retrieveTest({ directory: dir, query: retrievalQuery.value, collection: retrievalCollection.value || undefined, topK: retrievalTopK.value, minScore: retrievalMinScore.value, mode }), error: undefined as string | undefined }
    } catch (e: any) { return { hits: [] as KnowledgeRetrieveHit[], error: e.message || '失败' } }
  }
  const [v, h, r] = await Promise.all([run('VECTOR_ONLY'), run('HYBRID'), run('HYBRID_RERANK')])
  resultsVector.value = v.hits; resultsHybrid.value = h.hits; resultsRerank.value = r.hits
  const errs = [v.error, h.error, r.error].filter(Boolean)
  if (errs.length === 3) retrievalError.value = `后端检索失败：${errs[0]}`
  else if (errs.length > 0) retrievalError.value = `部分模式失败：${Array.from(new Set(errs)).join('；')}`
  searching.value = false
}

watch(() => activeTab.value, (tab) => { if (tab === 'docs') load() })
</script>

<template>
  <div :style="{ padding: '24px 32px', height: '100%', display: 'flex', flexDirection: 'column' }">
    <!-- Header -->
    <div :style="{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px' }">
      <div :style="{ display: 'flex', alignItems: 'center', gap: '10px', flexWrap: 'wrap' }">
        <h2 :style="{ margin: 0, fontSize: '20px', fontWeight: 600, color: C.text }">知识库</h2>
        <span v-if="summary" :style="{ fontSize: '12px', color: C.accentStrong, background: C.accentSoft, borderRadius: '999px', padding: '4px 10px' }">
          {{ summary.totalDocCount }} 文档
        </span>
        <span v-if="summary" :style="{ fontSize: '12px', color: C.textDim, background: C.panelAlt, borderRadius: '999px', padding: '4px 10px' }">
          {{ summary.totalChunkCount }} 片段
        </span>
        <span v-if="summary" :style="{ fontSize: '12px', color: C.textDim, background: C.panelAlt, borderRadius: '999px', padding: '4px 10px' }">
          {{ summary.collectionCount }} 集合
        </span>
      </div>
      <button :style="{ display: 'flex', alignItems: 'center', gap: '6px', padding: '8px 14px', borderRadius: '8px', border: 'none', background: C.accent, color: C.onDark, cursor: 'pointer', fontSize: '13px', fontWeight: 500 }"
        @click="openUpload">
        <Upload :size="15" /> 上传文档
      </button>
    </div>

    <!-- Tabs -->
    <div :style="{ display: 'flex', borderBottom: `1px solid ${C.border}`, marginBottom: '20px' }">
      <button v-for="t in tabs" :key="t.key"
        :style="{
          padding: '10px 20px', fontSize: '14px', fontWeight: 500, border: 'none',
          background: 'transparent', cursor: 'pointer',
          color: activeTab === t.key ? C.accent : C.textDim,
          borderBottom: activeTab === t.key ? `2px solid ${C.accent}` : '2px solid transparent',
          display: 'flex', alignItems: 'center', gap: '6px',
          transition: 'color 0.15s, border-color 0.15s',
        }"
        @click="activeTab = t.key">
        <component :is="t.icon" :size="15" />{{ t.label }}
      </button>
    </div>

    <!-- ===== 文档 Tab ===== -->
    <div v-if="activeTab === 'docs'" :style="{ flex: 1, display: 'flex', flexDirection: 'column', gap: '14px', overflow: 'hidden' }">
      <div :style="{ display: 'flex', gap: '10px', alignItems: 'center' }">
        <div :style="{ position: 'relative', flex: 1, maxWidth: '360px' }">
          <Search :size="15" :style="{ position: 'absolute', left: '10px', top: '9px', color: C.textMute, pointerEvents: 'none' }" />
          <input :value="keyword" @input="(e: any) => setKeyword(e.target.value)"
            placeholder="搜索文档标题/内容…"
            :style="{ width: '100%', padding: '7px 10px 7px 30px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '6px', background: C.panel, color: C.text }" />
        </div>
        <el-select :model-value="collectionFilter" filterable placeholder="全部集合" :style="{ width: '160px' }" @change="(v: string) => setCollectionFilter(v)">
          <el-option label="全部集合" :value="ALL_COLLECTIONS" />
          <el-option v-for="c in collections" :key="c" :label="c" :value="c" />
        </el-select>
        <button :style="{ display: 'flex', alignItems: 'center', gap: '4px', padding: '7px 10px', border: `1px solid ${C.border}`, borderRadius: '6px', background: C.panel, color: C.textDim, cursor: 'pointer', fontSize: '13px' }" @click="load">
          <RotateCw :size="14" />刷新
        </button>
      </div>

      <!-- states -->
      <div v-if="loading" :style="{ textAlign: 'center', padding: '40px', color: C.textMute }">加载中…</div>
      <div v-else-if="loadError" :style="{ textAlign: 'center', padding: '40px', color: C.danger, display: 'flex', flexDirection: 'column', gap: '12px', alignItems: 'center' }">
        <AlertTriangle :size="18" /><span :style="{ fontSize: '13px' }">{{ loadError }}</span>
        <button @click="load" :style="{ padding: '6px 16px', border: `1px solid ${C.border}`, borderRadius: '6px', background: C.panel, color: C.text, cursor: 'pointer', fontSize: '12px' }">重试</button>
      </div>
      <div v-else-if="items.length === 0" :style="{ textAlign: 'center', padding: '60px 20px', color: C.textMute, fontSize: '14px', background: C.panelAlt, borderRadius: '8px' }">
        暂无知识文档，点击右上角「上传文档」开始。
      </div>
      <div v-else :style="{ flex: 1, overflow: 'auto', border: `1px solid ${C.border}`, borderRadius: '8px', background: C.panel }">
        <div v-for="doc in items" :key="doc.docId"
          :style="{ padding: '13px 16px', borderBottom: `1px solid ${C.border}`, display: 'flex', alignItems: 'center', gap: '12px', cursor: 'pointer', transition: 'background 0.12s' }"
          @click="openDetail(doc)"
          @mouseenter="(e: MouseEvent) => (e.currentTarget as HTMLElement).style.background = C.panelAlt"
          @mouseleave="(e: MouseEvent) => (e.currentTarget as HTMLElement).style.background = 'transparent'">
          <FileText :size="16" :style="{ color: C.accent, flexShrink: 0 }" />
          <div :style="{ flex: 1, overflow: 'hidden' }">
            <div :style="{ display: 'flex', alignItems: 'center', gap: '8px' }">
              <span :style="{ fontSize: '14px', fontWeight: 600, color: C.text, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }">{{ doc.title }}</span>
              <span :style="{ fontSize: '11px', color: C.accent, background: C.accentSoft, padding: '2px 7px', borderRadius: '4px', flexShrink: 0 }">{{ doc.collection }}</span>
              <span :style="{ fontSize: '11px', color: C.textDim, flexShrink: 0 }">{{ doc.mountLabel }}</span>
            </div>
            <div v-if="doc.summary" :style="{ fontSize: '12px', color: C.textMute, marginTop: '3px', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }">{{ doc.summary }}</div>
          </div>
          <div :style="{ display: 'flex', gap: '10px', alignItems: 'center', flexShrink: 0 }">
            <span :style="{ fontSize: '11px', color: C.textMute }">{{ doc.chunkCount }} 片段</span>
            <span :style="{ fontSize: '11px', color: C.textMute }">{{ formatRelativeTime(doc.updatedAt) }}</span>
            <ChevronRight :size="14" :style="{ color: C.textFaint }" />
            <button :style="{ border: 'none', background: 'none', cursor: 'pointer', color: C.danger, opacity: deleting === doc.docId ? 0.5 : 1, padding: '4px' }"
              :disabled="deleting === doc.docId" @click.stop="handleDelete(doc)">
              <Trash2 :size="14" />
            </button>
          </div>
        </div>
      </div>

      <div v-if="totalElements > pageSize" :style="{ display: 'flex', justifyContent: 'flex-end' }">
        <el-pagination background layout="total, sizes, prev, pager, next"
          :total="totalElements" :current-page="page" :page-size="pageSize"
          :page-sizes="[10, 20, 50, 100]" @current-change="setPage" @size-change="setPageSize" />
      </div>
    </div>

    <!-- ===== 召回测试 Tab ===== -->
    <div v-if="activeTab === 'retrieval'" :style="{ flex: 1, display: 'flex', flexDirection: 'column', gap: '14px', overflow: 'auto' }">
      <div :style="{ padding: '10px 14px', borderRadius: '8px', background: C.amberSoft, color: C.amber, fontSize: '12px', display: 'flex', gap: '8px', alignItems: 'flex-start' }">
        <AlertTriangle :size="14" :style="{ flexShrink: 0, marginTop: '1px' }" /><span>{{ MOCK_BANNER_TEXT }}</span>
      </div>
      <div :style="{ display: 'flex', gap: '10px', alignItems: 'center', flexWrap: 'wrap' }">
        <input v-model="retrievalQuery" @keydown.enter="doRetrievalSearch" placeholder="输入检索 query，回车搜索"
          :style="{ flex: 1, minWidth: '260px', padding: '10px 14px', fontSize: '14px', border: `1px solid ${C.border}`, borderRadius: '8px', background: C.panel, color: C.text }" />
        <el-select v-model="retrievalCollection" filterable placeholder="全部集合" :style="{ width: '150px' }">
          <el-option label="全部集合" :value="ALL_COLLECTIONS" />
          <el-option v-for="c in collections" :key="c" :label="c" :value="c" />
        </el-select>
        <label :style="{ fontSize: '12px', color: C.textDim, display: 'flex', alignItems: 'center', gap: '4px' }">
          topK<input v-model.number="retrievalTopK" type="number" min="1" max="50"
            :style="{ width: '52px', padding: '6px 8px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '6px', background: C.panel, color: C.text }" />
        </label>
        <label :style="{ fontSize: '12px', color: C.textDim, display: 'flex', alignItems: 'center', gap: '4px' }">
          minScore<input v-model.number="retrievalMinScore" type="number" min="0" max="1" step="0.01"
            :style="{ width: '60px', padding: '6px 8px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '6px', background: C.panel, color: C.text }" />
        </label>
        <button @click="doRetrievalSearch" :disabled="searching || !retrievalQuery.trim()"
          :style="{ padding: '10px 24px', borderRadius: '8px', fontSize: '14px', fontWeight: 600, border: 'none', background: C.accent, color: C.onDark, cursor: (!retrievalQuery.trim() || searching) ? 'not-allowed' : 'pointer', opacity: (!retrievalQuery.trim() || searching) ? 0.5 : 1 }">
          搜索
        </button>
      </div>

      <div v-if="retrievalError" :style="{ padding: '10px 14px', borderRadius: '6px', background: C.dangerSoft, color: C.danger, fontSize: '12px', display: 'flex', gap: '8px', alignItems: 'center' }">
        <AlertTriangle :size="14" />{{ retrievalError }}
      </div>
      <div v-if="searching" :style="{ textAlign: 'center', padding: '60px', color: C.textMute }">检索中…</div>
      <div v-else-if="!searched" :style="{ textAlign: 'center', padding: '40px 20px', color: C.textMute }">
        <div :style="{ fontSize: '14px' }">输入 query 开始召回测试</div>
        <div :style="{ fontSize: '12px', marginTop: '6px', color: C.textFaint }">三种模式同时运行，方便对比召回差异</div>
      </div>
      <div v-else :style="{ flex: 1, overflow: 'auto', display: 'grid', gridTemplateColumns: 'repeat(3, minmax(220px, 1fr))', gap: '12px' }">
        <div v-for="col in [
          { key: 'v', label: '纯向量', desc: 'VECTOR_ONLY', results: resultsVector },
          { key: 'h', label: '混合', desc: '向量+BM25', results: resultsHybrid },
          { key: 'r', label: '混合+重排', desc: 'Rerank', results: resultsRerank },
        ]" :key="col.key" :style="{ display: 'flex', flexDirection: 'column', gap: '8px' }">
          <div :style="{ fontSize: '13px', fontWeight: 700, color: C.text, padding: '8px 12px', borderRadius: '6px', background: C.panelAlt, textAlign: 'center' }">
            {{ col.label }} <span :style="{ fontSize: '11px', color: C.textMute, fontWeight: 400 }">{{ col.desc }} ({{ col.results.length }})</span>
          </div>
          <div v-if="col.results.length === 0" :style="{ padding: '20px', textAlign: 'center', color: C.textMute, fontSize: '12px' }">无结果</div>
          <div v-for="(r, i) in col.results" :key="col.key + r.id"
            :style="{ padding: '10px 12px', borderRadius: '6px', background: resultBg(i), border: `1px solid ${C.border}`, display: 'flex', flexDirection: 'column', gap: '6px' }">
            <div :style="{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }">
              <span :style="{ fontSize: '11px', fontWeight: 600, color: scoreColor(r.score) }">score: {{ formatScore(r.score) }}</span>
              <span :style="{ fontSize: '10px', color: C.textMute, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }">{{ r.sourceUri || r.docId }}</span>
            </div>
            <div :style="{ height: '3px', borderRadius: '2px', background: C.border }">
              <div :style="{ height: '100%', borderRadius: '2px', width: scoreBarW(r.score), background: scoreColor(r.score) }" />
            </div>
            <div :style="{ fontSize: '12px', color: C.text, lineHeight: 1.5, maxHeight: '120px', overflow: 'auto' }">{{ r.content }}</div>
          </div>
        </div>
      </div>
    </div>

    <!-- ===== 设置 Tab ===== -->
    <div v-if="activeTab === 'settings'" :style="{ flex: 1, display: 'flex', flexDirection: 'column', gap: '16px', overflow: 'auto' }">
      <div v-if="isMockMode !== null" :style="{ padding: '12px 16px', borderRadius: '8px', border: `1px solid ${isMockMode ? C.amber + '50' : C.accentStrong + '40'}`, background: isMockMode ? C.amberSoft : C.accentSoft, display: 'flex', alignItems: 'center', gap: '10px' }">
        <Activity :size="16" :style="{ color: isMockMode ? C.amber : C.accentStrong, flexShrink: 0 }" />
        <div>
          <div :style="{ fontSize: '13px', fontWeight: 600, color: isMockMode ? C.amber : C.accentStrong }">{{ isMockMode ? 'Mock 模式' : '实体向量服务已就绪' }}</div>
          <div :style="{ fontSize: '12px', color: isMockMode ? C.amber : C.accentStrong, opacity: 0.8, marginTop: '2px' }">{{ isMockMode ? '当前使用模拟向量，适合链路验证。接入真实 BGE Embedder 后语义相关度将大幅提升。' : '所有向量组件已正常加载，检索结果为真实语义相关度。' }}</div>
        </div>
      </div>
      <div v-if="healthLoading" :style="{ color: C.textMute, fontSize: '13px' }">加载配置中…</div>
      <div v-else-if="healthError" :style="{ padding: '14px', borderRadius: '8px', background: C.dangerSoft, color: C.danger, fontSize: '13px', display: 'flex', gap: '8px', alignItems: 'center' }">
        <AlertTriangle :size="14" />{{ healthError }}
        <button @click="fetchHealth" :style="{ marginLeft: 'auto', border: 'none', background: 'none', color: C.danger, cursor: 'pointer', fontSize: '12px' }">重试</button>
      </div>
      <template v-else-if="health">
        <div :style="{ fontSize: '11px', fontWeight: 600, color: C.textMute, textTransform: 'uppercase', letterSpacing: '0.06em' }">组件状态</div>
        <div :style="{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(175px, 1fr))', gap: '10px' }">
          <div v-for="c in [{ label: 'Embedding', ok: health.embedderReady },{ label: '向量库', ok: health.vectorStoreReady },{ label: 'BM25 词法检索', ok: health.lexicalReady },{ label: '重排 Reranker', ok: health.rerankerReady }]" :key="c.label"
            :style="{ padding: '12px 14px', borderRadius: '8px', border: `1px solid ${c.ok ? C.accentStrong + '30' : C.danger + '30'}`, background: c.ok ? C.accentSoft : C.dangerSoft, display: 'flex', alignItems: 'center', gap: '10px' }">
            <span :style="{ fontSize: '16px', fontWeight: 700, color: c.ok ? C.accentStrong : C.danger }">{{ c.ok ? '✓' : '✗' }}</span>
            <div>
              <div :style="{ fontSize: '12px', fontWeight: 600, color: c.ok ? C.accentStrong : C.danger }">{{ c.label }}</div>
              <div :style="{ fontSize: '11px', color: c.ok ? C.accentStrong : C.danger, opacity: 0.7 }">{{ c.ok ? '就绪' : '不可用' }}</div>
            </div>
          </div>
        </div>
        <div :style="{ padding: '14px 16px', borderRadius: '8px', border: `1px solid ${C.border}`, background: C.panel }">
          <div :style="{ fontSize: '11px', color: C.textMute, marginBottom: '6px' }">Provider / 模型信息</div>
          <code :style="{ fontSize: '13px', color: C.accent, wordBreak: 'break-all' }">{{ health.providerInfo }}</code>
        </div>
      </template>
      <div :style="{ fontSize: '11px', fontWeight: 600, color: C.textMute, textTransform: 'uppercase', letterSpacing: '0.06em', marginTop: '4px' }">配置概览</div>
      <div :style="{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(230px, 1fr))', gap: '12px' }">
        <div v-for="item in [{ icon: Package, title: '支持格式', value: 'MD / TXT / PDF / HTML', desc: '支持文件拖拽、多文件批量上传，以及直接粘贴 Markdown/HTML 富文本。' },{ icon: FlaskConical, title: '检索模式', value: '纯向量 / 混合 / 混合+重排', desc: '召回测试页三列同时对比，便于调参判断不同模式的召回差异。' },{ icon: Cpu, title: '参数范围', value: 'topK 1–50，minScore 0–1', desc: '前端提交前做范围 clamp，后端保留二次校验。' },{ icon: Activity, title: '解析结果字段', value: 'status / format / parsedChars', desc: '上传后展示解析状态、字符数、片段数和失败原因。' }]" :key="item.title"
          :style="{ padding: '16px', borderRadius: '10px', border: `1px solid ${C.border}`, background: C.panel }">
          <div :style="{ display: 'flex', alignItems: 'center', gap: '7px', marginBottom: '7px' }">
            <component :is="item.icon" :size="13" :style="{ color: C.accent }" /><span :style="{ fontSize: '11px', color: C.textMute }">{{ item.title }}</span>
          </div>
          <div :style="{ fontSize: '15px', fontWeight: 700, color: C.text, marginBottom: '6px' }">{{ item.value }}</div>
          <div :style="{ fontSize: '12px', color: C.textDim, lineHeight: 1.6 }">{{ item.desc }}</div>
        </div>
      </div>
    </div>
  </div>

  <!-- ===== Right Drawer ===== -->
  <Teleport to="body">
    <Transition name="rag-drawer">
      <div v-if="drawerMode"
        :style="{ position: 'fixed', inset: 0, zIndex: 60, display: 'flex', justifyContent: 'flex-end' }">
        <div :style="{ position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.18)' }" @click="closeDrawer" />
        <div :style="{ position: 'relative', width: '480px', maxWidth: '90vw', height: '100%', background: C.panel, boxShadow: '-4px 0 24px rgba(0,0,0,0.10)', display: 'flex', flexDirection: 'column', overflow: 'hidden' }">
          <div :style="{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '18px 20px', borderBottom: `1px solid ${C.border}`, flexShrink: 0 }">
            <h3 :style="{ margin: 0, fontSize: '16px', fontWeight: 600, color: C.text }">
              {{ drawerMode === 'upload' ? '上传文档' : (selectedDoc?.title || '文档详情') }}
            </h3>
            <button :style="{ border: 'none', background: 'none', cursor: 'pointer', color: C.textMute, padding: '4px', borderRadius: '4px' }" @click="closeDrawer">
              <X :size="18" />
            </button>
          </div>

          <!-- Upload form -->
          <div v-if="drawerMode === 'upload'" :style="{ flex: 1, overflow: 'auto', padding: '20px', display: 'flex', flexDirection: 'column', gap: '14px' }">
            <input ref="fileInput" type="file" multiple accept=".md,.txt,.pdf,.html,.htm" hidden @change="onFileChange" />
            <div :style="{ padding: '18px', borderRadius: '8px', border: `1px dashed ${dragging ? C.accent : C.borderStrong}`, background: dragging ? C.accentSoft : C.panelAlt, display: 'flex', alignItems: 'center', gap: '12px', cursor: 'pointer', transition: 'all 0.15s' }"
              @click="onPickFile" @dragover.prevent="dragging = true" @dragleave.prevent="dragging = false" @drop.prevent="onDrop">
              <FileUp :size="22" :style="{ color: C.accent, flexShrink: 0 }" />
              <div>
                <div :style="{ fontSize: '13px', fontWeight: 600, color: C.text }">点击选择或拖拽文件</div>
                <div :style="{ fontSize: '12px', color: C.textMute, marginTop: '3px' }">支持 .md / .txt / .pdf / .html，可多选</div>
              </div>
            </div>
            <div v-if="selectedFiles.length > 0" :style="{ display: 'flex', flexDirection: 'column', gap: '6px' }">
              <div v-for="(f, i) in selectedFiles" :key="i"
                :style="{ display: 'flex', alignItems: 'center', gap: '8px', padding: '8px 10px', borderRadius: '6px', background: C.panelAlt, border: `1px solid ${C.border}` }">
                <FileText :size="14" :style="{ color: C.accent, flexShrink: 0 }" />
                <span :style="{ flex: 1, fontSize: '13px', color: C.text, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }">{{ f.name }}</span>
                <span :style="{ fontSize: '11px', color: C.textMute }">{{ (f.size / 1024).toFixed(0) }} KB</span>
                <button :style="{ border: 'none', background: 'none', cursor: 'pointer', color: C.textMute, padding: '2px' }" @click.stop="removeFile(i)"><X :size="13" /></button>
              </div>
            </div>

            <div v-if="selectedFiles.length <= 1">
              <label :style="{ fontSize: '12px', color: C.textDim, display: 'block', marginBottom: '5px' }">标题（选填，默认取文件名或首行）</label>
              <input v-model="uploadTitle" placeholder="自动从文件名提取"
                :style="{ width: '100%', padding: '8px 10px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '6px', background: C.panel, color: C.text }" />
            </div>
            <div>
              <label :style="{ fontSize: '12px', color: C.textDim, display: 'block', marginBottom: '5px' }">所属集合（用于分组，留空使用 default）</label>
              <el-select v-model="uploadCollection" filterable allow-create default-first-option placeholder="default" :style="{ width: '100%' }">
                <el-option label="default（默认集合）" value="default" />
                <el-option v-for="c in collections" :key="c" :label="c" :value="c" />
              </el-select>
            </div>
            <div v-if="selectedFiles.length === 0">
              <label :style="{ fontSize: '12px', color: C.textDim, display: 'block', marginBottom: '5px' }">或粘贴文本内容</label>
              <textarea v-model="uploadContent" placeholder="粘贴 Markdown / 纯文本 / HTML 富文本内容…"
                :style="{ width: '100%', padding: '10px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '6px', background: C.panel, color: C.text, minHeight: '160px', resize: 'vertical', fontFamily: 'monospace', boxSizing: 'border-box' }" />
            </div>

            <!-- Parse log -->
            <div v-if="uploadResults.length > 0" :style="{ display: 'flex', flexDirection: 'column', gap: '8px' }">
              <div :style="{ fontSize: '12px', fontWeight: 600, color: C.textMute }">解析日志</div>
              <div v-for="r in uploadResults" :key="r.name"
                :style="{ padding: '10px 12px', borderRadius: '6px', background: r.error || r.result?.status === 'failed' ? C.dangerSoft : C.accentSoft, border: `1px solid ${r.error || r.result?.status === 'failed' ? C.danger + '30' : C.accentStrong + '30'}` }">
                <div :style="{ display: 'flex', alignItems: 'center', gap: '6px', marginBottom: '4px' }">
                  <component :is="r.error || r.result?.status === 'failed' ? AlertTriangle : CheckCircle2" :size="13" :style="{ color: r.error || r.result?.status === 'failed' ? C.danger : C.accentStrong }" />
                  <span :style="{ fontSize: '12px', fontWeight: 600, color: r.error || r.result?.status === 'failed' ? C.danger : C.accentStrong }">{{ r.name }}</span>
                </div>
                <div v-if="r.error" :style="{ fontSize: '12px', color: C.danger }">{{ r.error }}</div>
                <template v-else-if="r.result">
                  <div :style="{ fontSize: '12px', color: C.textDim, lineHeight: 1.7 }">
                    <div>状态：{{ r.result.status || 'success' }} · 格式：{{ r.result.format || '-' }}</div>
                    <div>片段：{{ r.result.chunks }} · 已向量化：{{ r.result.embedded }} · 字符数：{{ r.result.parsedChars ?? '-' }}</div>
                    <div v-if="r.result.failures?.length" :style="{ color: C.danger }">失败：{{ r.result.failures.join('；') }}</div>
                    <div :style="{ fontSize: '11px', color: C.textMute, marginTop: '2px' }">docId: {{ r.result.docId }}</div>
                  </div>
                </template>
              </div>
            </div>
          </div>

          <!-- Upload footer -->
          <div v-if="drawerMode === 'upload'" :style="{ padding: '14px 20px', borderTop: `1px solid ${C.border}`, display: 'flex', justifyContent: 'flex-end', gap: '8px', flexShrink: 0 }">
            <button :style="{ padding: '8px 16px', borderRadius: '6px', fontSize: '13px', border: `1px solid ${C.border}`, background: C.panel, color: C.textDim, cursor: 'pointer' }" @click="closeDrawer">取消</button>
            <button @click="handleUpload" :disabled="uploadDisabled"
              :style="{ padding: '8px 20px', borderRadius: '6px', fontSize: '13px', fontWeight: 600, border: 'none', background: C.accent, color: C.onDark, cursor: uploadDisabled ? 'not-allowed' : 'pointer', opacity: uploadDisabled ? 0.5 : 1, display: 'flex', alignItems: 'center', gap: '6px' }">
              <Upload :size="14" />{{ uploading ? '解析中…' : '上传解析' }}
            </button>
          </div>

          <!-- Doc detail -->
          <div v-if="drawerMode === 'detail' && selectedDoc" :style="{ flex: 1, overflow: 'auto', padding: '20px', display: 'flex', flexDirection: 'column', gap: '16px' }">
            <div :style="{ display: 'flex', gap: '8px', flexWrap: 'wrap' }">
              <span :style="{ fontSize: '11px', color: C.accent, background: C.accentSoft, padding: '3px 10px', borderRadius: '4px' }">{{ selectedDoc.collection }}</span>
              <span :style="{ fontSize: '11px', color: C.textDim, background: C.panelAlt, padding: '3px 10px', borderRadius: '4px' }">{{ selectedDoc.mountLabel }}</span>
              <span :style="{ fontSize: '11px', color: C.textDim, background: C.panelAlt, padding: '3px 10px', borderRadius: '4px' }">{{ selectedDoc.chunkCount }} 片段</span>
              <span :style="{ fontSize: '11px', color: C.textDim, background: C.panelAlt, padding: '3px 10px', borderRadius: '4px' }">{{ formatRelativeTime(selectedDoc.updatedAt) }}</span>
            </div>
            <div :style="{ padding: '12px', borderRadius: '6px', background: C.panelAlt, fontSize: '12px', color: C.textDim, lineHeight: 1.8 }">
              <div><span :style="{ color: C.textMute }">docId: </span>{{ selectedDoc.docId }}</div>
              <div v-if="selectedDoc.sourceUri"><span :style="{ color: C.textMute }">来源: </span>{{ selectedDoc.sourceUri }}</div>
              <div v-if="selectedDoc.sourceHint"><span :style="{ color: C.textMute }">提示: </span>{{ selectedDoc.sourceHint }}</div>
            </div>
            <div>
              <div :style="{ fontSize: '12px', fontWeight: 600, color: C.textMute, marginBottom: '8px' }">摘要 / 内容预览</div>
              <div class="rag-md" v-html="renderMarkdown(selectedDoc.summary || '')"
                :style="{ fontSize: '13px', color: C.text, lineHeight: 1.7, padding: '14px', borderRadius: '6px', background: C.panelAlt, border: `1px solid ${C.border}` }" />
              <div :style="{ fontSize: '11px', color: C.textFaint, marginTop: '8px' }">完整片段内容需后端补充列表接口返回 chunk 数据。</div>
            </div>
          </div>
          <div v-if="drawerMode === 'detail' && selectedDoc" :style="{ padding: '14px 20px', borderTop: `1px solid ${C.border}`, display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexShrink: 0 }">
            <button :style="{ display: 'flex', alignItems: 'center', gap: '6px', padding: '7px 14px', borderRadius: '6px', fontSize: '13px', border: 'none', background: C.dangerSoft, color: C.danger, cursor: 'pointer' }"
              :disabled="deleting === selectedDoc.docId" @click="handleDelete(selectedDoc)">
              <Trash2 :size="13" />{{ deleting === selectedDoc.docId ? '删除中…' : '删除文档' }}
            </button>
            <button :style="{ padding: '7px 16px', borderRadius: '6px', fontSize: '13px', border: `1px solid ${C.border}`, background: C.panel, color: C.textDim, cursor: 'pointer' }" @click="closeDrawer">关闭</button>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.rag-drawer-enter-active, .rag-drawer-leave-active { transition: opacity 0.2s; }
.rag-drawer-enter-from, .rag-drawer-leave-to { opacity: 0; }
.rag-drawer-enter-active :deep(.rag-panel), .rag-drawer-leave-active :deep(.rag-panel) { transition: transform 0.2s ease; }
.rag-drawer-enter-from :deep(.rag-panel), .rag-drawer-leave-to :deep(.rag-panel) { transform: translateX(100%); }
.rag-md :deep(h1), .rag-md :deep(h2), .rag-md :deep(h3) { margin: .6em 0 .3em; font-weight: 600; }
.rag-md :deep(p) { margin: .3em 0; }
.rag-md :deep(ul), .rag-md :deep(ol) { padding-left: 1.4em; margin: .3em 0; }
.rag-md :deep(code) { background: rgba(0,0,0,.06); padding: 1px 5px; border-radius: 3px; font-size: .9em; }
.rag-md :deep(pre) { background: rgba(0,0,0,.05); padding: 10px; border-radius: 6px; overflow-x: auto; }
.rag-md :deep(blockquote) { border-left: 3px solid rgba(0,0,0,.15); padding-left: 10px; color: #666; margin: .3em 0; }
</style>

