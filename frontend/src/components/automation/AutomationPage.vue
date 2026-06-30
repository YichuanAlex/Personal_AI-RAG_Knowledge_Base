<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { C } from '@/theme/colors'
import { useAutomationList } from '@/composables/useAutomationList'
import { useWorkspaceStore } from '@/stores/workspace'
import { type AgentCardData, agentrtPickerAgentName } from '@/api/agentHubApi'
import { prepareJobCreateSession } from '@/utils/createAgentSessionBootstrap'
import type { AutomationView } from '@/types/automation'
import AutomationAgentPickerModal from './AutomationAgentPickerModal.vue'
import AutomationCard from './AutomationCard.vue'
import AutomationEditorModal from './AutomationEditorModal.vue'

const router = useRouter()
const { items, loading, error, load, refresh } = useAutomationList()
const workspaceStore = useWorkspaceStore()

const showModal = ref(false)
const showAgentPicker = ref(false)
const editingItem = ref<AutomationView | null>(null)
const expandedJobKey = ref<string | null>(null)

onMounted(async () => {
  await workspaceStore.init()
  void load()
})

function openCreate() {
  showAgentPicker.value = true
}

function closeAgentPicker() {
  showAgentPicker.value = false
}

function onAgentPicked(card: AgentCardData) {
  const directory = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace || ''
  const agentName = agentrtPickerAgentName(card)
  prepareJobCreateSession(directory, agentName)
  showAgentPicker.value = false
  void router.push({
    path: '/session',
    query: directory ? { dir: encodeURIComponent(directory) } : undefined,
  })
}

function openDetail(item: AutomationView) {
  editingItem.value = item
  showModal.value = true
}

function toggleExpanded(jobKey: string) {
  expandedJobKey.value = expandedJobKey.value === jobKey ? null : jobKey
}

function closeModal() {
  showModal.value = false
}

function handleSaved() {
  void refresh()
}
</script>

<template>
  <div class="page-root">
    <div class="mb-5 flex items-center justify-between">
      <div>
        <h2
          class="text-[24px] font-semibold"
          :style="{ color: C.text }"
        >
          自动化
        </h2>
        <p class="mt-1 text-sm" :style="{ color: C.textMute }">
          定时任务与事件驱动流程
        </p>
      </div>
      <button
        class="rounded-2xl px-4 py-2 text-sm transition-all hover:opacity-90"
        :style="{ background: C.text, color: C.onDark }"
        @click="openCreate"
      >
        新建自动化
      </button>
    </div>

    <div v-if="loading" class="py-12 text-center text-sm" :style="{ color: C.textMute }">
      加载中…
    </div>

    <div
      v-else-if="error"
      class="rounded-2xl border px-5 py-8 text-center"
      :style="{ borderColor: C.border, background: C.panel }"
    >
      <p class="text-sm" :style="{ color: C.red }">
        加载失败，请重试
      </p>
      <button
        class="mt-4 rounded-xl border px-4 py-2 text-sm"
        :style="{ borderColor: C.border, color: C.textDim }"
        @click="refresh"
      >
        重试
      </button>
    </div>

    <div
      v-else-if="items.length === 0"
      class="rounded-2xl border px-5 py-12 text-center"
      :style="{ borderColor: C.border, background: C.panel }"
    >
      <p class="text-sm" :style="{ color: C.textMute }">
        暂无自动化任务
      </p>
      <button
        class="mt-4 rounded-xl px-4 py-2 text-sm text-white"
        :style="{ background: C.text }"
        @click="openCreate"
      >
        新建第一个自动化
      </button>
    </div>

    <div v-else class="page-body flex-1 min-h-0 overflow-y-auto">
      <div class="space-y-3 pb-8">
        <AutomationCard
          v-for="item in items"
          :key="item.jobKey"
          :item="item"
          :expanded="expandedJobKey === item.jobKey"
          @toggle="toggleExpanded(item.jobKey)"
          @detail="openDetail"
          @triggered="handleSaved"
        />
      </div>
    </div>

    <AutomationEditorModal
      :show="showModal"
      mode="edit"
      :initial="editingItem"
      @close="closeModal"
      @saved="handleSaved"
    />

    <AutomationAgentPickerModal
      :show="showAgentPicker"
      @close="closeAgentPicker"
      @confirm="onAgentPicked"
    />
  </div>
</template>

<style scoped>
.page-root {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  width: 100%;
  height: 100%;
  background: var(--lx-main-bg);
  padding: 24px 32px;
}

div {
  scrollbar-width: none;
}
div::-webkit-scrollbar {
  display: none;
}
</style>
