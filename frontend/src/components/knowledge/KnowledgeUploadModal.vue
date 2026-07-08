<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { C } from '@/theme/colors'
import { Z } from '@/constants/zIndex'
import { uploadKnowledgeFile, uploadKnowledge, retrieveTest, uploadKnowledgeFileAsync, uploadKnowledgeAsync, pollIngestStatus, type KnowledgeIngestJob } from '@/api/knowledgeApi'
import type { KnowledgeUploadResult, KnowledgeRetrieveHit } from '@/types/knowledge'
import {
  X, FileUp, FileText, Settings, CheckCircle2, AlertTriangle,
  Upload, ChevronLeft, ChevronRight, Eye, Trash2, Plus,
  Zap, Cpu, Activity, FlaskConical, Package,
} from 'lucide-vue-next'

const props = defineProps<{
  visible: boolean
  directory: string
  collections?: string[]
  activeCollection?: string
}>()

const emit = defineEmits<{
  (e: 'update:visible', v: boolean): void
  (e: 'done'): void
}>()

// ── Step state ──
const step = ref(1)
const MAX_STEP = 3

// ── Step 1: Data source ──
const selectedFiles = ref<File[]>([])
const textContent = ref('')
const titleInput = ref('')
const collectionInput = ref(props.activeCollection || 'default')
const fileInput = ref<HTMLInputElement | null>(null)
const dragging = ref(false)
const isTextMode = ref(false)

function onPickFile() { fileInput.value?.click() }
function addFiles(files: FileList | null) {
  if (!files) return
  const list = Array.from(files)
  selectedFiles.value = [...selectedFiles.value, ...list]
  if (list.length === 1 && !titleInput.value.trim()) {
    titleInput.value = list[0].name.replace(/\.[^.]+$/, '')
  }
  if (fileInput.value) fileInput.value.value = ''
}
function removeFile(i: number) { selectedFiles.value = selectedFiles.value.filter((_, idx) => idx !== i) }
function onFileChange(e: Event) { addFiles((e.target as HTMLInputElement).files) }
function onDrop(e: DragEvent) { dragging.value = false; addFiles(e.dataTransfer?.files ?? null) }

const step1Valid = computed(() =>
  isTextMode.value ? textContent.value.trim().length > 0 : selectedFiles.value.length > 0
)

// ── Step 2: Chunk settings ──
type ChunkMode = 'general' | 'parent_child'
const chunkMode = ref<ChunkMode>('general')
const delimiter = ref('\\n\\n')
const maxChunkLength = ref(1024)
const chunkOverlap = ref(50)
const replaceWhitespace = ref(true)
const removeUrls = ref(true)

/** 父子分段子设置 */
const parentDelimiter = ref('\\n\\n')
const parentMaxLength = ref(2048)
const parentMode = ref<'paragraph' | 'full_doc'>('paragraph')
const childDelimiter = ref('\\n')
const childMaxLength = ref(512)

// ── Chunk preview ──
const previewing = ref(false)
const previewChunks = ref<string[]>([])
const previewError = ref('')

async function doPreview() {
  previewing.value = true; previewError.value = ''; previewChunks.value = []
  try {
    // 拿前 5000 字符 + 当前参数发给后端，后端 dry-run 切块并返回文本数组
    const sample = textContent.value.slice(0, 5000)
    if (!sample.trim()) {
      previewError.value = '没有可预览的内容，请先在数据源输入文本'
      return
    }
    // 目前后端没有独立的 chunk-preview 端点，复用 retrieveTest 不合语义。
    // 这里用前端本地模拟切块，展现切分效果。
    previewChunks.value = simulateChunk(sample)
  } catch (e: any) {
    previewError.value = e.message || '预览失败'
  } finally { previewing.value = false }
}

function simulateChunk(text: string): string[] {
  const delim = delimiter.value.replace(/\\n/g, '\n').replace(/\\t/g, '\t')
  const maxLen = maxChunkLength.value
  const overlap = chunkOverlap.value
  let cleaned = text
  if (replaceWhitespace.value) {
    cleaned = cleaned.replace(/\n{3,}/g, '\n\n').replace(/ {2,}/g, ' ').replace(/[\t\f]/g, ' ')
  }
  if (removeUrls.value) {
    cleaned = cleaned.replace(/https?:\/\/\S+/g, '').replace(/[\w.-]+@[\w.-]+\.\w+/g, '')
  }
  // 按分隔符先分段
  const segments = cleaned.split(delim).filter(Boolean)
  const chunks: string[] = []
  let current = ''
  for (const seg of segments) {
    if ((current + delim + seg).length > maxLen && current) {
      chunks.push(current)
      // overlap: take last N chars
      if (overlap > 0) current = current.slice(-overlap)
      else current = ''
    }
    current = current ? current + delim + seg : seg
  }
  if (current) chunks.push(current)
  return chunks.slice(0, 20) // 最多展示 20 个
}

// ── Step 3: Index & Process ──
const indexMode = ref<'high_quality' | 'economic'>('high_quality')
const embeddingProvider = ref('bge')
const embeddingModel = ref('bge-m3')
const retrievalMode = ref<'vector' | 'fulltext' | 'hybrid'>('hybrid')
const rerankEnabled = ref(false)
const topK = ref(3)
const scoreThreshold = ref(0.5)
const vectorWeight = ref(0.7)
const bm25Weight = ref(0.3)

// ── Upload process ──
const uploading = ref(false)
const uploadProgress = ref(0)
const uploadResults = ref<{ name: string; result: KnowledgeUploadResult | null; error?: string }[]>([])
const allDone = ref(false)
// 页级 OCR 进度描述(异步摄入)
const progressStage = ref('')

async function doUpload() {
  if (!props.directory) { ElMessage.error('请先选择工作空间'); return }
  uploading.value = true; uploadProgress.value = 0; uploadResults.value = []; allDone.value = false
  progressStage.value = ''

  try {
    if (isTextMode.value) {
      progressStage.value = '提交中'
      const jobId = await uploadKnowledgeAsync({
        directory: props.directory,
        title: titleInput.value || undefined,
        content: textContent.value,
        collection: collectionInput.value || 'default',
      })
      const job = await pollIngestStatus(jobId, (j: KnowledgeIngestJob) => {
        uploadProgress.value = j.percent
        progressStage.value = j.stage
      })
      uploadResults.value = [{ name: titleInput.value || '文本', result: job.result || null, error: job.status === 'failed' ? (job.error || undefined) : undefined }]
      uploadProgress.value = 100
    } else {
      const results: typeof uploadResults.value = []
      const total = selectedFiles.value.length
      for (let i = 0; i < total; i++) {
        const file = selectedFiles.value[i]
        progressStage.value = `文件 ${i + 1}/${total}: ${file.name}`
        try {
          const jobId = await uploadKnowledgeFileAsync(
            props.directory, file,
            total === 1 ? titleInput.value || undefined : undefined,
            collectionInput.value || 'default'
          )
          const job = await pollIngestStatus(jobId, (j: KnowledgeIngestJob) => {
            // 单文件进度映射到整体:当前文件占 1/total
            const fileFraction = j.percent / 100
            uploadProgress.value = Math.round(((i + fileFraction) / total) * 100)
            progressStage.value = `文件 ${i + 1}/${total} · ${j.stage}`
          })
          results.push({ name: file.name, result: job.result || null, error: job.status === 'failed' ? (job.error || undefined) : undefined })
        } catch (e: any) {
          results.push({ name: file.name, result: null, error: e.message || '上传失败' })
        }
        uploadProgress.value = Math.round(((i + 1) / total) * 100)
      }
      uploadResults.value = results
    }
    allDone.value = true
    progressStage.value = ''
    const ok = uploadResults.value.filter(r => r.result && r.result.status !== 'failed').length
    if (ok === uploadResults.value.length) ElMessage.success(`已上传 ${uploadResults.value.length} 个文档`)
    else ElMessage.warning(`${ok}/${uploadResults.value.length} 个文档上传成功`)
  } catch (e: any) {
    ElMessage.error('上传失败: ' + (e.message || '未知'))
  } finally { uploading.value = false }
}

// ── Navigation ──
function next() { if (step.value < MAX_STEP) step.value++ }
function prev() { if (step.value > 1) step.value-- }
function close() { emit('update:visible', false) }
function handleDone() {
  emit('done')
  close()
}

// ── Reset on close ──
watch(() => props.visible, (v) => {
  if (v) return
  // delay reset so transition completes
  setTimeout(() => {
    step.value = 1
    selectedFiles.value = []
    textContent.value = ''
    titleInput.value = ''
    collectionInput.value = props.activeCollection || 'default'
    uploadResults.value = []
    uploadProgress.value = 0
    allDone.value = false
    isTextMode.value = false
  }, 200)
})

const stepTitles = ['选择数据源', '文本分段与清洗', '处理并完成']

/** 进度百分比文本 */
const progressText = computed(() => {
  if (!allDone.value && !uploading.value) return ''
  if (uploading.value) return `${uploadProgress.value}%`
  const ok = uploadResults.value.filter(r => r.result && r.result.status !== 'failed').length
  return `已完成 ${ok}/${uploadResults.value.length}`
})
</script>

<template>
  <Teleport to="body">
    <Transition name="kum-fade">
      <div v-if="visible"
        :style="{ position: 'fixed', inset: 0, zIndex: Z.modalOverModal, display: 'flex', alignItems: 'center', justifyContent: 'center' }">
        <!-- Backdrop -->
        <div :style="{ position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.25)' }" @click="close" />

        <!-- Modal -->
        <div :style="{
          position: 'relative', width: '720px', maxWidth: '94vw', maxHeight: '85vh',
          background: C.panel, borderRadius: '14px', boxShadow: '0 24px 60px rgba(0,0,0,0.18)',
          display: 'flex', flexDirection: 'column', overflow: 'hidden',
        }">
          <!-- Header -->
          <div :style="{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '18px 24px', borderBottom: `1px solid ${C.border}`, flexShrink: 0 }">
            <h3 :style="{ margin: 0, fontSize: '17px', fontWeight: 700, color: C.text }">上传文档至知识库</h3>
            <button :style="{ border: 'none', background: 'none', cursor: 'pointer', color: C.textMute, padding: '4px', borderRadius: '6px' }"
              @click="close"><X :size="20" /></button>
          </div>

          <!-- Step indicators -->
          <div :style="{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 0, padding: '18px 24px 8px', flexShrink: 0 }">
            <template v-for="(title, idx) in stepTitles" :key="idx">
              <div :style="{ display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer' }"
                @click="step = idx + 1">
                <div :style="{
                  width: '30px', height: '30px', borderRadius: '50%',
                  background: step === idx + 1 ? C.accent : step > idx + 1 ? C.accentSoft : C.panelAlt,
                  color: step === idx + 1 ? C.onDark : step > idx + 1 ? C.accentStrong : C.textMute,
                  border: step > idx + 1 ? `2px solid ${C.accent}` : step === idx + 1 ? 'none' : `2px solid ${C.borderStrong}`,
                  display: 'flex', alignItems: 'center', justifyContent: 'center',
                  fontSize: '13px', fontWeight: 700, transition: 'all 0.2s',
                }">
                  <template v-if="step > idx + 1"><CheckCircle2 :size="16" /></template>
                  <template v-else>{{ idx + 1 }}</template>
                </div>
                <span :style="{ fontSize: '13px', fontWeight: step === idx + 1 ? 700 : 500, color: step === idx + 1 ? C.text : C.textMute, transition: 'color 0.2s' }">
                  {{ title }}
                </span>
              </div>
              <div v-if="idx < stepTitles.length - 1"
                :style="{ width: '48px', height: '2px', margin: '0 10px', background: step > idx + 1 ? C.accent : C.borderStrong, borderRadius: '1px', transition: 'background 0.3s' }" />
            </template>
          </div>

          <!-- Body -->
          <div :style="{ flex: 1, overflow: 'auto', padding: '20px 24px 8px', minHeight: 0 }">

            <!-- ═══ Step 1: Data source ═══ -->
            <div v-show="step === 1" :style="{ display: 'flex', flexDirection: 'column', gap: '16px' }">
              <!-- Tab: file / text -->
              <div :style="{ display: 'flex', gap: 0, borderBottom: `1px solid ${C.border}` }">
                <button :style="{
                  padding: '8px 20px', fontSize: '13px', fontWeight: 500, border: 'none',
                  background: 'transparent', cursor: 'pointer',
                  color: !isTextMode ? C.accent : C.textDim,
                  borderBottom: !isTextMode ? `2px solid ${C.accent}` : '2px solid transparent',
                }" @click="isTextMode = false">文件上传</button>
                <button :style="{
                  padding: '8px 20px', fontSize: '13px', fontWeight: 500, border: 'none',
                  background: 'transparent', cursor: 'pointer',
                  color: isTextMode ? C.accent : C.textDim,
                  borderBottom: isTextMode ? `2px solid ${C.accent}` : '2px solid transparent',
                }" @click="isTextMode = true">粘贴文本</button>
              </div>

              <!-- File upload -->
              <template v-if="!isTextMode">
                <input ref="fileInput" type="file" multiple accept=".md,.txt,.pdf,.html,.htm,.docx,.doc,.xlsx,.xls,.pptx,.ppt" hidden @change="onFileChange" />
                <div :style="{
                  padding: '32px 20px', borderRadius: '10px', textAlign: 'center',
                  border: `2px dashed ${dragging ? C.accent : C.borderStrong}`,
                  background: dragging ? C.accentSoft : C.panelAlt,
                  cursor: 'pointer', transition: 'all 0.15s',
                }" @click="onPickFile" @dragover.prevent="dragging = true" @dragleave.prevent="dragging = false" @drop.prevent="onDrop">
                  <FileUp :size="28" :style="{ color: C.accent, marginBottom: '10px', display: 'block', margin: '0 auto 10px' }" />
                  <div :style="{ fontSize: '14px', fontWeight: 600, color: C.text }">点击选择或拖拽文件到此处</div>
                  <div :style="{ fontSize: '12px', color: C.textMute, marginTop: '6px' }">
                    支持 .md / .txt / .pdf / .html / .docx / .xlsx / .pptx，可批量上传
                  </div>
                </div>
                <div v-if="selectedFiles.length > 0" :style="{ display: 'flex', flexDirection: 'column', gap: '6px', maxHeight: '200px', overflow: 'auto' }">
                  <div v-for="(f, i) in selectedFiles" :key="i"
                    :style="{ display: 'flex', alignItems: 'center', gap: '10px', padding: '10px 12px', borderRadius: '7px', background: C.panelAlt, border: `1px solid ${C.border}` }">
                    <FileText :size="15" :style="{ color: C.accent, flexShrink: 0 }" />
                    <span :style="{ flex: 1, fontSize: '13px', color: C.text, overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }">{{ f.name }}</span>
                    <span :style="{ fontSize: '11px', color: C.textMute, flexShrink: 0 }">{{ (f.size / 1024).toFixed(0) }} KB</span>
                    <button :style="{ border: 'none', background: 'none', cursor: 'pointer', color: C.textMute, padding: '2px' }"
                      @click.stop="removeFile(i)"><X :size="14" /></button>
                  </div>
                </div>
              </template>

              <!-- Text paste -->
              <div v-else :style="{ display: 'flex', flexDirection: 'column', gap: '12px' }">
                <textarea v-model="textContent" placeholder="粘贴 Markdown / 纯文本 / HTML 内容…" maxlength="500000"
                  :style="{ width: '100%', padding: '14px', fontSize: '13px', fontFamily: 'monospace',
                    border: `1px solid ${C.border}`, borderRadius: '8px', background: C.panel, color: C.text,
                    minHeight: '220px', resize: 'vertical', boxSizing: 'border-box',
                    lineHeight: 1.6 }" />
              </div>

              <!-- Common fields -->
              <div :style="{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }">
                <div>
                  <label :style="{ fontSize: '12px', fontWeight: 600, color: C.textDim, display: 'block', marginBottom: '5px' }">标题（选填）</label>
                  <input v-model="titleInput" placeholder="自动从文件名提取"
                    :style="{ width: '100%', padding: '9px 12px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '7px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                </div>
                <div>
                  <label :style="{ fontSize: '12px', fontWeight: 600, color: C.textDim, display: 'block', marginBottom: '5px' }">知识库</label>
                  <el-select v-model="collectionInput" filterable allow-create default-first-option placeholder="选择或新建知识库" :style="{ width: '100%' }">
                    <el-option label="default（默认）" value="default" />
                    <el-option v-for="c in props.collections?.filter(x => x !== 'default')" :key="c" :label="c" :value="c" />
                  </el-select>
                </div>
              </div>
            </div>

            <!-- ═══ Step 2: Chunk settings ═══ -->
            <div v-show="step === 2" :style="{ display: 'flex', flexDirection: 'column', gap: '18px' }">
              <!-- Chunk mode -->
              <div :style="{ display: 'flex', gap: '12px' }">
                <div
                  :style="{ flex: 1, padding: '14px 16px', borderRadius: '9px', border: `2px solid ${chunkMode === 'general' ? C.accent : C.border}`, background: chunkMode === 'general' ? C.accentSoft : C.panelAlt, cursor: 'pointer', transition: 'all 0.15s' }"
                  @click="chunkMode = 'general'">
                  <div :style="{ fontSize: '14px', fontWeight: 700, color: C.text, marginBottom: '4px' }">通用</div>
                  <div :style="{ fontSize: '12px', color: C.textMute, lineHeight: 1.5 }">通用文本分块模式，检索和召回的块是相同的</div>
                </div>
                <div
                  :style="{ flex: 1, padding: '14px 16px', borderRadius: '9px', border: `2px solid ${chunkMode === 'parent_child' ? C.accent : C.border}`, background: chunkMode === 'parent_child' ? C.accentSoft : C.panelAlt, cursor: 'pointer', transition: 'all 0.15s' }"
                  @click="chunkMode = 'parent_child'">
                  <div :style="{ fontSize: '14px', fontWeight: 700, color: C.text, marginBottom: '4px' }">父子分段</div>
                  <div :style="{ fontSize: '12px', color: C.textMute, lineHeight: 1.5 }">子块用于检索，父块用作上下文</div>
                </div>
              </div>

              <!-- General mode settings -->
              <template v-if="chunkMode === 'general'">
                <div :style="{ display: 'flex', flexDirection: 'column', gap: '12px' }">
                  <div>
                    <label :style="{ fontSize: '12px', fontWeight: 600, color: C.textDim, display: 'block', marginBottom: '5px' }">分段标识符</label>
                    <input v-model="delimiter"
                      :style="{ width: '100%', padding: '9px 12px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '7px', background: C.panel, color: C.text, fontFamily: 'monospace', boxSizing: 'border-box' }" />
                  </div>
                  <div :style="{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }">
                    <div>
                      <label :style="{ fontSize: '12px', fontWeight: 600, color: C.textDim, display: 'block', marginBottom: '5px' }">分段最大长度</label>
                      <div :style="{ display: 'flex', alignItems: 'center', gap: '8px' }">
                        <input v-model.number="maxChunkLength" type="number" min="50" max="8000"
                          :style="{ flex: 1, padding: '9px 12px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '7px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                        <span :style="{ fontSize: '12px', color: C.textMute, flexShrink: 0 }">characters</span>
                      </div>
                    </div>
                    <div>
                      <label :style="{ fontSize: '12px', fontWeight: 600, color: C.textDim, display: 'block', marginBottom: '5px' }">分段重叠长度</label>
                      <div :style="{ display: 'flex', alignItems: 'center', gap: '8px' }">
                        <input v-model.number="chunkOverlap" type="number" min="0" max="1000"
                          :style="{ flex: 1, padding: '9px 12px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '7px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                        <span :style="{ fontSize: '12px', color: C.textMute, flexShrink: 0 }">characters</span>
                      </div>
                    </div>
                  </div>
                </div>
              </template>

              <!-- Parent-child settings -->
              <template v-if="chunkMode === 'parent_child'">
                <div :style="{ padding: '12px 16px', borderRadius: '8px', background: C.panelAlt, border: `1px solid ${C.border}` }">
                  <div :style="{ fontSize: '13px', fontWeight: 700, color: C.text, marginBottom: '10px' }">父块设置</div>
                  <div :style="{ display: 'flex', gap: '8px', marginBottom: '10px' }">
                    <button :style="{
                      padding: '6px 14px', borderRadius: '6px', fontSize: '12px', fontWeight: 500, border: `1px solid ${parentMode === 'paragraph' ? C.accent : C.border}`,
                      background: parentMode === 'paragraph' ? C.accentSoft : C.panel, color: parentMode === 'paragraph' ? C.accentStrong : C.textDim, cursor: 'pointer',
                    }" @click="parentMode = 'paragraph'">段落</button>
                    <button :style="{
                      padding: '6px 14px', borderRadius: '6px', fontSize: '12px', fontWeight: 500, border: `1px solid ${parentMode === 'full_doc' ? C.accent : C.border}`,
                      background: parentMode === 'full_doc' ? C.accentSoft : C.panel, color: parentMode === 'full_doc' ? C.accentStrong : C.textDim, cursor: 'pointer',
                    }" @click="parentMode = 'full_doc'">全文</button>
                  </div>
                  <div :style="{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }">
                    <div>
                      <label :style="{ fontSize: '11px', color: C.textMute, display: 'block', marginBottom: '4px' }">分隔符</label>
                      <input v-model="parentDelimiter" :style="{ width: '100%', padding: '7px 10px', fontSize: '12px', border: `1px solid ${C.border}`, borderRadius: '5px', background: C.panel, color: C.text, fontFamily: 'monospace', boxSizing: 'border-box' }" />
                    </div>
                    <div>
                      <label :style="{ fontSize: '11px', color: C.textMute, display: 'block', marginBottom: '4px' }">最大长度</label>
                      <input v-model.number="parentMaxLength" type="number" min="100" max="8000" :style="{ width: '100%', padding: '7px 10px', fontSize: '12px', border: `1px solid ${C.border}`, borderRadius: '5px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                    </div>
                  </div>
                </div>
                <div :style="{ padding: '12px 16px', borderRadius: '8px', background: C.panelAlt, border: `1px solid ${C.border}` }">
                  <div :style="{ fontSize: '13px', fontWeight: 700, color: C.text, marginBottom: '10px' }">子块设置</div>
                  <div :style="{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }">
                    <div>
                      <label :style="{ fontSize: '11px', color: C.textMute, display: 'block', marginBottom: '4px' }">分隔符</label>
                      <input v-model="childDelimiter" :style="{ width: '100%', padding: '7px 10px', fontSize: '12px', border: `1px solid ${C.border}`, borderRadius: '5px', background: C.panel, color: C.text, fontFamily: 'monospace', boxSizing: 'border-box' }" />
                    </div>
                    <div>
                      <label :style="{ fontSize: '11px', color: C.textMute, display: 'block', marginBottom: '4px' }">最大长度</label>
                      <input v-model.number="childMaxLength" type="number" min="50" max="4000" :style="{ width: '100%', padding: '7px 10px', fontSize: '12px', border: `1px solid ${C.border}`, borderRadius: '5px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                    </div>
                  </div>
                </div>
              </template>

              <!-- Pre-processing -->
              <div :style="{ padding: '14px 16px', borderRadius: '9px', background: C.panelAlt, border: `1px solid ${C.border}`, display: 'flex', flexDirection: 'column', gap: '10px' }">
                <div :style="{ fontSize: '13px', fontWeight: 700, color: C.text }">文本预处理规则</div>
                <label :style="{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '13px', color: C.textDim, cursor: 'pointer' }">
                  <input type="checkbox" v-model="replaceWhitespace" />替换掉连续的空格、换行符和制表符
                </label>
                <label :style="{ display: 'flex', alignItems: 'center', gap: '8px', fontSize: '13px', color: C.textDim, cursor: 'pointer' }">
                  <input type="checkbox" v-model="removeUrls" />删除所有 URL 和电子邮件地址
                </label>
              </div>

              <!-- Preview button (text mode only) -->
              <div v-if="isTextMode" :style="{ display: 'flex', alignItems: 'center', gap: '10px' }">
                <button @click="doPreview" :disabled="previewing"
                  :style="{ display: 'flex', alignItems: 'center', gap: '6px', padding: '8px 18px', borderRadius: '7px', fontSize: '13px', fontWeight: 600, border: `1px solid ${C.border}`, background: C.panel, color: C.accent, cursor: previewing ? 'not-allowed' : 'pointer', opacity: previewing ? 0.6 : 1 }">
                  <Eye :size="15" />预览块
                </button>
                <span :style="{ fontSize: '12px', color: C.textMute }">{{ previewChunks.length }}{{ previewing ? '' : ' 预估块（前端模拟，以服务端切分为准）' }}</span>
                <button v-if="chunkMode !== 'general'"
                  :style="{ fontSize: '12px', color: C.textMute, border: 'none', background: 'none', cursor: 'pointer', padding: '6px 10px' }"
                  @click="chunkMode = 'general'; maxChunkLength = 1024; chunkOverlap = 50">
                  重置
                </button>
              </div>
              <div v-if="previewError" :style="{ padding: '10px 14px', borderRadius: '7px', background: C.dangerSoft, color: C.danger, fontSize: '12px', display: 'flex', gap: '8px', alignItems: 'center' }">
                <AlertTriangle :size="14" />{{ previewError }}
              </div>
              <div v-if="previewChunks.length > 0" :style="{ display: 'flex', flexDirection: 'column', gap: '8px', maxHeight: '200px', overflow: 'auto', padding: '12px', borderRadius: '8px', background: C.panelAlt, border: `1px solid ${C.border}` }">
                <div v-for="(c, i) in previewChunks" :key="i"
                  :style="{ padding: '10px 12px', borderRadius: '6px', background: C.panel, border: `1px solid ${C.border}`, fontSize: '12px', color: C.textDim, lineHeight: 1.6, fontFamily: 'monospace' }">
                  <span :style="{ fontSize: '10px', fontWeight: 700, color: C.accentStrong, marginRight: '6px' }">#{{ i + 1 }}</span>{{ c }}
                </div>
              </div>
            </div>

            <!-- ═══ Step 3: Index & Process ═══ -->
            <div v-show="step === 3" :style="{ display: 'flex', flexDirection: 'column', gap: '18px' }">
              <!-- Index mode -->
              <div :style="{ display: 'flex', gap: '12px' }">
                <div :style="{
                  flex: 1, padding: '14px 16px', borderRadius: '9px',
                  border: `2px solid ${indexMode === 'high_quality' ? C.accent : C.border}`,
                  background: indexMode === 'high_quality' ? C.accentSoft : C.panelAlt,
                  cursor: 'pointer', transition: 'all 0.15s',
                }" @click="indexMode = 'high_quality'">
                  <div :style="{ display: 'flex', alignItems: 'center', gap: '6px', marginBottom: '4px' }">
                    <span :style="{ fontSize: '11px', fontWeight: 600, color: C.accentStrong, background: C.accentSoft, padding: '2px 8px', borderRadius: '4px' }">推荐</span>
                    <span :style="{ fontSize: '14px', fontWeight: 700, color: C.text }">高质量</span>
                  </div>
                  <div :style="{ fontSize: '12px', color: C.textMute, lineHeight: 1.5 }">调用嵌入模型处理文档以实现更精确的检索，帮助 LLM 生成高质量答案</div>
                </div>
                <div :style="{
                  flex: 1, padding: '14px 16px', borderRadius: '9px',
                  border: `2px solid ${indexMode === 'economic' ? C.accent : C.border}`,
                  background: indexMode === 'economic' ? C.accentSoft : C.panelAlt,
                  cursor: 'pointer', transition: 'all 0.15s',
                }" @click="indexMode = 'economic'">
                  <div :style="{ fontSize: '14px', fontWeight: 700, color: C.text, marginBottom: '4px' }">经济</div>
                  <div :style="{ fontSize: '12px', color: C.textMute, lineHeight: 1.5 }">每个块使用关键词检索，不消耗 tokens，会降低检索准确性</div>
                </div>
              </div>

              <!-- Embedding model (high quality only) -->
              <template v-if="indexMode === 'high_quality'">
                <div :style="{ padding: '14px 16px', borderRadius: '9px', background: C.panelAlt, border: `1px solid ${C.border}` }">
                  <div :style="{ fontSize: '13px', fontWeight: 700, color: C.text, marginBottom: '10px' }">Embedding 模型</div>
                  <div :style="{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '10px' }">
                    <el-select v-model="embeddingProvider" :style="{ width: '100%' }">
                      <el-option value="bge" label="BGE (SiliconFlow)" />
                      <el-option value="openai" label="OpenAI" />
                      <el-option value="ollama" label="Ollama (本地)" />
                    </el-select>
                    <el-select v-model="embeddingModel" :style="{ width: '100%' }">
                      <el-option value="bge-m3" label="bge-m3 (1024d)" />
                      <el-option value="bge-large-zh-v1.5" label="bge-large-zh (1024d)" />
                    </el-select>
                  </div>
                </div>
              </template>

              <!-- Retrieval settings -->
              <div :style="{ padding: '14px 16px', borderRadius: '9px', background: C.panelAlt, border: `1px solid ${C.border}`, display: 'flex', flexDirection: 'column', gap: '12px' }">
                <div :style="{ fontSize: '13px', fontWeight: 700, color: C.text }">检索设置</div>
                <div :style="{ fontSize: '12px', color: C.textMute }">了解更多关于检索方法，您可以随时在知识库设置中更改此设置。</div>

                <!-- retrieval mode: vector / fulltext / hybrid -->
                <div :style="{ display: 'flex', gap: '8px' }">
                  <button v-for="m in [{k:'vector',l:'向量检索'},{k:'fulltext',l:'全文检索'},{k:'hybrid',l:'混合检索'}] as const" :key="m.k"
                    :style="{
                      flex: 1, padding: '9px 0', borderRadius: '7px', fontSize: '12px', fontWeight: 600,
                      border: `2px solid ${retrievalMode === m.k ? C.accent : C.border}`,
                      background: retrievalMode === m.k ? C.accentSoft : C.panel,
                      color: retrievalMode === m.k ? C.accentStrong : C.textDim, cursor: 'pointer', textAlign: 'center',
                    }" @click="retrievalMode = m.k">
                    {{ m.l }}
                  </button>
                </div>

                <!-- vector description -->
                <div v-if="retrievalMode === 'vector'" :style="{ fontSize: '12px', color: C.textMute, lineHeight: 1.5 }">
                  通过生成查询嵌入并查询与其向量表示最相似的文本分段
                </div>
                <!-- fulltext description -->
                <div v-if="retrievalMode === 'fulltext'" :style="{ fontSize: '12px', color: C.textMute, lineHeight: 1.5 }">
                  索引文档中的所有词汇，从而允许用户查询任意词汇，并返回包含这些词汇的文本片段
                </div>
                <!-- hybrid description -->
                <div v-if="retrievalMode === 'hybrid'" :style="{ fontSize: '12px', color: C.textMute, lineHeight: 1.5 }">
                  同时执行全文检索和向量检索，并应用重排序步骤，从两类查询结果中选择匹配用户问题的最佳结果
                </div>

                <!-- Rerank -->
                <div :style="{ display: 'flex', alignItems: 'center', justifyContent: 'space-between' }">
                  <div>
                    <div :style="{ fontSize: '13px', fontWeight: 600, color: C.text }">Rerank 模型</div>
                  </div>
                  <label :style="{ display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer' }">
                    <input type="checkbox" v-model="rerankEnabled" />
                    <span :style="{ fontSize: '12px', color: C.textDim }">启用</span>
                  </label>
                </div>

                <!-- TopK + Score -->
                <div :style="{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }">
                  <div>
                    <label :style="{ fontSize: '12px', fontWeight: 600, color: C.textDim, display: 'block', marginBottom: '5px' }">Top K</label>
                    <input v-model.number="topK" type="number" min="1" max="20"
                      :style="{ width: '100%', padding: '9px 12px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '7px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                  </div>
                  <div>
                    <label :style="{ fontSize: '12px', fontWeight: 600, color: C.textDim, display: 'block', marginBottom: '5px' }">Score 阈值</label>
                    <input v-model.number="scoreThreshold" type="number" min="0" max="1" step="0.05"
                      :style="{ width: '100%', padding: '9px 12px', fontSize: '13px', border: `1px solid ${C.border}`, borderRadius: '7px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                  </div>
                </div>

                <!-- Weight settings (hybrid only) -->
                <template v-if="retrievalMode === 'hybrid'">
                  <div :style="{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }">
                    <div>
                      <label :style="{ fontSize: '11px', color: C.textMute, display: 'block', marginBottom: '4px' }">语义权重</label>
                      <input v-model.number="vectorWeight" type="number" min="0" max="1" step="0.05" :style="{ width: '100%', padding: '7px 10px', fontSize: '12px', border: `1px solid ${C.border}`, borderRadius: '5px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                    </div>
                    <div>
                      <label :style="{ fontSize: '11px', color: C.textMute, display: 'block', marginBottom: '4px' }">关键词权重</label>
                      <input v-model.number="bm25Weight" type="number" min="0" max="1" step="0.05" :style="{ width: '100%', padding: '7px 10px', fontSize: '12px', border: `1px solid ${C.border}`, borderRadius: '5px', background: C.panel, color: C.text, boxSizing: 'border-box' }" />
                    </div>
                  </div>
                </template>
              </div>

              <!-- Upload progress / results -->
              <div v-if="uploadResults.length > 0 || uploading" :style="{ display: 'flex', flexDirection: 'column', gap: '10px' }">
                <!-- Progress bar -->
                <div v-if="uploading" :style="{ padding: '16px', borderRadius: '9px', background: C.panelAlt, border: `1px solid ${C.border}` }">
                  <div :style="{ display: 'flex', justifyContent: 'space-between', marginBottom: '8px' }">
                    <span :style="{ fontSize: '13px', fontWeight: 600, color: C.text }">{{ progressStage || '正在处理…' }}</span>
                    <span :style="{ fontSize: '12px', color: C.accentStrong, fontWeight: 600 }">{{ uploadProgress }}%</span>
                  </div>
                  <div :style="{ height: '6px', borderRadius: '3px', background: C.border, overflow: 'hidden' }">
                    <div :style="{ height: '100%', borderRadius: '3px', background: C.accent, width: uploadProgress + '%', transition: 'width 0.3s' }" />
                  </div>
                  <div :style="{ fontSize: '11px', color: C.textMute, marginTop: '8px' }">
                    PDF 采用 PaddleOCR-VL 本地识别,大文档耗时较长(单页约 1-1.5 分钟),请耐心等待
                  </div>
                </div>
                <!-- Results -->
                <div v-for="r in uploadResults" :key="r.name"
                  :style="{ padding: '16px', borderRadius: '10px', background: r.error || r.result?.status === 'failed' ? C.dangerSoft : C.panelAlt, border: `1px solid ${r.error || r.result?.status === 'failed' ? C.danger + '30' : C.border}` }">
                  <!-- Header -->
                  <div :style="{ display: 'flex', alignItems: 'center', gap: '8px', marginBottom: '12px' }">
                    <component :is="r.error || r.result?.status === 'failed' ? AlertTriangle : CheckCircle2" :size="16"
                      :style="{ color: r.error || r.result?.status === 'failed' ? C.danger : C.accentStrong }" />
                    <span :style="{ fontSize: '14px', fontWeight: 700, color: r.error || r.result?.status === 'failed' ? C.danger : C.text }">{{ r.name }}</span>
                  </div>
                  <!-- Error -->
                  <div v-if="r.error" :style="{ fontSize: '12px', color: C.danger }">{{ r.error }}</div>
                  <!-- Quality dashboard -->
                  <template v-if="r.result?.quality && !r.error">
                    <!-- Score bar -->
                    <div :style="{ marginBottom: '14px' }">
                      <div :style="{ display: 'flex', justifyContent: 'space-between', marginBottom: '4px' }">
                        <span :style="{ fontSize: '12px', fontWeight: 600, color: C.textDim }">质量评分</span>
                        <span :style="{ fontSize: '12px', fontWeight: 700, color: r.result.quality.qualityScore >= 60 ? C.accentStrong : (r.result.quality.qualityScore >= 30 ? '#d97706' : C.danger) }">{{ r.result.quality.qualityScore }}/100</span>
                      </div>
                      <div :style="{ height: '6px', borderRadius: '3px', background: C.border, overflow: 'hidden' }">
                        <div :style="{
                          height: '100%', borderRadius: '3px',
                          width: r.result.quality.qualityScore + '%',
                          background: r.result.quality.qualityScore >= 60 ? C.accent : (r.result.quality.qualityScore >= 30 ? '#d97706' : C.danger),
                          transition: 'width 0.5s',
                        }" />
                      </div>
                    </div>
                    <!-- Stats grid -->
                    <div :style="{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '8px', marginBottom: '8px' }">
                      <div :style="{ padding: '8px', borderRadius: '6px', background: C.panel, textAlign: 'center' }">
                        <div :style="{ fontSize: '10px', color: C.textMute, marginBottom: '2px' }">向量化率</div>
                        <div :style="{ fontSize: '15px', fontWeight: 700, color: r.result.quality.embeddingRatio >= 0.8 ? C.accentStrong : (r.result.quality.embeddingRatio >= 0.5 ? '#d97706' : C.danger) }">{{ (r.result.quality.embeddingRatio * 100).toFixed(0) }}%</div>
                      </div>
                      <div :style="{ padding: '8px', borderRadius: '6px', background: C.panel, textAlign: 'center' }">
                        <div :style="{ fontSize: '10px', color: C.textMute, marginBottom: '2px' }">中文占比</div>
                        <div :style="{ fontSize: '15px', fontWeight: 700, color: r.result.quality.chineseCharRatio >= 0.3 ? C.accentStrong : C.textDim }">{{ (r.result.quality.chineseCharRatio * 100).toFixed(0) }}%</div>
                      </div>
                      <div :style="{ padding: '8px', borderRadius: '6px', background: C.panel, textAlign: 'center' }">
                        <div :style="{ fontSize: '10px', color: C.textMute, marginBottom: '2px' }">均块长</div>
                        <div :style="{ fontSize: '15px', fontWeight: 700, color: r.result.quality.avgChunkChars >= 100 ? C.accentStrong : C.textDim }">{{ r.result.quality.avgChunkChars }} 字</div>
                      </div>
                    </div>
                    <!-- Detailed stats -->
                    <div :style="{ display: 'flex', gap: '12px', flexWrap: 'wrap', fontSize: '11px', color: C.textDim }">
                      <span>{{ r.result.chunks }} 片段</span>
                      <span>{{ r.result.embedded }} 已嵌入</span>
                      <span>{{ r.result.parsedChars }} 字符</span>
                      <span v-if="r.result.quality.shortChunks > 0">短块 {{ r.result.quality.shortChunks }}</span>
                      <span v-if="r.result.quality.emptyChunks > 0" :style="{ color: C.danger }">空块 {{ r.result.quality.emptyChunks }}</span>
                    </div>
                    <!-- Parser info -->
                    <div v-if="r.result.parserName" :style="{ display: 'flex', alignItems: 'center', gap: '8px', marginTop: '10px', fontSize: '12px' }">
                      <span :style="{ color: C.textMute }">解析引擎</span>
                      <span :style="{ fontWeight: 600, color: r.result.parserAvailable ? '#059669' : C.danger }">
                        {{ r.result.parserName }}{{ r.result.parserVersion ? ' v' + r.result.parserVersion : '' }}
                      </span>
                      <span :style="{ fontSize: '10px', fontWeight: 600, padding: '1px 6px', borderRadius: '3px',
                        color: r.result.parserAvailable ? '#059669' : C.danger,
                        background: r.result.parserAvailable ? '#d1fae5' : '#fee2e2' }">
                        {{ r.result.parserAvailable ? '正常' : '不可用' }}
                      </span>
                    </div>
                    <!-- Warnings -->
                    <div v-if="r.result.quality.warnings?.length" :style="{ display: 'flex', gap: '6px', flexWrap: 'wrap', marginTop: '8px' }">
                      <span v-for="w in r.result.quality.warnings" :key="w"
                        :style="{ padding: '2px 8px', borderRadius: '4px', fontSize: '10px', fontWeight: 600,
                          background: w === 'low_embedding_rate' || w === 'empty_chunks_detected' ? C.dangerSoft : '#fef3c7',
                          color: w === 'low_embedding_rate' || w === 'empty_chunks_detected' ? C.danger : '#92400e' }">
                        {{ {
                          low_embedding_rate: '嵌入率低',
                          many_short_chunks: '多短片段',
                          empty_chunks_detected: '存在空片段',
                          low_chinese_content: '中文内容少'
                        }[w] ?? w }}
                      </span>
                    </div>
                  </template>
                </div>
              </div>

              <!-- Done message -->
              <div v-if="allDone" :style="{ padding: '20px', borderRadius: '10px', background: C.accentSoft, border: `1px solid ${C.accentStrong}30`, textAlign: 'center', display: 'flex', flexDirection: 'column', gap: '6px', alignItems: 'center' }">
                <CheckCircle2 :size="32" :style="{ color: C.accentStrong }" />
                <div :style="{ fontSize: '15px', fontWeight: 700, color: C.accentStrong, display: 'flex', alignItems: 'center', gap: '6px' }">
                  <CheckCircle2 :size="18" :style="{ color: C.accentStrong }" />文档已上传
                </div>
                <div :style="{ fontSize: '13px', color: C.textDim }">
                  文档已上传至知识库，您可以在知识库的文档列表中找到它。
                </div>
                <div v-if="uploadResults.every(r => r.result?.status !== 'failed')" :style="{ fontSize: '12px', color: C.accent }">嵌入已完成</div>
              </div>
            </div>
          </div>

          <!-- Footer -->
          <div :style="{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '14px 24px', borderTop: `1px solid ${C.border}`, flexShrink: 0, gap: '10px' }">
            <!-- Left: prev / cancel -->
            <div :style="{ display: 'flex', gap: '8px' }">
              <button v-if="step > 1 && !allDone" @click="prev"
                :style="{ display: 'flex', alignItems: 'center', gap: '5px', padding: '9px 18px', borderRadius: '8px', fontSize: '13px', fontWeight: 500, border: `1px solid ${C.border}`, background: C.panel, color: C.textDim, cursor: 'pointer' }">
                <ChevronLeft :size="15" />上一步
              </button>
              <button v-if="!allDone" @click="close"
                :style="{ padding: '9px 18px', borderRadius: '8px', fontSize: '13px', fontWeight: 500, border: `1px solid ${C.border}`, background: C.panel, color: C.textDim, cursor: 'pointer' }">
                取消
              </button>
            </div>
            <!-- Right: next / upload / done -->
            <div :style="{ display: 'flex', gap: '8px' }">
              <!-- Done button after completion -->
              <button v-if="allDone" @click="handleDone"
                :style="{ padding: '9px 24px', borderRadius: '8px', fontSize: '14px', fontWeight: 600, border: 'none', background: C.accent, color: C.onDark, cursor: 'pointer' }">
                完成
              </button>
              <!-- Upload button (step 3) -->
              <button v-else-if="step === 3" @click="doUpload" :disabled="uploading"
                :style="{ padding: '9px 24px', borderRadius: '8px', fontSize: '14px', fontWeight: 600, border: 'none', background: C.accent, color: C.onDark, cursor: uploading ? 'not-allowed' : 'pointer', opacity: uploading ? 0.5 : 1, display: 'flex', alignItems: 'center', gap: '6px' }">
                <Upload :size="15" />{{ uploading ? '处理中…' : '保存并处理' }}
              </button>
              <!-- Next button (step 1, 2) -->
              <button v-else @click="next" :disabled="!step1Valid && step === 1"
                :style="{ display: 'flex', alignItems: 'center', gap: '5px', padding: '9px 24px', borderRadius: '8px', fontSize: '14px', fontWeight: 600, border: 'none', background: (!step1Valid && step === 1) ? C.panelAlt : C.accent, color: (!step1Valid && step === 1) ? C.textMute : C.onDark, cursor: (!step1Valid && step === 1) ? 'not-allowed' : 'pointer', opacity: (!step1Valid && step === 1) ? 0.6 : 1 }">
                {{ step === 2 ? '下一步' : '下一步' }}<ChevronRight :size="15" />
              </button>
            </div>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.kum-fade-enter-active, .kum-fade-leave-active { transition: opacity 0.2s; }
.kum-fade-enter-from, .kum-fade-leave-to { opacity: 0; }
</style>
