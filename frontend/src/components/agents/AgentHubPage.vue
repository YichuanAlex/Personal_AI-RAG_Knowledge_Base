<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Bot, User, Plus } from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import { C } from '@/theme/colors'
import { type AgentTab } from '@/stores/shell'
import { useAgentHubStore } from '@/stores/agentHub'
import { useWorkspaceStore } from '@/stores/workspace'
import { type AgentCardData } from '@/api/agentHubApi'
import TabBar from '@/components/shared/TabBar.vue'
import SearchBar from '@/components/shared/SearchBar.vue'
import AgentCard from './AgentCard.vue'

const router = useRouter()
const hub = useAgentHubStore()
const workspaceStore = useWorkspaceStore()

const tab = ref<AgentTab>('center')
const query = ref('')

const tabs = computed(() => [
  { id: 'center', label: '中心' },
  { id: 'local', label: '本地' },
])

const centerCards = computed<AgentCardData[]>(() => [
  ...hub.centerAgents.map((a) => ({ ...a, kind: 'agent' as const })),
  ...hub.centerAvatars.map((a) => ({ ...a, kind: 'avatar' as const })),
])

const localCards = computed<AgentCardData[]>(() => hub.localCards())

const filteredCards = computed(() => {
  const list = tab.value === 'center' ? centerCards.value : localCards.value
  const keyword = query.value.trim().toLowerCase()
  if (!keyword) return list
  return list.filter((item) =>
    `${item.name}${item.description}${item.kind}`.toLowerCase().includes(keyword),
  )
})

const agentCount = computed(() => centerCards.value.filter((c) => c.kind === 'agent').length)
const avatarCount = computed(() => centerCards.value.filter((c) => c.kind === 'avatar').length)

function kindLabel(kind: 'agent' | 'avatar') {
  return kind === 'agent' ? '智能体' : '分身'
}

/**
 * 召唤：文件迁移到本地 dgspace 后，把当前智能体/分身写入会话主页的 pre-session picker，
 * 再跳转到 /session（会话主页）。仅影响新会话（欢迎页）的默认智能体，不动其它会话。
 * 可反复召唤，不改变卡片状态。
 */
async function onSummon(card: AgentCardData) {
  const ok = await hub.summonOne(card)
  if (!ok) return
  const directory = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace || ''
  if (directory && card.name) {
    try {
      sessionStorage.setItem(
        `chatmsg:session-picker-agent:__pre_session__:${directory}`,
        card.name,
      )
    } catch {
      /* sessionStorage 不可用时忽略，跳转仍生效 */
    }
  }
  ElMessage.success(`已召唤「${card.name}」，即将打开会话`)
  void router.push({ path: '/session' })
}

/** 本地创建：跳转会话页打开对话组件（本期最小可用，后续 skill 接管创建） */
function startCreate(kind: 'agent' | 'avatar') {
  void router.push({ path: '/session', query: { create: kind } })
}

onMounted(() => {
  void hub.loadCenter()
  void hub.loadLocal()
})

// 切到「本地」页签时刷新本地列表，确保召唤过来的（带 .synced-from 标记）被及时过滤掉
watch(tab, (t) => {
  if (t === 'local') void hub.loadLocal()
})
</script>

<template>
  <div class="page-root">
    <!-- Header -->
    <div class="mb-6 flex items-start justify-between">
      <div>
        <div class="flex items-center gap-3">
          <h2 class="text-[22px] font-semibold" :style="{ color: C.text }">智能体</h2>
          <div
            class="flex items-center gap-2.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, background: C.panel, color: C.textDim }"
          >
            <span class="flex items-center gap-1"><Bot :size="10" /> 智能体 {{ agentCount }}</span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1"><User :size="10" /> 分身 {{ avatarCount }}</span>
          </div>
        </div>
        <p class="mt-1.5 text-[13px]" :style="{ color: C.textMute }">
          管理执行特定任务的智能体和代表特定角色的数字分身
        </p>
      </div>
      <div v-if="tab === 'local'" class="flex gap-2">
        <button
          class="rounded-xl border px-4 py-2 text-[13px] font-medium transition-all hover:bg-black/5"
          :style="{ borderColor: C.borderStrong, background: C.panel, color: C.textDim }"
          @click="startCreate('avatar')"
        >
          新建分身
        </button>
        <button
          class="inline-flex items-center gap-1.5 rounded-xl px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
          :style="{ background: C.text, color: C.onDark }"
          @click="startCreate('agent')"
        >
          <Plus :size="14" /> 新建本地智能体
        </button>
      </div>
    </div>

    <!-- Tab bar -->
    <div class="mb-4 flex items-center gap-6 border-b" :style="{ borderColor: C.border }">
      <TabBar :tabs="tabs" :active-tab="tab" @update:active-tab="tab = ($event as AgentTab)" />
    </div>

    <!-- Search -->
    <div class="mb-4 flex items-center gap-3">
      <div class="w-64"><SearchBar v-model="query" /></div>
    </div>

    <!-- Card grid -->
    <div class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <div v-if="hub.loading && filteredCards.length === 0" class="py-12 text-center text-[13px]" :style="{ color: C.textMute }">
        加载中…
      </div>
      <div v-else-if="filteredCards.length === 0" class="py-12 text-center text-[13px]" :style="{ color: C.textMute }">
        {{ tab === 'center' ? '中心暂无数据' : '本地暂无智能体/分身' }}
      </div>
      <div v-else class="grid grid-cols-3 xl:grid-cols-4 gap-4 pb-8">
        <AgentCard
          v-for="item in filteredCards"
          :key="`${item.source}-${item.kind}-${item.id}`"
          :name="item.name"
          :desc="item.description"
          :tags="item.tags"
          :kind="item.kind"
          :kind-label="kindLabel(item.kind)"
          :status-label="item.statusLabel || ''"
          :source="item.source"
          :synced-from-center="item.syncedFromCenter"
          :syncable="item.source === 'center'"
          :syncing="hub.syncingId === item.id"
          @summon="onSummon(item)"
        />
      </div>
    </div>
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
</style>
