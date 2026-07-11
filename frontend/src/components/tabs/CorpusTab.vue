<script setup lang="ts">
import { renderChunkMd } from '../../composables/useMarkdown'
import * as api from '../../composables/useKnowledgeApi'
import type { DocItem, DocDetail, ChunkTreeResponse, UploadRecord } from '../../types'

defineProps<{
  selectedDoc: DocItem | null
  docDetail: DocDetail | null
  detailLoading: boolean
  detailError: string
  showChunkTree: boolean
  chunkTreeDocId: string
  chunkTreeResp: ChunkTreeResponse | null
  chunkTreeLoading: boolean
  renderedHtml: string
  pdfBlobUrl: string | null
  parsedMarkdown: string
  uploading: boolean
  uploadError: string
  directory: string
  selectedUpload: UploadRecord | null
  selectedQuality: Record<string, any> | null
  selectedQualityReport: Record<string, any> | null
}>()

defineEmits<{
  (e: 'close'): void
  (e: 'refresh'): void
  (e: 'toggleView'): void
  (e: 'update:chunkTreeDocId', v: string): void
  (e: 'fetchChunkTree'): void
  (e: 'toggleCollapse', seq: number): void
  (e: 'upload', ev: Event): void
}>()
</script>

<template>
  <template v-if="!selectedDoc">
    <div class="empty-main"><div class="empty-title">RAG 语料库总览</div><div class="empty-desc">左侧选择文档查看详情；支持上传 PDF / MD / TXT / HTML / Office 格式。</div></div>
  </template>
  <template v-else>
    <div class="viewer-header">
      <div class="vh-left"><span class="vh-docname">{{ api.docTitle(selectedDoc) }}</span><span class="vh-id">{{ api.docId(selectedDoc) }}</span><span class="tag">{{ api.docFormat(selectedDoc) }}</span><span v-if="docDetail" class="tag">{{ docDetail.chunkCount }} chunks</span></div>
      <div class="vh-right"><button class="btn-xs" :disabled="detailLoading" @click="$emit('refresh')">刷新详情</button><button class="btn-xs" @click="$emit('close')">关闭</button><button class="btn-xs" :class="{ on: showChunkTree }" @click="$emit('toggleView')">{{ showChunkTree ? '切块视图' : '原文视图' }}</button></div>
    </div>
    <div v-if="detailError" class="detail-err">{{ detailError }}</div>
    <div v-if="!showChunkTree" class="viewer-split">
      <section class="split-pane">
        <div class="pane-header"><span>原文 / PDF</span></div>
        <div class="pane-body">
          <div v-if="detailLoading" class="pane-loading">加载中...</div>
          <iframe v-else-if="selectedDoc && api.isPdf(selectedDoc) && pdfBlobUrl" :src="pdfBlobUrl" class="pdf-frame" />
          <div v-else-if="selectedDoc && api.isPdf(selectedDoc)" class="pane-hint"><span>PDF 文件需重新上传预览</span></div>
          <pre v-else-if="docDetail" class="source-text">{{ docDetail.sourceContent || parsedMarkdown }}</pre>
          <div v-else class="pane-hint">暂无原文</div>
        </div>
      </section>
      <div class="split-divider" />
      <section class="split-pane">
        <div class="pane-header"><span>Markdown 渲染</span></div>
        <div class="pane-body"><div v-if="detailLoading" class="pane-loading">加载中...</div><div v-else-if="!renderedHtml" class="pane-hint">解析产物为空</div><div v-else class="md-rendered" v-html="renderedHtml" /></div>
      </section>
    </div>
    <div v-else class="tab-pane">
      <div class="tab-toolbar"><input class="tab-input" :value="chunkTreeDocId" placeholder="输入 docId 查询 chunk tree" @keydown.enter="$emit('fetchChunkTree')" @input="$emit('update:chunkTreeDocId', ($event.target as HTMLInputElement).value)" /><button class="btn-xs" :disabled="chunkTreeLoading || !chunkTreeDocId.trim()" @click="$emit('fetchChunkTree')">{{ chunkTreeLoading ? '加载中' : '查询' }}</button></div>
      <div class="tree-container">
        <div v-if="chunkTreeLoading" class="pane-loading">加载中...</div>
        <template v-else-if="chunkTreeResp">
          <div class="tree-meta"><span>{{ chunkTreeResp.title }} · {{ chunkTreeResp.totalChunks }} chunks · {{ chunkTreeResp.docId }}</span></div>
          <div class="tree-nodes">
            <div v-for="n in chunkTreeResp.nodes" :key="n.seq" class="tree-node" :style="{ paddingLeft: (n.chunkLevel * 20 + 8) + 'px' }">
              <div class="tn-row" :class="{ 'tn-collapsible': n.childrenSeqs.length > 0 }" @click="n.childrenSeqs.length ? $emit('toggleCollapse', n.seq) : undefined">
                <span v-if="n.childrenSeqs.length" class="tn-chevron" :class="{ open: !n.collapsed }"><svg width="10" height="10" viewBox="0 0 10 10"><path d="M3 2l4 3-4 3" stroke="currentColor" stroke-width="1.2" fill="none"/></svg></span>
                <span v-else class="tn-chevron tn-leaf" />
                <span class="tn-seq">#{{ n.seq }}</span><span class="tn-type" :class="'type-' + n.type.toLowerCase()">{{ n.type }}</span><span class="tn-tokens">{{ n.tokenCount }} tok</span><span v-if="n.headingPath.length" class="tn-path">{{ n.headingPath.join(' > ') }}</span>
              </div>
              <div v-if="!n.collapsed" class="tn-body"><div class="md-chunk" v-html="renderChunkMd(n.content)"></div></div>
            </div>
          </div>
        </template>
        <div v-else class="pane-hint">输入 docId 查询切块树</div>
      </div>
    </div>
  </template>
</template>

<style scoped>
.empty-main { flex: 1; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 12px; padding: 30px; color: #71717a; text-align: center; }
.empty-title { color: #e4e4e7; font-size: 18px; font-weight: 700; }
.empty-desc { max-width: 560px; line-height: 1.7; }
.viewer-header { display: flex; align-items: center; justify-content: space-between; gap: 12px; padding: 10px 16px; border-bottom: 1px solid #1c1c21; flex-shrink: 0; }
.vh-left { display: flex; align-items: center; gap: 8px; min-width: 0; }
.vh-docname { overflow: hidden; color: #f4f4f5; font-size: 14px; font-weight: 700; text-overflow: ellipsis; white-space: nowrap; }
.vh-id { color: #71717a; font-family: "JetBrains Mono", monospace; font-size: 11px; }
.vh-right { display: flex; gap: 6px; flex-shrink: 0; }
.viewer-split { flex: 1; min-height: 0; display: flex; overflow: hidden; }
.split-pane { flex: 1; min-width: 0; display: flex; flex-direction: column; overflow: hidden; }
.split-divider { width: 1px; flex-shrink: 0; background: #1c1c21; }
.pane-header { flex-shrink: 0; padding: 9px 14px; border-bottom: 1px solid #1c1c21; color: #71717a; font-size: 11px; font-weight: 700; letter-spacing: .06em; text-transform: uppercase; }
.pane-body { flex: 1; min-height: 0; overflow: hidden; }
.pane-loading, .pane-hint { display: flex; height: 100%; align-items: center; justify-content: center; flex-direction: column; gap: 8px; color: #71717a; }
.pdf-frame { width: 100%; height: 100%; border: 0; background: #fff; }
.source-text { width: 100%; height: 100%; overflow: auto; padding: 16px; background: #09090e; color: #d4d4d8; font-family: "JetBrains Mono", "Fira Code", monospace; font-size: 12px; line-height: 1.7; white-space: pre-wrap; word-break: break-word; }
.md-rendered { width: 100%; height: 100%; overflow: auto; padding: 16px 20px; background: #09090e; color: #d4d4d8; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; font-size: 13px; line-height: 1.8; word-break: break-word; }
.detail-err { margin: 0; border-radius: 0; padding: 8px 10px; background: #450a0a; color: #fca5a5; font-size: 12px; word-break: break-word; }
.tag { flex: 0 0 auto; padding: 2px 7px; border-radius: 4px; background: #202029; color: #a1a1aa; font-size: 10px; line-height: 1.4; }
.btn-xs { padding: 3px 9px; border: 1px solid #2a2a31; border-radius: 4px; background: #181820; color: #a1a1aa; cursor: pointer; font-size: 11px; }
.btn-xs:hover:not(:disabled) { background: #242431; color: #e4e4e7; }
.btn-xs:disabled { opacity: .45; cursor: not-allowed; }
.tab-pane { display: flex; flex-direction: column; height: 100%; min-height: 0; overflow: hidden; }
.tab-toolbar { display: flex; align-items: center; gap: 8px; flex-shrink: 0; padding: 10px 14px; border-bottom: 1px solid #1c1c21; }
.tab-input { flex: 1; padding: 6px 10px; border: 1px solid #2a2a31; border-radius: 5px; background: #111117; color: #d4d4d8; font-size: 12px; outline: 0; min-width: 0; }
.tab-input:focus { border-color: #2563eb; }
.tree-container { flex: 1; min-height: 0; overflow-y: auto; padding: 8px 0; }
.tree-meta { padding: 6px 14px 10px; color: #71717a; font-size: 11px; font-family: "JetBrains Mono", monospace; }
.tree-nodes { display: flex; flex-direction: column; }
.tree-node { border-bottom: 1px solid #15151c; }
.tn-row { display: flex; align-items: center; gap: 6px; padding: 6px 0; cursor: default; font-size: 12px; min-height: 32px; }
.tn-collapsible { cursor: pointer; }
.tn-collapsible:hover { background: #181825; }
.tn-chevron { display: inline-flex; align-items: center; justify-content: center; width: 16px; flex: 0 0 auto; transition: transform .15s; color: #52525b; }
.tn-chevron.open { transform: rotate(90deg); }
.tn-leaf { width: 16px; }
.tn-seq { color: #52525b; font-family: "JetBrains Mono", monospace; font-size: 10px; min-width: 26px; }
.tn-type { padding: 1px 5px; border-radius: 3px; font-size: 9px; font-weight: 700; line-height: 1.4; }
.type-table { color: #fdba74; background: rgba(251, 191, 36, .1); }
.type-header { color: #a78bfa; background: rgba(167, 139, 250, .1); }
.type-body { color: #67e8f9; background: rgba(103, 232, 249, .1); }
.tn-tokens { color: #52525b; font-family: "JetBrains Mono", monospace; font-size: 10px; min-width: 40px; }
.tn-path { color: #71717a; font-size: 11px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.tn-body .md-chunk { padding: 2px 0 8px 16px; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; font-size: 12px; line-height: 1.7; color: #d4d4d8; word-break: break-word; }
</style>
