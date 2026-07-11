<script setup lang="ts">
import { computed, ref, watch, nextTick } from 'vue'
import { sanitizePreview } from '../../composables/useEvidence'
import type { ChunkFull, DocItem, RetrievalTestHit } from '../../types'

const props = defineProps<{
  selectedDoc: DocItem | null
  docChunks: ChunkFull[]
  docChunksLoading: boolean
  testResp: RetrievalTestHit[]
  locateSeq: number | null
}>()

const emit = defineEmits<{ (e: 'back'): void }>()

const collapsed = ref<Set<number>>(new Set())
const expandedBody = ref<Set<number>>(new Set())
const highlightSeq = ref<number | null>(null)
const rowRefs = ref<Record<number, HTMLElement | null>>({})

const hitIds = computed(() => new Set(props.testResp.map(h => h.id)))
const top1Id = computed(() => props.testResp[0]?.id ?? '')
const hitRank = computed(() => {
  const m = new Map<string, number>()
  props.testResp.forEach((h, i) => m.set(h.id, h.finalRank && h.finalRank > 0 ? h.finalRank : i + 1))
  return m
})

const headingFirst = (hp?: string) => {
  if (!hp) return ''
  try { const a = JSON.parse(hp); return Array.isArray(a) ? (a[a.length - 1] ?? '') : String(hp) } catch { return hp }
}

interface TreeItem { parent: ChunkFull | null; children: ChunkFull[] }

// 按 parentChunkId 组装 Parent → Evidence 层级; 其它为 NORMAL 独立节点。
const tree = computed<TreeItem[]>(() => {
  const bySeq = new Map<number, ChunkFull>()
  for (const c of props.docChunks) bySeq.set(c.seq, c)
  const childrenOf = new Map<number, ChunkFull[]>()
  const parentSeqSet = new Set<number>()
  for (const c of props.docChunks) {
    if (c.type === 'EVIDENCE' && c.parentChunkId) {
      const pseq = Number(String(c.parentChunkId).split('#')[1])
      if (!Number.isNaN(pseq)) {
        childrenOf.set(pseq, [...(childrenOf.get(pseq) ?? []), c])
        parentSeqSet.add(pseq)
      }
    }
  }
  const items: TreeItem[] = []
  const consumed = new Set<number>()
  for (const c of props.docChunks) {
    if (consumed.has(c.seq)) continue
    if (parentSeqSet.has(c.seq) || c.type === 'PARENT') {
      const kids = childrenOf.get(c.seq) ?? []
      kids.forEach(k => consumed.add(k.seq))
      items.push({ parent: c, children: kids })
    } else if (c.type === 'EVIDENCE') {
      // 孤儿 evidence(父未在列表): 独立展示
      items.push({ parent: null, children: [c] })
    } else {
      items.push({ parent: c, children: [] })
    }
  }
  return items
})

const totalEvidence = computed(() => props.docChunks.filter(c => c.type === 'EVIDENCE').length)
const totalParent = computed(() => props.docChunks.filter(c => c.type === 'PARENT').length)
const totalNormal = computed(() => props.docChunks.filter(c => !c.type || c.type === 'NORMAL').length)

const toggleCollapse = (seq: number) => {
  const s = new Set(collapsed.value); s.has(seq) ? s.delete(seq) : s.add(seq); collapsed.value = s
}
const toggleBody = (seq: number) => {
  const s = new Set(expandedBody.value); s.has(seq) ? s.delete(seq) : s.add(seq); expandedBody.value = s
}

function scrollTo(seq: number) {
  highlightSeq.value = seq
  // 若目标是 evidence child, 展开其 parent
  const child = props.docChunks.find(c => c.seq === seq)
  if (child?.type === 'EVIDENCE' && child.parentChunkId) {
    const pseq = Number(String(child.parentChunkId).split('#')[1])
    if (!Number.isNaN(pseq)) collapsed.value = new Set([...collapsed.value].filter(x => x !== pseq))
  }
  nextTick(() => {
    const el = rowRefs.value[seq]
    if (el) el.scrollIntoView({ behavior: 'smooth', block: 'center' })
    window.setTimeout(() => { if (highlightSeq.value === seq) highlightSeq.value = null }, 2200)
  })
}

watch(() => props.locateSeq, (v) => { if (v != null) scrollTo(v) }, { immediate: true })
</script>

<template>
  <div class="tab-pane">
    <div class="cp-head">
      <span class="cp-title">切块预览</span>
      <span class="dim">{{ selectedDoc ? ((selectedDoc.title ?? selectedDoc.docId ?? '').replace(/\.pdf$/i, '')) : '未选文档' }}</span>
      <span v-if="docChunks.length" class="cp-stat">共 {{ docChunks.length }} 单元 · <b>PARENT {{ totalParent }}</b> · <b class="ev">EVIDENCE {{ totalEvidence }}</b> · NORMAL {{ totalNormal }}</span>
      <button v-if="testResp.length" class="btn-xs" @click="emit('back')">返回召回结果</button>
    </div>

    <div v-if="!selectedDoc" class="pane-hint">左侧选择一个文档后，显示其真实检索单元树（Parent / Evidence / Normal）。</div>
    <div v-else-if="docChunksLoading" class="pane-hint">加载 chunks...</div>
    <div v-else-if="!docChunks.length" class="pane-hint">该文档暂无 chunk。</div>

    <div v-else class="cp-list">
      <div v-for="(item, i) in tree" :key="item.parent ? 'p' + item.parent.seq : 'c' + item.children[0]?.seq + '-' + i" class="cp-group">
        <!-- Parent / Normal 行 -->
        <div v-if="item.parent"
             class="cp-node"
             :class="{ parent: item.children.length, hit: hitIds.has(item.parent.id), highlight: highlightSeq === item.parent.seq }"
             :ref="el => (rowRefs[item.parent!.seq] = el as HTMLElement)"
             @click="item.children.length ? toggleCollapse(item.parent.seq) : toggleBody(item.parent.seq)">
          <span v-if="item.children.length" class="cp-chev" :class="{ open: !collapsed.has(item.parent.seq) }">▶</span>
          <span v-else class="cp-chev leaf" />
          <span class="cp-seq">#{{ item.parent.seq }}</span>
          <span class="cp-type" :class="'t-' + (item.children.length ? 'parent' : (item.parent.type ?? 'NORMAL').toLowerCase())">{{ item.children.length ? 'PARENT' : (item.parent.type ?? 'NORMAL') }}</span>
          <span v-if="item.parent.pageNo" class="cp-chip">p.{{ item.parent.pageNo }}</span>
          <span v-if="headingFirst(item.parent.headingPath)" class="cp-chip dim">{{ headingFirst(item.parent.headingPath) }}</span>
          <span v-if="item.children.length" class="cp-chip dim">{{ item.children.length }} 证据单元</span>
          <span v-if="item.parent.id === top1Id" class="cp-badge top">HIT #{{ hitRank.get(item.parent.id) }}</span>
          <span v-else-if="hitIds.has(item.parent.id)" class="cp-badge">HIT #{{ hitRank.get(item.parent.id) }}</span>
        </div>
        <div v-if="item.parent && !item.children.length && expandedBody.has(item.parent.seq)" class="cp-body">{{ sanitizePreview(item.parent.content) }}</div>

        <!-- Evidence children -->
        <template v-if="item.children.length && !collapsed.has(item.parent?.seq ?? -1)">
          <div v-for="child in item.children" :key="child.seq"
               class="cp-node child"
               :class="{ hit: hitIds.has(child.id), highlight: highlightSeq === child.seq }"
               :ref="el => (rowRefs[child.seq] = el as HTMLElement)"
               @click="toggleBody(child.seq)">
            <span class="cp-branch">└─</span>
            <span class="cp-seq">#{{ child.seq }}</span>
            <span class="cp-type t-evidence">EVIDENCE</span>
            <span v-if="child.statementOrdinal" class="cp-chip ord">#{{ child.statementOrdinal }}</span>
            <span class="cp-preview">{{ sanitizePreview(child.content).slice(0, 60) }}</span>
            <span v-if="child.id === top1Id" class="cp-badge span">EVIDENCE SPAN · HIT #{{ hitRank.get(child.id) }}</span>
            <span v-else-if="hitIds.has(child.id)" class="cp-badge span">HIT #{{ hitRank.get(child.id) }}</span>
          </div>
          <div v-for="child in item.children.filter(c => expandedBody.has(c.seq))" :key="'b' + child.seq" class="cp-body child-body">{{ sanitizePreview(child.content) }}</div>
        </template>

        <!-- 孤儿 evidence -->
        <template v-else-if="!item.parent">
          <div v-for="child in item.children" :key="child.seq"
               class="cp-node"
               :class="{ hit: hitIds.has(child.id), highlight: highlightSeq === child.seq }"
               :ref="el => (rowRefs[child.seq] = el as HTMLElement)"
               @click="toggleBody(child.seq)">
            <span class="cp-chev leaf" />
            <span class="cp-seq">#{{ child.seq }}</span>
            <span class="cp-type t-evidence">EVIDENCE</span>
            <span v-if="child.statementOrdinal" class="cp-chip ord">#{{ child.statementOrdinal }}</span>
            <span class="cp-preview">{{ sanitizePreview(child.content).slice(0, 60) }}</span>
            <span v-if="hitIds.has(child.id)" class="cp-badge span">HIT #{{ hitRank.get(child.id) }}</span>
          </div>
          <div v-for="child in item.children.filter(c => expandedBody.has(c.seq))" :key="'b' + child.seq" class="cp-body">{{ sanitizePreview(child.content) }}</div>
        </template>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tab-pane { display: flex; flex-direction: column; height: 100%; min-height: 0; overflow: hidden; }
.cp-head { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; flex-shrink: 0; padding: 10px 14px; border-bottom: 1px solid #1c1c21; }
.cp-title { color: #f4f4f5; font-size: 13px; font-weight: 700; }
.dim { color: #71717a; font-size: 12px; }
.cp-stat { color: #a1a1aa; font-size: 11px; margin-left: auto; }
.cp-stat b { color: #c4c4cc; }
.cp-stat b.ev { color: #4ade80; }
.btn-xs { padding: 3px 9px; border: 1px solid #2a2a31; border-radius: 4px; background: #181820; color: #a1a1aa; cursor: pointer; font-size: 11px; }
.btn-xs:hover { background: #242431; color: #e4e4e7; }
.pane-hint { display: flex; height: 100%; align-items: center; justify-content: center; color: #71717a; padding: 20px; text-align: center; }
.cp-list { flex: 1; min-height: 0; overflow-y: auto; padding: 8px 12px; }
.cp-group { margin-bottom: 2px; }
.cp-node { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; padding: 7px 8px; border: 1px solid #1c1c21; border-radius: 5px; background: #0e0e14; cursor: pointer; margin-bottom: 3px; transition: background .3s, border-color .15s; }
.cp-node:hover { border-color: #2a2a31; }
.cp-node.parent { background: #121218; border-color: #26262e; }
.cp-node.child { margin-left: 22px; background: #0b0b11; }
.cp-node.hit { border-color: rgba(37,99,235,.5); }
.cp-node.highlight { background: rgba(234,179,8,.14); border-color: #eab308; }
.cp-chev { width: 14px; color: #71717a; font-size: 9px; transition: transform .15s; display: inline-flex; justify-content: center; }
.cp-chev.open { transform: rotate(90deg); }
.cp-chev.leaf { color: transparent; }
.cp-branch { color: #3f3f46; font-family: monospace; font-size: 11px; }
.cp-seq { color: #52525b; font-family: "JetBrains Mono", monospace; font-size: 10px; min-width: 30px; }
.cp-type { padding: 1px 6px; border-radius: 3px; font-size: 9px; font-weight: 700; }
.t-parent { color: #a78bfa; background: rgba(167,139,250,.12); }
.t-evidence { color: #4ade80; background: rgba(34,197,94,.12); }
.t-normal { color: #67e8f9; background: rgba(103,232,249,.1); }
.cp-chip { padding: 1px 6px; border-radius: 3px; background: #181820; color: #a1a1aa; font-size: 10px; }
.cp-chip.dim { background: transparent; color: #52525b; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 240px; }
.cp-chip.ord { color: #fbbf24; background: rgba(251,191,36,.1); font-family: "JetBrains Mono", monospace; }
.cp-preview { color: #8b8b96; font-size: 11px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; flex: 1; min-width: 0; }
.cp-badge { padding: 1px 7px; border-radius: 3px; background: rgba(37,99,235,.18); color: #93c5fd; font-size: 9px; font-weight: 700; }
.cp-badge.top { background: rgba(34,197,94,.15); color: #4ade80; }
.cp-badge.span { background: rgba(34,197,94,.15); color: #4ade80; }
.cp-body { padding: 8px 12px; margin: 0 0 4px 22px; border-left: 2px solid #2563eb; background: #09090e; color: #d4d4d8; font-size: 12px; line-height: 1.7; white-space: pre-wrap; word-break: break-word; }
.cp-body.child-body { margin-left: 44px; }
</style>
