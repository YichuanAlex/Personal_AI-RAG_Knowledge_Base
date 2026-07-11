<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { renderChunkMd } from '../../composables/useMarkdown'
import { sanitizePreview, selectEvidenceSpan, highlightSpan } from '../../composables/useEvidence'
import * as api from '../../composables/useKnowledgeApi'
import type { RetrievalTestHit, DocItem, ChunkFull } from '../../types'

const props = defineProps<{
  testQuery: string
  testMode: 'bm25_only' | 'vector_only' | 'hybrid' | 'hybrid_rerank'
  testTopK: number
  testResp: RetrievalTestHit[]
  testLoading: boolean
  testError: string
  retrievalScope: 'current_document' | 'current_scope' | 'all'
  selectedDoc: DocItem | null
  docChunks: ChunkFull[]
  docChunksLoading: boolean
}>()

const emit = defineEmits<{
  (e: 'update:testQuery', v: string): void
  (e: 'update:testMode', v: string): void
  (e: 'update:testTopK', v: number): void
  (e: 'update:retrievalScope', v: string): void
  (e: 'fetch'): void
  (e: 'locate', seq: number): void
}>()

const expandedChunk = ref<Set<string>>(new Set())
const rawView = ref<Set<string>>(new Set())
const detailOpen = ref<Set<string>>(new Set())

const toggle = (set: 'expandedChunk' | 'detailOpen' | 'rawView', id: string) => {
  const target = set === 'expandedChunk' ? expandedChunk : set === 'detailOpen' ? detailOpen : rawView
  const s = new Set(target.value)
  s.has(id) ? s.delete(id) : s.add(id)
  target.value = s
}

const runtime = computed(() => {
  const first = props.testResp[0]
  const truth = api.deriveRuntimeTruth(first?.scoreSource)
  return {
    requested: props.testMode,
    effective: truth.effectiveMode,
    rerank: truth.rerankStatus,
    scoreSource: first?.scoreSource ?? '—',
    mismatch: props.testResp.length > 0 && truth.effectiveMode !== props.testMode,
  }
})
const scopeLabel = (s: string) => ({ current_document: '当前文档', current_scope: '当前知识库', all: '全部知识库' }[s] ?? s)

const docShort = (docId?: string) => {
  const t = props.selectedDoc && (props.selectedDoc.docId === docId) ? (props.selectedDoc.title ?? docId) : docId
  return (t ?? '').replace(/\.pdf$/i, '').slice(0, 26)
}
const headingFirst = (hp?: string) => {
  if (!hp) return ''
  try { const a = JSON.parse(hp); return Array.isArray(a) ? (a[a.length - 1] ?? '') : String(hp) } catch { return hp }
}
const rankJourney = (h: RetrievalTestHit) =>
  `Dense ${api.formatRank(h.denseRank)} → Lexical ${api.formatRank(h.lexicalRank)} → RRF ${api.formatRank(h.rrfRank)} → Rerank ${api.formatRank(h.rerankRank)} → Final ${api.formatRank(h.finalRank)}`

const chunkNo = (id?: string) => (id?.includes('#') ? id.split('#')[1] : id)

// 每条 hit 的 EvidenceSpan(query-focused, raw excerpt)
const spanOf = (h: RetrievalTestHit) => selectEvidenceSpan(h.content, props.testQuery, h.id)

// 绿色区: 定位到 Top hits 的 evidence span(非生成答案)。相邻 statement 连续展示。
const topSpans = computed(() => {
  const out: { text: string; ordinal?: string; chunkNo?: string; fallback: boolean }[] = []
  const hits = props.testResp.slice(0, 3)
  let baseScore = 0
  for (let i = 0; i < hits.length; i++) {
    const sp = spanOf(hits[i])
    if (!sp) continue
    if (i === 0) baseScore = sp.score
    // 只纳入与 Top1 相关度相当的后续 span(避免噪声), 或本身高分
    if (i > 0 && sp.score < Math.max(0.4, baseScore * 0.45)) continue
    const ord = statementOrdinal(hits[i].content)
    out.push({ text: sp.text, ordinal: ord, chunkNo: chunkNo(hits[i].id), fallback: sp.spanFallback })
  }
  return out
})

function statementOrdinal(content: string): string | undefined {
  const m = sanitizePreview(content).match(/^\s*(\d{1,3}|[A-Za-z])[.、．)]\s/)
  return m ? m[1] : undefined
}

const spanChunkLabel = computed(() => {
  const ords = topSpans.value.map(s => s.ordinal).filter(Boolean)
  const cn = topSpans.value[0]?.chunkNo
  if (ords.length && cn) return `Statement ${ords.join('–')} · Chunk #${cn}`
  if (cn) return `Chunk #${cn}`
  return ''
})

const renderSpan = (h: RetrievalTestHit) => {
  const sp = spanOf(h)
  if (!sp) return ''
  return highlightSpan(sp.text, props.testQuery)
}
const spanFallback = (h: RetrievalTestHit) => spanOf(h)?.spanFallback ?? false

watch(() => props.testResp, () => { expandedChunk.value = new Set(); detailOpen.value = new Set(); rawView.value = new Set() })
</script>

<template>
  <div class="tab-pane">
    <div class="tab-toolbar">
      <input class="tab-input tab-input-wide" :value="testQuery" placeholder="输入 query" @keydown.enter="$emit('fetch')" @input="emit('update:testQuery', ($event.target as HTMLInputElement).value)" />
      <label class="topk-label">模式<select class="tab-select" :value="testMode" @change="emit('update:testMode', ($event.target as HTMLSelectElement).value)">
        <option value="hybrid_rerank">Hybrid + Rerank</option>
        <option value="hybrid">Hybrid (RRF)</option>
        <option value="vector_only">Dense Only</option>
        <option value="bm25_only">BM25 Only</option>
      </select></label>
      <label class="topk-label">范围<select class="tab-select" :value="retrievalScope" @change="emit('update:retrievalScope', ($event.target as HTMLSelectElement).value)">
        <option value="current_document">当前文档</option>
        <option value="current_scope">当前知识库</option>
        <option value="all">全部知识库</option>
      </select></label>
      <label class="topk-label">topK<select class="tab-select" :value="testTopK" @change="emit('update:testTopK', Number(($event.target as HTMLSelectElement).value))"><option :value="3">3</option><option :value="5">5</option><option :value="10">10</option><option :value="20">20</option></select></label>
      <button class="btn-xs" :disabled="testLoading || !testQuery.trim()" @click="$emit('fetch')">{{ testLoading ? '检索中' : '检索' }}</button>
    </div>

    <div v-if="retrievalScope === 'current_document' && !selectedDoc" class="rt-warn">当前范围为「当前文档」，请先在左侧选择一个文档。</div>
    <div v-if="retrievalScope === 'all'" class="rt-hint-inline">跨知识库检索可能返回不同知识域中的相同内容（同一指南可能存在于多个 scope）。</div>

    <div class="rt-container">
      <div v-if="testLoading" class="pane-loading">检索中...</div>
      <div v-else-if="testError && !testResp.length" class="pane-error">{{ testError }}</div>
      <template v-else-if="testResp.length">
        <div class="rt-runtime" :class="{ mismatch: runtime.mismatch }">
          <span class="rt-rt-title">本次执行</span>
          <span class="rt-badge">{{ api.modeLabel(runtime.effective) }}</span>
          <span class="rt-badge" :class="runtime.rerank === 'ACTIVE' ? 'ok' : runtime.rerank === 'DEGRADED' ? 'warn' : 'off'">Rerank {{ runtime.rerank }}</span>
          <span class="rt-badge dim">范围 {{ scopeLabel(retrievalScope) }}</span>
          <span class="rt-badge dim">{{ testResp.length }} results</span>
          <span v-if="runtime.mismatch" class="rt-badge warn">请求 {{ api.modeLabel(runtime.requested) }} ≠ 实际 {{ api.modeLabel(runtime.effective) }}</span>
        </div>

        <!-- Evidence Span 定位(绿色): 原文摘取, 非生成答案 -->
        <div v-if="topSpans.length" class="rt-top-ev">
          <div class="rt-top-ev-h">
            <span>最相关证据定位 · 基于 Top1 chunk 原文，不是生成答案</span>
            <span v-if="spanChunkLabel" class="rt-span-loc">{{ spanChunkLabel }}</span>
          </div>
          <div v-for="(sp, i) in topSpans" :key="i" class="rt-span-line" :class="{ fb: sp.fallback }">
            <span v-if="sp.ordinal" class="rt-span-ord">{{ sp.ordinal }}</span>
            <span class="rt-span-text" v-html="highlightSpan(sp.text, testQuery)"></span>
          </div>
        </div>

        <div class="rt-card-list">
          <div v-for="(hit, i) in testResp" :key="hit.id ?? i" class="rt-card" :class="{ top: i === 0 }">
            <div class="rt-card-header">
              <span class="rt-rank">#{{ hit.finalRank && hit.finalRank > 0 ? hit.finalRank : i + 1 }}</span>
              <span v-if="i === 0" class="rt-topbadge">TOP EVIDENCE</span>
              <span class="rt-title">{{ docShort(hit.docId) }}</span>
              <span v-if="hit.pageNo" class="rt-meta-chip">p.{{ hit.pageNo }}</span>
              <span class="rt-meta-chip">{{ hit.id?.includes('#') ? 'Chunk #' + chunkNo(hit.id) : hit.id }}</span>
              <span v-if="headingFirst(hit.headingPath)" class="rt-meta-chip dim">{{ headingFirst(hit.headingPath) }}</span>
            </div>
            <div class="rt-journey">{{ rankJourney(hit) }}</div>
            <div class="rt-card-body">
              <!-- 默认: EvidenceSpan(高亮 anchors + 数字/单位); 展开所属 Chunk 才看整块 -->
              <template v-if="expandedChunk.has(hit.id)">
                <div v-if="rawView.has(hit.id)" class="md-chunk" v-html="renderChunkMd(hit.content, undefined, testQuery)"></div>
                <div v-else class="rt-evidence">{{ sanitizePreview(hit.content) }}</div>
              </template>
              <template v-else>
                <div class="rt-span-badge">EVIDENCE SPAN<span v-if="spanFallback(hit)" class="rt-fb"> · fallback</span></div>
                <div class="rt-evidence" v-html="renderSpan(hit)"></div>
              </template>
            </div>
            <div class="rt-card-actions">
              <button class="rt-act" @click="toggle('expandedChunk', hit.id)">{{ expandedChunk.has(hit.id) ? '收起 Chunk' : '展开所属 Chunk' }}</button>
              <button v-if="expandedChunk.has(hit.id)" class="rt-act" @click="toggle('rawView', hit.id)">{{ rawView.has(hit.id) ? 'Rendered' : 'Raw' }}</button>
              <button class="rt-act" @click="emit('locate', Number(chunkNo(hit.id)))">定位 Chunk</button>
              <button class="rt-act" @click="toggle('detailOpen', hit.id)">{{ detailOpen.has(hit.id) ? '收起详情' : '查看详情' }}</button>
              <span v-if="runtime.rerank === 'ACTIVE'" class="rt-relevance">rerank 相关度 {{ hit.score.toFixed(4) }}</span>
            </div>
            <div v-if="detailOpen.has(hit.id)" class="rt-detail">
              <div><span>docId</span><b>{{ hit.docId ?? '—' }}</b></div>
              <div><span>chunk id</span><b>{{ hit.id ?? '—' }}</b></div>
              <div><span>scoreSource</span><b>{{ hit.scoreSource ?? '—' }}</b></div>
              <div><span>page</span><b>{{ hit.pageNo ?? '—' }}</b></div>
              <div><span>headingPath</span><b>{{ headingFirst(hit.headingPath) || '—' }}</b></div>
              <div><span>Dense</span><b>{{ api.formatRank(hit.denseRank) }}</b></div>
              <div><span>Lexical</span><b>{{ api.formatRank(hit.lexicalRank) }}</b></div>
              <div><span>RRF</span><b>{{ api.formatRank(hit.rrfRank) }}</b></div>
              <div><span>Rerank</span><b>{{ api.formatRank(hit.rerankRank) }}</b></div>
              <div><span>Final</span><b>{{ api.formatRank(hit.finalRank) }}</b></div>
              <div><span>score</span><b>{{ hit.score.toFixed(5) }}</b></div>
            </div>
          </div>
        </div>
        <div class="rt-foot-hint">证据单元树 / Parent-Child 层级见「切块预览」Tab；点「定位 Chunk」可跳转高亮。</div>
      </template>
      <div v-else class="pane-hint">{{ testError || '输入 query 后点检索，查看证据检索结果' }}</div>
    </div>
  </div>
</template>

<style scoped>
.tab-pane { display: flex; flex-direction: column; height: 100%; min-height: 0; overflow: hidden; }
.tab-toolbar { display: flex; align-items: center; gap: 8px; flex-shrink: 0; padding: 10px 14px; border-bottom: 1px solid #1c1c21; }
.tab-input { flex: 1; padding: 6px 10px; border: 1px solid #2a2a31; border-radius: 5px; background: #111117; color: #d4d4d8; font-size: 12px; outline: 0; min-width: 0; }
.tab-input:focus { border-color: #2563eb; }
.tab-input-wide { max-width: 340px; }
.tab-select { padding: 4px 6px; border: 1px solid #2a2a31; border-radius: 4px; background: #111117; color: #d4d4d8; font-size: 11px; outline: 0; }
.topk-label { display: flex; align-items: center; gap: 5px; color: #71717a; font-size: 11px; }
.btn-xs { padding: 3px 9px; border: 1px solid #2a2a31; border-radius: 4px; background: #181820; color: #a1a1aa; cursor: pointer; font-size: 11px; }
.btn-xs:hover:not(:disabled) { background: #242431; color: #e4e4e7; }
.btn-xs:disabled { opacity: .45; cursor: not-allowed; }
.rt-warn { margin: 8px 14px 0; padding: 7px 10px; border-radius: 5px; background: rgba(234,179,8,.1); color: #fde68a; font-size: 11px; }
.rt-hint-inline { margin: 8px 14px 0; padding: 6px 10px; border-radius: 5px; background: rgba(37,99,235,.08); color: #93c5fd; font-size: 11px; }
.rt-container { flex: 1; min-height: 0; overflow-y: auto; padding: 10px 14px; }
.pane-loading, .pane-hint, .pane-error { display: flex; height: 100%; align-items: center; justify-content: center; color: #71717a; }
.pane-error { color: #fca5a5; }
.rt-runtime { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 8px 10px; border: 1px solid #1c1c21; border-radius: 6px; background: #0b0b11; margin-bottom: 10px; }
.rt-runtime.mismatch { border-color: rgba(239,68,68,.4); background: rgba(239,68,68,.06); }
.rt-rt-title { color: #71717a; font-size: 11px; font-weight: 700; }
.rt-badge { padding: 2px 8px; border-radius: 4px; background: #202029; color: #a1a1aa; font-size: 10px; font-weight: 600; }
.rt-badge.ok { color: #86efac; background: rgba(34,197,94,.12); }
.rt-badge.warn { color: #fca5a5; background: rgba(239,68,68,.12); }
.rt-badge.off { color: #71717a; }
.rt-badge.dim { color: #71717a; background: transparent; border: 1px solid #1c1c21; }
.rt-top-ev { margin-bottom: 12px; padding: 10px 12px; border: 1px solid #1c2b1c; border-radius: 6px; background: rgba(34,197,94,.05); }
.rt-top-ev-h { display: flex; align-items: center; justify-content: space-between; gap: 8px; color: #86efac; font-size: 10px; font-weight: 700; margin-bottom: 8px; letter-spacing: .04em; }
.rt-span-loc { color: #4ade80; background: rgba(34,197,94,.12); padding: 1px 7px; border-radius: 3px; font-family: "JetBrains Mono", monospace; }
.rt-span-line { display: flex; gap: 8px; align-items: baseline; padding: 4px 0; color: #e4e4e7; font-size: 13px; line-height: 1.75; }
.rt-span-line.fb { opacity: .7; }
.rt-span-ord { flex: 0 0 auto; min-width: 20px; height: 20px; display: inline-flex; align-items: center; justify-content: center; border-radius: 4px; background: rgba(251,191,36,.15); color: #fbbf24; font-family: "JetBrains Mono", monospace; font-size: 11px; font-weight: 700; padding: 0 5px; }
.rt-span-text { min-width: 0; }
.rt-card-list { display: flex; flex-direction: column; gap: 8px; }
.rt-card { border: 1px solid #1c1c21; border-radius: 6px; background: #111117; overflow: hidden; }
.rt-card.top { border-color: rgba(34,197,94,.35); }
.rt-card-header { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 8px 10px; border-bottom: 1px solid #1c1c21; background: #0b0b11; }
.rt-rank { color: #52525b; font-family: "JetBrains Mono", monospace; font-size: 12px; font-weight: 700; min-width: 22px; }
.rt-topbadge { padding: 1px 7px; border-radius: 3px; background: rgba(34,197,94,.15); color: #4ade80; font-size: 9px; font-weight: 700; }
.rt-title { color: #e4e4e7; font-size: 12px; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 240px; }
.rt-meta-chip { padding: 1px 6px; border-radius: 3px; background: #181820; color: #a1a1aa; font-size: 10px; }
.rt-meta-chip.dim { background: transparent; color: #52525b; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 220px; }
.rt-journey { padding: 6px 10px; color: #6366f1; font-family: "JetBrains Mono", monospace; font-size: 10px; border-bottom: 1px solid #15151c; }
.rt-card-body { padding: 8px 10px; }
.rt-span-badge { display: inline-block; margin-bottom: 6px; padding: 1px 7px; border-radius: 3px; background: rgba(34,197,94,.12); color: #4ade80; font-size: 9px; font-weight: 700; }
.rt-fb { color: #fbbf24; }
.rt-evidence { font-size: 12px; line-height: 1.7; color: #d4d4d8; white-space: pre-wrap; word-break: break-word; }
.rt-card-actions { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; padding: 6px 10px; border-top: 1px solid #15151c; }
.rt-act { padding: 2px 8px; border: 1px solid #2a2a31; border-radius: 4px; background: #181820; color: #a1a1aa; cursor: pointer; font-size: 10px; }
.rt-act:hover { background: #242431; color: #e4e4e7; }
.rt-relevance { margin-left: auto; color: #52525b; font-family: "JetBrains Mono", monospace; font-size: 10px; }
.rt-detail { display: grid; grid-template-columns: repeat(2, minmax(0,1fr)); gap: 4px 12px; padding: 8px 10px; border-top: 1px solid #15151c; background: #0b0b11; }
.rt-detail div { display: flex; justify-content: space-between; gap: 8px; font-size: 10px; }
.rt-detail span { color: #71717a; }
.rt-detail b { color: #c4c4cc; font-family: "JetBrains Mono", monospace; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.rt-foot-hint { margin-top: 14px; padding-top: 10px; border-top: 1px solid #1c1c21; color: #52525b; font-size: 11px; }
.md-chunk { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; font-size: 12px; line-height: 1.7; color: #d4d4d8; word-break: break-word; }
:deep(mark.hl) { background: rgba(234,179,8,.28); color: #fde68a; padding: 0 2px; border-radius: 2px; font-weight: 600; }
:deep(mark.hl-num) { background: rgba(96,165,250,.28); color: #bfdbfe; padding: 0 2px; border-radius: 2px; font-weight: 700; }
</style>
