<script setup lang="ts">
import { renderChunkMd } from '../../composables/useMarkdown'
import * as api from '../../composables/useKnowledgeApi'
import type { RetrieveDebugResponse, RetrievalTrace, TraceRow } from '../../types'

defineProps<{
  retrieveQuery: string
  retrieveTopK: number
  retrieveResp: RetrieveDebugResponse | null
  retrieveLoading: boolean
  retrieveError: string
  trace: RetrievalTrace | null
  traceRows: TraceRow[]
  filterText: string
  rerankStatusClass: string
  s2bStatusClass: string
  s2bStatusText: string
  rerankStatusText: string
}>()

defineEmits<{
  (e: 'update:retrieveQuery', v: string): void
  (e: 'update:retrieveTopK', v: number): void
  (e: 'fetch'): void
  (e: 'demoQuery', q: string): void
}>()

const STAGE_LABELS: { key: string; label: string }[] = [
  { key: 'denseCandidates', label: 'Dense 候选' },
  { key: 'lexicalCandidates', label: 'Lexical 候选' },
  { key: 'rrfCandidates', label: 'RRF 融合' },
  { key: 'diversityPooled', label: 'Diversity 去重' },
  { key: 'reranked', label: 'Rerank 重排' },
  { key: 'parentExpanded', label: '父块扩展' },
  { key: 'finalPassages', label: 'Final Passages' },
]

function stagesOf(resp: RetrieveDebugResponse | null, key: string): any[] {
  return (resp?.stages as Record<string, any[]> | undefined)?.[key] ?? []
}
</script>

<template>
  <div class="rp-layout">
    <div class="rp-toolbar">
      <input class="rp-input" :value="retrieveQuery" placeholder="输入 query，如：PSC 诊断 / 胰腺炎治疗" @keydown.enter="$emit('fetch')" @input="$emit('update:retrieveQuery', ($event.target as HTMLInputElement).value)" />
      <label class="rp-label">topK <select class="rp-select" :value="retrieveTopK" @change="$emit('update:retrieveTopK', Number(($event.target as HTMLSelectElement).value))"><option :value="3">3</option><option :value="5">5</option><option :value="10">10</option><option :value="20">20</option></select></label>
      <button class="rp-btn" :disabled="retrieveLoading || !retrieveQuery.trim()" @click="$emit('fetch')">{{ retrieveLoading ? '查询中' : '检索回放' }}</button>
      <span class="rp-sep" />
      <button class="rp-btn rp-btn-a" :disabled="retrieveLoading" @click="$emit('demoQuery', '儿童中心性肥胖用哪个指标筛查')">Case A</button>
      <button class="rp-btn rp-btn-b" :disabled="retrieveLoading" @click="$emit('demoQuery', '人工肝的主要治疗模式有哪些')">Case B</button>
    </div>
    <div class="rp-body">
      <div v-if="retrieveLoading" class="rp-placeholder">查询中...</div>
      <div v-else-if="retrieveError" class="rp-error">检索回放请求失败：{{ retrieveError }}</div>
      <template v-else-if="retrieveResp">
        <section class="rp-section" v-if="retrieveResp.queryPlan">
          <div class="rp-sec-hdr">Query Plan<span class="rp-sec-note">topK={{ retrieveResp.topK }}</span></div>
          <div class="rp-qp-grid"><div><span>query</span><em>{{ retrieveResp.query }}</em></div><div><span>intent</span><em>{{ retrieveResp.queryPlan.intent || '—' }}</em></div><div><span>filters</span><em>{{ filterText }}</em></div></div>
        </section>
        <div v-if="retrieveResp.abstained" class="rp-error"><b>Abstained</b> {{ retrieveResp.abstainReason }}</div>
        <section class="rp-section" v-if="trace">
          <div class="rp-sec-hdr">RetrievalTrace<span class="rp-sec-note">{{ trace.totalLatencyMs }}ms · mode={{ trace.effectiveMode }}</span></div>
          <div class="rp-trace-grid">
            <div class="rp-trace-cell" :class="trace.dense.executed ? 'tc-ok' : 'tc-off'"><span>Dense</span><em>{{ trace.dense.executed ? '已执行' : '未执行' }} · {{ trace.dense.candidateCount }}c · {{ trace.dense.latencyMs }}ms</em></div>
            <div class="rp-trace-cell" :class="trace.lexical.executed ? 'tc-ok' : 'tc-off'"><span>Lexical</span><em>{{ trace.lexical.executed ? '已执行' : '未执行' }} · {{ trace.lexical.candidateCount }}c · {{ trace.lexical.latencyMs }}ms</em></div>
            <div class="rp-trace-cell" :class="trace.rrf.executed ? 'tc-ok' : 'tc-off'"><span>RRF</span><em>k={{ trace.rrf.k }} · dW={{ trace.rrf.denseWeight }} · lW={{ trace.rrf.lexicalWeight }}</em></div>
            <div class="rp-trace-cell" :class="rerankStatusClass"><span>Rerank</span><em>{{ rerankStatusText }} · in={{ trace.rerank.inputCount }}/out={{ trace.rerank.outputCount }} · {{ trace.rerank.latencyMs }}ms</em></div>
            <div class="rp-trace-cell" :class="s2bStatusClass"><span>S2B</span><em>{{ s2bStatusText }} · parents={{ trace.smallToBig.expandedParentCount }}</em></div>
          </div>
        </section>
        <section class="rp-section" v-if="traceRows.length">
          <div class="rp-sec-hdr">Rank 迁移表<span class="rp-sec-note">{{ traceRows.length }} chunks</span></div>
          <div class="rp-table-scroll">
            <table class="rp-table">
              <thead><tr><th class="rp-th-id">候选</th><th>Dense</th><th>Lexical</th><th>RRF</th><th>Rerank</th><th>Final</th><th>Reason</th></tr></thead>
              <tbody>
                <template v-for="t in traceRows" :key="t.id">
                  <tr class="rp-tr" :class="{ 'rp-tr-promo': api.isPromoted(t) }" @click="t.expanded = !t.expanded">
                    <td class="rp-td-id"><span class="rp-mono">#{{ t.id }}</span><br><span class="rp-sub">{{ t.docId || '—' }}<template v-if="t.pageNo"> p{{ t.pageNo }}</template></span></td>
                    <td class="rp-td-rank" :class="{ 'rp-na': t.denseRank < 0 }">{{ api.rankLabel(t.denseRank) }}</td>
                    <td class="rp-td-rank" :class="{ 'rp-na': t.lexicalRank < 0 }">{{ api.rankLabel(t.lexicalRank) }}</td>
                    <td class="rp-td-rank" :class="{ 'rp-na': t.rrfRank < 0 }">{{ api.rankLabel(t.rrfRank) }}</td>
                    <td class="rp-td-rank rp-td-rr" :class="api.isPromoted(t) ? 'rp-up' : (api.isDemoted(t) ? 'rp-down' : '')"><template v-if="t.rerankRank > 0">{{ api.rankLabel(t.rerankRank) }}<span v-if="api.isPromoted(t)"> &#8593;</span><span v-else-if="api.isDemoted(t)"> &#8595;</span></template><span v-else class="rp-na">—</span></td>
                    <td class="rp-td-rank"><span v-if="t.finalRank > 0" class="rp-final">#{{ t.finalRank }}</span><span v-else class="rp-na">—</span></td>
                    <td class="rp-td-reason"><span v-for="code in t.reasonCodes" :key="code" class="rp-badge" :class="{ 'rp-badge-up': code === 'RERANK_PROMOTED', 'rp-badge-warn': code === 'RERANK_DEMOTED' || code === 'PARENT_EXPANDED' }">{{ code }}</span><span v-if="!t.reasonCodes.length" class="rp-na">—</span></td>
                  </tr>
                  <tr v-if="t.expanded" class="rp-tr-exp">
                    <td colspan="7">
                      <div class="rp-prov"><span>doc</span><em>{{ t.docId || '—' }}</em><span>page</span><em>{{ t.pageNo || '—' }}</em><span>heading</span><em>{{ t.headingPath || '—' }}</em><span>parent</span><em>{{ t.parentChunkId || '—' }}</em></div>
                      <div class="rp-prov-chunk">
                        <div class="md-chunk" v-html="renderChunkMd(t.content || '—', undefined, retrieveQuery)"></div>
                      </div>
                    </td>
                  </tr>
                </template>
              </tbody>
            </table>
          </div>
        </section>
        <section class="rp-section" v-for="stage in STAGE_LABELS" :key="stage.key">
          <div class="rp-sec-hdr">{{ stage.label }}<span class="rp-sec-note">{{ stagesOf(retrieveResp, stage.key).length }} chunks</span></div>
          <div v-if="stagesOf(retrieveResp, stage.key).length" class="rp-stage-cards">
            <div v-for="h in stagesOf(retrieveResp, stage.key)" :key="String(h.chunkId)" class="rp-card">
              <div class="rp-card-hdr"><span class="rp-rank">#{{ h.rank }}</span><span class="rp-score-num">{{ h.score.toFixed(4) }}</span><span class="rp-card-id">{{ h.chunkId }}<template v-if="h.docId"> · {{ h.docId }}</template></span></div>
              <div class="rp-card-body"><div class="md-chunk" v-html="renderChunkMd(api.clip(h.content, 320), undefined, retrieveQuery)"></div></div>
            </div>
          </div>
          <div v-else class="rp-empty">本阶段无候选</div>
        </section>
      </template>
      <div v-else class="rp-placeholder">输入 query 后点击检索回放</div>
    </div>
  </div>
</template>

<style scoped>
.rp-layout { display: flex; flex-direction: column; height: 100%; min-height: 0; overflow: hidden; }
.rp-toolbar { flex-shrink: 0; display: flex; align-items: center; gap: 8px; padding: 10px 14px; border-bottom: 1px solid #1c1c21; }
.rp-input { flex: 1; padding: 6px 10px; border: 1px solid #2a2a31; border-radius: 5px; background: #111117; color: #d4d4d8; font-size: 12px; outline: 0; min-width: 0; max-width: 360px; }
.rp-input:focus { border-color: #2563eb; }
.rp-label { display: flex; align-items: center; gap: 5px; color: #71717a; font-size: 11px; }
.rp-select { padding: 4px 6px; border: 1px solid #2a2a31; border-radius: 4px; background: #111117; color: #d4d4d8; font-size: 11px; outline: 0; }
.rp-btn { padding: 3px 9px; border: 1px solid #2a2a31; border-radius: 4px; background: #181820; color: #a1a1aa; cursor: pointer; font-size: 11px; }
.rp-btn:hover:not(:disabled) { background: #242431; color: #e4e4e7; }
.rp-btn:disabled { opacity: .45; cursor: not-allowed; }
.rp-sep { width: 1px; height: 18px; background: #232330; margin: 0 2px; }
.rp-btn-a { color: #86efac; border-color: rgba(34,197,94,.4); }
.rp-btn-b { color: #93c5fd; border-color: rgba(59,130,246,.4); }
.rp-body { flex: 1; min-height: 0; overflow-y: auto; padding: 10px 14px; }
.rp-placeholder { display: flex; height: 100%; align-items: center; justify-content: center; color: #71717a; }
.rp-error { padding: 10px 14px; margin-bottom: 8px; border: 1px solid #ef4444; border-radius: 6px; background: rgba(239,68,68,.08); color: #fca5a5; font-size: 12px; }
.rp-error b { display: block; font-size: 13px; margin-bottom: 4px; }
.rp-section { margin-bottom: 12px; border: 1px solid #1c1c21; border-radius: 6px; background: #111117; overflow: hidden; }
.rp-sec-hdr { display: flex; justify-content: space-between; align-items: center; padding: 8px 12px; border-bottom: 1px solid #1c1c21; color: #e4e4e7; font-size: 12px; font-weight: 700; }
.rp-sec-note { color: #52525b; font-family: "JetBrains Mono", monospace; font-size: 10px; font-weight: 400; }
.rp-qp-grid { padding: 8px 12px; display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 4px 16px; }
.rp-qp-grid div { display: flex; flex-direction: column; gap: 2px; padding: 4px 0; }
.rp-qp-grid span { color: #71717a; font-size: 9px; text-transform: uppercase; letter-spacing: .04em; }
.rp-qp-grid em { color: #d4d4d8; font-size: 12px; font-style: normal; word-break: break-word; }
.rp-trace-grid { padding: 10px 12px; display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 6px; }
.rp-trace-cell { border: 1px solid #232330; border-radius: 5px; padding: 8px 10px; background: #0e0e14; display: flex; flex-direction: column; gap: 3px; }
.rp-trace-cell span { font-size: 9px; color: #71717a; text-transform: uppercase; letter-spacing: .04em; }
.rp-trace-cell em { font-size: 11px; color: #d4d4d8; font-family: "JetBrains Mono", monospace; font-style: normal; }
.tc-ok { border-color: rgba(34,197,94,.35); }
.tc-warn { border-color: rgba(245,158,11,.4); }
.tc-off { opacity: .7; }
.rp-table-scroll { overflow-x: auto; }
.rp-table { width: 100%; min-width: 700px; border-collapse: collapse; font-size: 11px; }
.rp-table th { padding: 6px 8px; border-bottom: 1px solid #1c1c21; color: #71717a; font-size: 9px; font-weight: 700; text-align: left; text-transform: uppercase; letter-spacing: .06em; white-space: nowrap; }
.rp-table td { padding: 7px 8px; border-bottom: 1px solid #15151c; vertical-align: top; }
.rp-tr { cursor: pointer; }
.rp-tr:hover td { background: #181825; }
.rp-tr:last-child td { border-bottom: 0; }
.rp-tr-promo td { background: rgba(34,197,94,.06); }
.rp-tr-promo:hover td { background: rgba(34,197,94,.12); }
.rp-th-id { min-width: 120px; }
.rp-td-id { min-width: 120px; }
.rp-mono { font-family: "JetBrains Mono", monospace; font-size: 10px; color: #52525b; }
.rp-sub { font-size: 9px; color: #71717a; font-family: "JetBrains Mono", monospace; }
.rp-td-rank { font-family: "JetBrains Mono", monospace; font-size: 10px; color: #d4d4d8; white-space: nowrap; }
.rp-td-rr { font-weight: 700; }
.rp-na { color: #3a3a43; }
.rp-up { color: #86efac; }
.rp-down { color: #fca5a5; }
.rp-final { color: #fbbf24; font-weight: 700; }
.rp-td-reason { max-width: 200px; }
.rp-badge { display: inline-block; margin: 1px 3px 1px 0; padding: 1px 5px; border-radius: 3px; font-size: 9px; font-family: "JetBrains Mono", monospace; color: #a1a1aa; background: #181825; border: 1px solid #232330; white-space: nowrap; }
.rp-badge-up { color: #16a34a; background: rgba(34,197,94,.12); border-color: rgba(34,197,94,.4); font-weight: 700; }
.rp-badge-warn { color: #d97706; background: rgba(245,158,11,.12); border-color: rgba(245,158,11,.4); }
.rp-tr-exp td { background: #0e0e14 !important; padding: 0 !important; }
.rp-prov { padding: 10px 14px 6px; display: flex; flex-wrap: wrap; gap: 2px 12px; }
.rp-prov span { color: #52525b; font-size: 8px; text-transform: uppercase; letter-spacing: .04em; }
.rp-prov em { color: #d4d4d8; font-size: 11px; font-family: "JetBrains Mono", monospace; font-style: normal; margin-right: 8px; word-break: break-all; }
.rp-prov-chunk { padding: 4px 14px 12px; }
.rp-stage-cards { padding: 0; }
.rp-card { border-bottom: 1px solid #1c1c21; }
.rp-card:last-child { border-bottom: 0; }
.rp-card-hdr { display: flex; align-items: center; gap: 8px; padding: 6px 12px; background: #0b0b11; min-height: 32px; }
.rp-rank { color: #52525b; font-family: "JetBrains Mono", monospace; font-size: 11px; font-weight: 700; min-width: 24px; }
.rp-score-num { color: #d4d4d8; font-family: "JetBrains Mono", monospace; font-size: 11px; font-weight: 700; min-width: 50px; }
.rp-card-id { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; color: #71717a; font-size: 10px; font-family: "JetBrains Mono", monospace; }
.rp-card-body { padding: 8px 14px; min-height: 24px; }
.rp-card-body .md-chunk { display: block; word-break: break-word; overflow-wrap: break-word; font-size: 12px; line-height: 1.65; color: #d4d4d8; }
.rp-card-body .md-chunk table { display: block; overflow-x: auto; max-width: 100%; }
.rp-card-body .md-chunk p, .rp-card-body .md-chunk ul, .rp-card-body .md-chunk ol { margin: 4px 0; }
.rp-card-body .md-chunk h1, .rp-card-body .md-chunk h2, .rp-card-body .md-chunk h3 { margin: 6px 0 3px; color: #e4e4e7; }
.rp-card-body .md-chunk pre { margin: 4px 0; padding: 6px 8px; border-radius: 4px; background: #0b0b11; font-size: 11px; overflow-x: auto; white-space: pre-wrap; }
.rp-card-body .md-chunk blockquote { margin: 4px 0; padding: 4px 10px; border-left: 3px solid #2563eb; color: #a1a1aa; }
.rp-empty { padding: 18px 12px; color: #52525b; font-size: 12px; text-align: center; min-height: 48px; display: flex; align-items: center; justify-content: center; }
.md-chunk { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; font-size: 12px; line-height: 1.7; color: #d4d4d8; word-break: break-word; }
.md-chunk table th, .md-chunk table td { padding: 4px 8px; border: 1px solid #2a2a31; font-size: 11px; }
.md-chunk table th { background: #181825; color: #e4e4e7; font-weight: 700; }
.md-chunk table td { color: #d4d4d8; }
.md-chunk code { font-family: "JetBrains Mono", "Fira Code", monospace; font-size: 11px; background: #181825; padding: 1px 4px; border-radius: 3px; }
.md-chunk a { color: #60a5fa; text-decoration: underline; }
</style>
