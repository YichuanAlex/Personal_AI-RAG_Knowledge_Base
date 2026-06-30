<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Bot, User, Plus, Layers, type LucideIcon } from 'lucide-vue-next'
import { ElMessage, ElMessageBox, ElDialog } from 'element-plus'
import { C } from '@/theme/colors'
import { type AgentTab } from '@/stores/shell'
import { useAgentHubStore } from '@/stores/agentHub'
import { useWorkspaceStore } from '@/stores/workspace'
import {
  prepareCreateSession,
  type CreateAssetKind,
} from '@/utils/createAgentSessionBootstrap'
import { useUserStore } from '@/stores/user'
import { type AgentCardData, agentrtPickerAgentName, deleteLocal } from '@/api/agentHubApi'
import TabBar from '@/components/shared/TabBar.vue'
import SearchBar from '@/components/shared/SearchBar.vue'
import AgentCard from './AgentCard.vue'
import LocalAgentConfigDrawer from './LocalAgentConfigDrawer.vue'
import SummonProgressBar from './SummonProgressBar.vue'

const router = useRouter()
const hub = useAgentHubStore()
const workspaceStore = useWorkspaceStore()

const tab = ref<AgentTab>('local')
const query = ref('')
type KindFilter = 'all' | 'agent' | 'avatar'
const kindFilter = ref<KindFilter>('all')
const configDrawerOpen = ref(false)
const configCard = ref<AgentCardData | null>(null)

const tabs = computed(() => [
  { id: 'local', label: '本地' },
  { id: 'center', label: '中心' },
])

const centerCards = computed<AgentCardData[]>(() => [
  ...hub.centerAgents.map((a) => ({ ...a, kind: 'agent' as const })),
  ...hub.centerAvatars.map((a) => ({ ...a, kind: 'avatar' as const })),
])

const localCards = computed<AgentCardData[]>(() => hub.localCards())

const sourceCards = computed(() =>
  tab.value === 'center' ? centerCards.value : localCards.value,
)

const KIND_FILTER_ICONS: Record<KindFilter, LucideIcon> = {
  all: Layers,
  agent: Bot,
  avatar: User,
}

const kindFilterOptions = computed(() => {
  const list = sourceCards.value
  return [
    { id: 'all' as KindFilter, label: '全部', count: list.length, icon: KIND_FILTER_ICONS.all },
    {
      id: 'agent' as KindFilter,
      label: '智能体',
      count: list.filter((c) => c.kind === 'agent').length,
      icon: KIND_FILTER_ICONS.agent,
    },
    {
      id: 'avatar' as KindFilter,
      label: '分身',
      count: list.filter((c) => c.kind === 'avatar').length,
      icon: KIND_FILTER_ICONS.avatar,
    },
  ]
})

const filteredCards = computed(() => {
  let list = sourceCards.value
  if (kindFilter.value !== 'all') {
    list = list.filter((item) => item.kind === kindFilter.value)
  }
  const keyword = query.value.trim().toLowerCase()
  if (!keyword) return list
  return list.filter((item) =>
    `${item.name}${item.description}${item.kind}`.toLowerCase().includes(keyword),
  )
})

const centerAgentCount = computed(() => hub.centerAgents.length)
const centerAvatarCount = computed(() => hub.centerAvatars.length)
const localAgentCount = computed(() => localCards.value.filter((c) => c.kind === 'agent').length)
const localAvatarCount = computed(() => localCards.value.filter((c) => c.kind === 'avatar').length)

function kindLabel(kind: 'agent' | 'avatar') {
  return kind === 'agent' ? '智能体' : '分身'
}

/**
 * 把指定智能体/分身写入会话主页的 pre-session picker，再跳转到 /session。
 * chatmsg 选择器按 agentrt 的 name 标识：智能体=目录 code，分身=instanceId（非中心 appAgentId）。
 * 仅影响新会话（欢迎页）的默认智能体，不动其它会话。
 */
function openSessionWithAgent(card: AgentCardData) {
  const agentCode = agentrtPickerAgentName(card)
  const directory = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace || ''
  if (directory && agentCode) {
    try {
      sessionStorage.setItem(
        `chatmsg:session-picker-agent:__pre_session__:${directory}`,
        agentCode,
      )
    } catch {
      /* sessionStorage 不可用时忽略，跳转仍生效 */
    }
  }
  void router.push({ path: '/session' })
}

/**
 * 召唤：分步执行 git pull → 复制 → reload，进度对话框展示各阶段。
 * 完成后自动关闭对话框并跳转 /session。
 */
async function onSummon(card: AgentCardData) {
  const ok = await hub.summonOne(card)
  if (!ok) {
    hub.resetSummonState()
    return
  }
  // 等进度条展示完成状态后再跳转
  await waitPhaseDone()
  hub.resetSummonState()
  ElMessage.success(`已召唤「${card.name}」，即将打开会话`)
  openSessionWithAgent(card)
}

/** 等 summonPhase 变为 done 后短暂停留，让用户看到完成状态。 */
async function waitPhaseDone() {
  while (hub.summonPhase !== 'done' && hub.summonPhase !== 'failed') {
    await new Promise(r => setTimeout(r, 80))
  }
  if (hub.summonPhase === 'done') {
    await new Promise(r => setTimeout(r, 800))
  }
}

/** 进度对话框是否可见。 */
const showSummonProgress = computed(() =>
  hub.summonPhase !== 'idle' && hub.summoningCard !== null
)

/** 立即使用：本地已有智能体/分身，直接跳会话主页并默认选中（不做文件迁移） */
function onUse(card: AgentCardData) {
  openSessionWithAgent(card)
}

/** 打开本地智能体/分身配置 Drawer */
function onConfig(card: AgentCardData) {
  configCard.value = card
  configDrawerOpen.value = true
}

function closeConfigDrawer() {
  configDrawerOpen.value = false
  configCard.value = null
}

async function onConfigSaved() {
  await hub.loadLocal()
}

/** 删除本地创建的智能体/分身文件夹 */
async function onDelete(card: AgentCardData) {
  try {
    await ElMessageBox.confirm(
      `确定删除「${card.name}」吗？该操作会从磁盘删除其文件夹，不可恢复。`,
      '删除确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return // 用户取消
  }
  try {
    const userCode = card.kind === 'avatar' ? useUserStore().requireUserCode() : ''
    await deleteLocal(card, userCode)
    ElMessage.success(`已删除「${card.name}」`)
    void hub.loadLocal()
  } catch (e: any) {
    ElMessage.error(e?.message || '删除失败')
  }
}

/** 本地创建：打开欢迎页会话，预选 BuildAgent 并注入 agent_create / avatar_create 技能 */
function startCreate(kind: CreateAssetKind) {
  const directory = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace || ''
  prepareCreateSession(directory, kind)
  void router.push('/session')
}

onMounted(() => {
  void hub.loadCenter()
  void hub.loadLocal()
})

// 切页签时重置筛选并刷新本地列表
watch(tab, (t) => {
  kindFilter.value = 'all'
  query.value = ''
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
            <span class="flex items-center gap-1"><Bot :size="10" /> 本地智能体 {{ localAgentCount }}</span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1"><User :size="10" /> 本地分身 {{ localAvatarCount }}</span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1"><Bot :size="10" /> 中心智能体 {{ centerAgentCount }}</span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1"><User :size="10" /> 中心分身 {{ centerAvatarCount }}</span>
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
          <Plus :size="14" /> 新建智能体
        </button>
      </div>
    </div>

    <!-- Tab bar -->
    <div class="mb-4 flex items-center gap-6 border-b" :style="{ borderColor: C.border }">
      <TabBar :tabs="tabs" :active-tab="tab" @update:active-tab="tab = ($event as AgentTab)" />
    </div>

    <!-- Filters + search -->
    <div class="mb-4 flex flex-wrap items-center gap-2">
      <div class="flex flex-wrap items-center gap-1.5">
        <button
          v-for="option in kindFilterOptions"
          :key="option.id"
          type="button"
          class="inline-flex h-7 items-center gap-1 rounded-full border px-2.5 text-[11px] font-medium transition-all"
          :style="kindFilter === option.id
            ? { borderColor: C.accent, background: C.accentSoft, color: C.accent }
            : { borderColor: C.border, background: C.panel, color: C.textDim }"
          @click="kindFilter = option.id"
        >
          <component :is="option.icon" :size="10" />
          {{ option.label }}
          <span
            class="rounded-full px-1 text-[10px]"
            :style="kindFilter === option.id
              ? { color: C.accentStrong }
              : { color: C.textMute }"
          >
            {{ option.count }}
          </span>
        </button>
      </div>
      <div class="w-64"><SearchBar v-model="query" /></div>
    </div>

    <!-- Card grid -->
    <div class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <div v-if="hub.loading && filteredCards.length === 0" class="py-12 text-center text-[13px]" :style="{ color: C.textMute }">
        加载中…
      </div>
      <div v-else-if="filteredCards.length === 0" class="py-12 text-center text-[13px]" :style="{ color: C.textMute }">
        {{
          kindFilter !== 'all' || query.trim()
            ? '暂无匹配的智能体/分身'
            : tab === 'center'
              ? '中心暂无数据'
              : '本地暂无智能体/分身'
        }}
      </div>
      <div v-else class="grid grid-cols-3 xl:grid-cols-4 gap-4 pb-8">
        <AgentCard
          v-for="item in filteredCards"
          :key="`${item.source}-${item.kind}-${item.id}`"
          :name="item.name"
          :desc="item.description"
          :code="item.code || item.id"
          :icon-url="item.iconUrl"
          :kind="item.kind"
          :kind-label="kindLabel(item.kind)"
          :version-no="item.versionNo"
          :template-name="item.templateName"
          :model-id="item.modelId"
          :skill-count="item.skillCount"
          :tool-count="item.toolCount"
          :mcp-count="item.mcpCount"
          :a2ui-count="item.a2uiCount"
          :skill-names="item.skillNames"
          :tool-names="item.toolNames"
          :mcp-names="item.mcpNames"
          :a2ui-names="item.a2uiNames"
          :recent-activity="item.recentActivity"
          :source-hint="item.sourceHint"
          :source="item.source"
          :synced-from-center="item.syncedFromCenter"
          :syncable="item.source === 'center'"
          :syncing="hub.syncingId === item.id"
          @summon="onSummon(item)"
          @use="onUse(item)"
          @delete="onDelete(item)"
          @config="onConfig(item)"
        />
      </div>
    </div>

    <!-- 召唤进度对话框 -->
    <ElDialog
      v-model="showSummonProgress"
      :title="`召唤「${hub.summoningCard?.name ?? ''}」`"
      width="400px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :show-close="false"
      align-center
    >
      <SummonProgressBar :phase="hub.summonPhase" />
    </ElDialog>

    <LocalAgentConfigDrawer
      :show="configDrawerOpen"
      :card="configCard"
      @close="closeConfigDrawer"
      @saved="onConfigSaved"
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
</style>
