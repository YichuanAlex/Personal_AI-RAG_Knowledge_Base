<script setup lang="ts">
import * as api from '../../composables/useKnowledgeApi'
import type { AblationBenchmark } from '../../types'

defineProps<{
  ablationData: AblationBenchmark | null
  ablationLoading: boolean
  isRealBge: boolean
  lexicalOnlyRecall: number | null
}>()

defineEmits<{
  (e: 'refresh'): void
}>()
</script>

<template>
  <div class="tab-pane">
    <div class="tab-toolbar"><span class="abl-ablation-title">Retrieval Ablation Benchmark</span><button class="btn-xs" :disabled="ablationLoading" @click="$emit('refresh')">{{ ablationLoading ? '加载中' : '刷新' }}</button></div>
    <div class="abl-container">
      <div v-if="ablationLoading" class="pane-loading">加载中...</div>
      <template v-else-if="ablationData">
        <div class="abl-meta">
          <span>跑分日期: {{ ablationData.date }}</span>
          <span class="abl-bge-badge" :class="isRealBge ? 'ok' : 'bad'">{{ isRealBge ? '真 BGE' : '模拟 BGE' }}</span>
          <span v-if="ablationData.embedder" class="abl-meta-sub">embedder: {{ ablationData.embedder }}</span>
          <span v-if="ablationData.reranker" class="abl-meta-sub">reranker: {{ ablationData.reranker }}</span>
          <span v-if="ablationData.corpus" class="abl-meta-sub">corpus: {{ ablationData.corpus }}</span>
          <span v-if="ablationData.golden" class="abl-bge-badge" :class="ablationData.golden.includes('REVIEWED') ? 'golden-reviewed' : 'bad'">golden: {{ ablationData.golden }}</span>
        </div>
        <div v-if="lexicalOnlyRecall !== null" class="abl-honest" :class="lexicalOnlyRecall === 0 ? 'abl-honest-warn' : ''">LEXICAL_ONLY recall@5 = {{ api.fmtMetric(lexicalOnlyRecall) }}</div>
        <div class="abl-table-wrap">
          <table class="abl-table">
            <thead><tr><th>方案</th><th>R@1</th><th>R@3</th><th>R@5</th><th>R@10</th><th>MRR@10</th><th>nDCG@10</th></tr></thead>
            <tbody>
              <tr v-for="r in ablationData.results" :key="r.mode">
                <td class="abl-mode"><span class="abl-dot" :style="{ background: api.modeColor(r.mode) }" />{{ r.mode }}</td>
                <td :class="api.ablBestClass(r.metrics, 'recall@1', ablationData.results)">{{ api.fmtMetric(r.metrics['recall@1']) }}</td>
                <td :class="api.ablBestClass(r.metrics, 'recall@3', ablationData.results)">{{ api.fmtMetric(r.metrics['recall@3']) }}</td>
                <td :class="api.ablBestClass(r.metrics, 'recall@5', ablationData.results)">{{ api.fmtMetric(r.metrics['recall@5']) }}</td>
                <td :class="api.ablBestClass(r.metrics, 'recall@10', ablationData.results)">{{ api.fmtMetric(r.metrics['recall@10']) }}</td>
                <td :class="api.ablBestClass(r.metrics, 'MRR@10', ablationData.results)">{{ api.fmtMetric(r.metrics['MRR@10']) }}</td>
                <td :class="api.ablBestClass(r.metrics, 'nDCG@10', ablationData.results)">{{ api.fmtMetric(r.metrics['nDCG@10']) }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="abl-note">数值加粗高亮 = 该指标最优方案</div>
      </template>
      <div v-else class="pane-hint">加载 benchmark 数据...</div>
    </div>
  </div>
</template>

<style scoped>
.tab-pane { display: flex; flex-direction: column; height: 100%; min-height: 0; overflow: hidden; }
.tab-toolbar { display: flex; align-items: center; gap: 8px; flex-shrink: 0; padding: 10px 14px; border-bottom: 1px solid #1c1c21; }
.abl-ablation-title { color: #e4e4e7; font-size: 13px; font-weight: 700; }
.btn-xs { padding: 3px 9px; border: 1px solid #2a2a31; border-radius: 4px; background: #181820; color: #a1a1aa; cursor: pointer; font-size: 11px; }
.btn-xs:hover:not(:disabled) { background: #242431; color: #e4e4e7; }
.btn-xs:disabled { opacity: .45; cursor: not-allowed; }
.abl-container { flex: 1; min-height: 0; overflow-y: auto; padding: 10px 14px; display: flex; flex-direction: column; gap: 10px; }
.abl-meta { display: flex; align-items: center; gap: 10px; padding: 8px 10px; color: #71717a; font-size: 11px; }
.abl-meta-sub { color: #52525b; font-size: 10px; }
.abl-honest { font-size: 10px; padding: 4px 10px; border-radius: 4px; margin: 0 12px 6px; color: #a1a1aa; background: #0e0e14; border: 1px solid #232330; }
.abl-honest-warn { color: #fca5a5; border-color: rgba(239, 68, 68, .35); background: rgba(239, 68, 68, .06); }
.abl-bge-badge { padding: 1px 6px; border-radius: 3px; font-size: 10px; font-weight: 700; }
.abl-bge-badge.ok { color: #22c55e; background: rgba(34, 197, 94, .1); }
.abl-bge-badge.bad { color: #ef4444; background: rgba(239, 68, 68, .1); }
.abl-bge-badge.golden-reviewed { color: #d97706; background: rgba(217, 119, 6, .1); }
.abl-table-wrap { overflow-x: auto; }
.abl-table { width: 100%; border-collapse: collapse; font-size: 11px; min-width: 700px; }
.abl-table th { padding: 7px 8px; border-bottom: 1px solid #1c1c21; color: #71717a; font-size: 10px; font-weight: 700; text-align: left; letter-spacing: .06em; text-transform: uppercase; white-space: nowrap; }
.abl-table td { padding: 7px 8px; border-bottom: 1px solid #15151c; color: #d4d4d8; font-size: 11px; font-family: "JetBrains Mono", monospace; }
.abl-table tr:last-child td { border-bottom: 0; }
.abl-table tr:hover td { background: #181825; }
.abl-mode { display: flex; align-items: center; gap: 6px; color: #e4e4e7; font-weight: 600; }
.abl-dot { width: 8px; height: 8px; border-radius: 50%; flex: 0 0 auto; }
.abl-best { color: #86efac; font-weight: 700; }
.abl-note { color: #52525b; font-size: 10px; padding: 2px 0; }
.pane-loading, .pane-hint { display: flex; height: 100%; align-items: center; justify-content: center; flex-direction: column; gap: 8px; color: #71717a; }
</style>
