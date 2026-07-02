<script setup lang="ts">
import { ref } from 'vue'
import { Z } from '@/constants/zIndex'
import { C } from '@/theme/colors'
import { retrieveTest } from '@/api/knowledgeApi'
import { useWorkspaceStore } from '@/stores/workspace'
import {
  RETRIEVE_MODES, MOCK_BANNER_TEXT, formatScore,
} from '@/components/knowledge/knowledgeMeta'
import type { RetrieveMode, KnowledgeRetrieveHit } from '@/types/knowledge'
import { X, Search, AlertTriangle } from 'lucide-vue-next'

const emit = defineEmits<{ close: [] }>()
const workspaceStore = useWorkspaceStore()

const query = ref('')
const topK = ref(5)
const minScore = ref(0.1)
const mode = ref<RetrieveMode>('HYBRID')
const results = ref<KnowledgeRetrieveHit[]>([])
const searching = ref(false)
const searched = ref(false)

function resolveDirectory(): string | null {
  return workspaceStore.activeWorkspace || null
}

async function doSearch() {
  const dir = resolveDirectory()
  if (!dir || !query.value.trim()) return
  searching.value = true
  try {
    results.value = await retrieveTest({
      directory: dir,
      query: query.value,
      topK: topK.value,
      minScore: minScore.value,
      mode: mode.value,
    })
    searched.value = true
  } catch (e: any) {
    results.value = []
    searched.value = true
  } finally {
    searching.value = false
  }
}
</script>

<template>
  <Teleport to="body">
    <div
      :style="{
        position: 'fixed', inset: 0, zIndex: Z.modal,
        background: 'rgba(0,0,0,0.3)', display: 'flex',
        alignItems: 'center', justifyContent: 'center',
      }"
      @click.self="emit('close')"
    >
      <div
        :style="{
          background: C.panel, borderRadius: '12px', width: '680px',
          maxHeight: '85vh', display: 'flex', flexDirection: 'column',
          boxShadow: C.shadow,
        }"
      >
        <!-- Header -->
        <div :style="{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: '20px 24px 12px' }">
          <h3 :style="{ margin: 0, fontSize: '16px', fontWeight: 600, color: C.text }">检索测试</h3>
          <button :style="{ border: 'none', background: 'none', cursor: 'pointer', color: C.textMute }" @click="emit('close')">
            <X :size="18" />
          </button>
        </div>

        <!-- Mock 横幅 -->
        <div
          :style="{
            margin: '0 24px 12px', padding: '10px 14px', borderRadius: '6px',
            background: C.amberSoft, border: `1px solid ${C.amber}30`,
            display: 'flex', alignItems: 'flex-start', gap: '8px',
            fontSize: '12px', color: C.amber,
          }"
        >
          <AlertTriangle :size="14" :style="{ flexShrink: 0, marginTop: '1px' }" />
          <span>{{ MOCK_BANNER_TEXT }}</span>
        </div>

        <!-- 输入 -->
        <div :style="{ padding: '0 24px', display: 'flex', flexDirection: 'column', gap: '10px' }">
          <div :style="{ display: 'flex', gap: '8px' }">
            <input
              v-model="query"
              @keydown.enter="doSearch"
              placeholder="输入检索 query…"
              :style="{
                flex: 1, padding: '8px 12px', fontSize: '13px',
                border: `1px solid ${C.border}`, borderRadius: '6px',
                background: C.panel, color: C.text,
              }"
            />
            <button
              :style="{
                padding: '8px 16px', borderRadius: '6px', fontSize: '13px',
                border: 'none', background: C.accent, color: C.onDark, cursor: 'pointer',
              }"
              @click="doSearch"
              :disabled="searching"
            >
              <Search :size="14" :style="{ verticalAlign: 'middle' }" />
            </button>
          </div>
          <div :style="{ display: 'flex', gap: '12px', alignItems: 'center' }">
            <label :style="{ fontSize: '12px', color: C.textDim }">
              topK
              <input
                v-model.number="topK"
                type="number" min="1" max="20"
                :style="{
                  width: '50px', padding: '4px 6px', fontSize: '13px',
                  border: `1px solid ${C.border}`, borderRadius: '4px',
                  background: C.panel, color: C.text, marginLeft: '4px',
                }"
              />
            </label>
            <label :style="{ fontSize: '12px', color: C.textDim }">
              minScore
              <input
                v-model.number="minScore"
                type="number" min="0" max="1" step="0.01"
                :style="{
                  width: '60px', padding: '4px 6px', fontSize: '13px',
                  border: `1px solid ${C.border}`, borderRadius: '4px',
                  background: C.panel, color: C.text, marginLeft: '4px',
                }"
              />
            </label>
            <select
              v-model="mode"
              :style="{
                padding: '4px 8px', fontSize: '13px',
                border: `1px solid ${C.border}`, borderRadius: '4px',
                background: C.panel, color: C.text,
              }"
            >
              <option v-for="m in RETRIEVE_MODES" :key="m.value" :value="m.value">{{ m.label }}</option>
            </select>
          </div>
        </div>

        <!-- 结果 -->
        <div :style="{ flex: 1, overflow: 'auto', padding: '16px 24px 20px' }">
          <div v-if="searching" :style="{ textAlign: 'center', color: C.textMute, padding: '20px' }">检索中…</div>
          <div
            v-else-if="!searched"
            :style="{ textAlign: 'center', color: C.textMute, padding: '40px' }"
          >输入 query 后点击搜索</div>
          <div
            v-else-if="results.length === 0"
            :style="{ textAlign: 'center', color: C.textMute, padding: '40px' }"
          >无匹配结果</div>
          <div v-else :style="{ display: 'flex', flexDirection: 'column', gap: '10px' }">
            <div
              v-for="(r, i) in results" :key="r.id"
              :style="{
                padding: '12px', borderRadius: '6px',
                background: i === 0 ? C.accentSoft : C.panelAlt,
                border: `1px solid ${C.border}`,
              }"
            >
              <div :style="{ display: 'flex', justifyContent: 'space-between', marginBottom: '6px' }">
                <span :style="{ fontSize: '12px', fontWeight: 600, color: C.accentStrong }">
                  score: {{ formatScore(r.score) }}
                </span>
                <span :style="{ fontSize: '11px', color: C.textMute }">
                  {{ r.docId }} {{ r.sourceUri ? `· ${r.sourceUri}` : '' }}
                </span>
              </div>
              <div :style="{ fontSize: '13px', color: C.text, lineHeight: 1.5 }">{{ r.content }}</div>
            </div>
          </div>
        </div>
      </div>
    </div>
  </Teleport>
</template>
