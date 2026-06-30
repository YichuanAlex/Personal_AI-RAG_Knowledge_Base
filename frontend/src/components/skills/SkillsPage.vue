<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Bot, Globe, Layers, Link2, Share2, Store, User, type LucideIcon } from 'lucide-vue-next'
import { ElOption, ElPagination, ElSelect } from 'element-plus'
import { C } from '@/theme/colors'
import TabBar from '@/components/shared/TabBar.vue'
import SearchBar from '@/components/shared/SearchBar.vue'
import SkillCard from './SkillCard.vue'
import LocalSkillDetailModal from './LocalSkillDetailModal.vue'
import WincodeSkillCard from './WincodeSkillCard.vue'
import WincodeInstallTargetModal from './WincodeInstallTargetModal.vue'
import AutomationAgentPickerModal from '@/components/automation/AutomationAgentPickerModal.vue'
import { fetchLocalSkills } from '@/api/localSkillApi'
import {
  fetchInstalledWincodeSkills,
  fetchWincodeSkillCatalog,
  fetchWincodeSkillBindings,
} from '@/api/wincodeSkillApi'
import { fetchLocalList, type AgentCardData, agentrtPickerAgentName } from '@/api/agentHubApi'
import type { LocalItem } from '@/api/agentHubApi'
import type { LocalSkillCardView } from '@/types/localSkill'
import type { WincodeSkillBindings, WincodeSkillItem } from '@/types/wincodeSkill'
import { useUserStore } from '@/stores/user'
import { useWorkspaceStore } from '@/stores/workspace'
import { prepareSkillCreateSession } from '@/utils/createAgentSessionBootstrap'

type SkillTab = 'local' | 'wincode'
type LocalScopeFilter = 'all' | '公共' | '个人' | '智能体' | '分身'
type WincodeBindFilter = 'all' | 'unbound' | 'bound'

const LOCAL_SCOPE_MAP: Record<Exclude<LocalScopeFilter, 'all'>, string> = {
  公共: '公共技能',
  个人: '共享技能',
  智能体: '智能体技能',
  分身: '分身技能',
}

const SHARED_SKILL_SCOPE = '共享技能'

function scopeDisplayLabel(scope: string): string {
  if (scope === SHARED_SKILL_SCOPE) return '个人技能'
  return scope
}

const tab = ref<SkillTab>('local')
const query = ref('')
const localScopeFilter = ref<LocalScopeFilter>('all')
const localAgentFilterId = ref('')
const localAvatarFilterId = ref('')
const wincodeBindFilter = ref<WincodeBindFilter>('all')

const localSkills = ref<LocalSkillCardView[]>([])
const localLoading = ref(false)
const localMessage = ref<string | null>(null)
const detailModalOpen = ref(false)
const selectedSkill = ref<LocalSkillCardView | null>(null)

const wincodeItems = ref<WincodeSkillItem[]>([])
const wincodeLoading = ref(false)
const wincodeMessage = ref<string | null>(null)
const wincodePage = ref(1)
const wincodePageSize = ref(12)
const wincodeTotal = ref(0)
const installedRemoteUrls = ref<Set<string>>(new Set())
const installingRemoteUrl = ref<string | null>(null)
const installModalOpen = ref(false)
const installSkill = ref<WincodeSkillItem | null>(null)
const wincodeBindingsMap = ref<Record<string, WincodeSkillBindings>>({})
const localAgents = ref<LocalItem[]>([])
const localAvatars = ref<LocalItem[]>([])
const localTargetsLoaded = ref(false)

const userStore = useUserStore()
const workspaceStore = useWorkspaceStore()
const router = useRouter()
const showAgentPicker = ref(false)

function toCardView(item: Awaited<ReturnType<typeof fetchLocalSkills>>[number]): LocalSkillCardView {
  return {
    id: item.id,
    name: item.name,
    desc: item.description || '暂无描述',
    status: item.status,
    scope: item.scope,
    ownerId: item.ownerId ?? null,
    scenes: item.scenes ?? [],
    usedBy: item.usedBy ?? [],
    recent: item.scope ? `来源：${scopeDisplayLabel(item.scope)}` : '本地技能',
    loaded: item.loaded,
    directory: item.directory,
  }
}

function openSkillDetail(item: LocalSkillCardView) {
  selectedSkill.value = item
  detailModalOpen.value = true
}

function closeSkillDetail() {
  detailModalOpen.value = false
  selectedSkill.value = null
}

function openCreateSkill() {
  showAgentPicker.value = true
}

function closeAgentPicker() {
  showAgentPicker.value = false
}

function onSkillCreateAgentPicked(card: AgentCardData) {
  const directory = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace || ''
  const agentName = agentrtPickerAgentName(card)
  prepareSkillCreateSession(directory, agentName)
  showAgentPicker.value = false
  void router.push({
    path: '/session',
    query: directory ? { dir: encodeURIComponent(directory) } : undefined,
  })
}

const tabs = computed(() => [
  { id: 'local', label: '本地技能' },
  { id: 'wincode', label: 'WinCode 市场' },
])

const isWincodeTab = computed(() => tab.value === 'wincode')

const LOCAL_SCOPE_ICONS: Record<LocalScopeFilter, LucideIcon> = {
  all: Layers,
  公共: Globe,
  个人: Share2,
  智能体: Bot,
  分身: User,
}

const localScopeOptions = computed(() => [
  { id: 'all' as LocalScopeFilter, label: '全部', count: localSkills.value.length, icon: LOCAL_SCOPE_ICONS.all },
  { id: '公共' as LocalScopeFilter, label: '公共', count: countLocalByScope('公共技能'), icon: LOCAL_SCOPE_ICONS['公共'] },
  { id: '个人' as LocalScopeFilter, label: '个人', count: countLocalByScope(SHARED_SKILL_SCOPE), icon: LOCAL_SCOPE_ICONS['个人'] },
  { id: '智能体' as LocalScopeFilter, label: '智能体', count: countLocalByScope('智能体技能'), icon: LOCAL_SCOPE_ICONS['智能体'] },
  { id: '分身' as LocalScopeFilter, label: '分身', count: countLocalByScope('分身技能'), icon: LOCAL_SCOPE_ICONS['分身'] },
])

const wincodeBindOptions = computed(() => [
  { id: 'all' as WincodeBindFilter, label: '全部', count: wincodeTotal.value },
  { id: 'unbound' as WincodeBindFilter, label: '未安装', count: Math.max(0, wincodeTotal.value - installedRemoteUrls.value.size) },
  { id: 'bound' as WincodeBindFilter, label: '已绑定', count: installedRemoteUrls.value.size },
])

function countLocalByScope(scope: string): number {
  return localSkills.value.filter(item => item.scope === scope).length
}

function matchesLocalScope(item: LocalSkillCardView): boolean {
  if (localScopeFilter.value === 'all') return true
  return item.scope === LOCAL_SCOPE_MAP[localScopeFilter.value]
}

function matchesOwnerFilter(item: LocalSkillCardView): boolean {
  if (localScopeFilter.value === '智能体') {
    if (!localAgentFilterId.value) return true
    const agent = localAgents.value.find(entry => entry.id === localAgentFilterId.value)
    if (item.ownerId === localAgentFilterId.value) return true
    if (agent && item.usedBy.some(label => label === agent.name || label === agent.id)) return true
    return false
  }
  if (localScopeFilter.value === '分身') {
    if (!localAvatarFilterId.value) return true
    const avatar = localAvatars.value.find(entry => entry.id === localAvatarFilterId.value)
    if (item.ownerId === localAvatarFilterId.value) return true
    if (avatar && item.usedBy.some(label => label === avatar.name || label === avatar.id)) return true
    return false
  }
  return true
}

const agentFilterOptions = computed(() => {
  const ownerIds = new Set(
    localSkills.value
      .filter(item => item.scope === '智能体技能' && item.ownerId)
      .map(item => item.ownerId as string),
  )
  return localAgents.value.filter(agent => ownerIds.has(agent.id))
})

const avatarFilterOptions = computed(() => {
  const ownerIds = new Set(
    localSkills.value
      .filter(item => item.scope === '分身技能' && item.ownerId)
      .map(item => item.ownerId as string),
  )
  return localAvatars.value.filter(avatar => ownerIds.has(avatar.id))
})

function matchesKeyword(text: string, keyword: string): boolean {
  return text.toLowerCase().includes(keyword)
}

const filteredSkills = computed(() => {
  const keyword = query.value.trim().toLowerCase()
  return localSkills.value.filter(item => {
    if (!matchesLocalScope(item)) return false
    if (!matchesOwnerFilter(item)) return false
    if (!keyword) return true
    return matchesKeyword(
      `${item.name}${item.desc}${item.scenes.join('')}${item.usedBy.join('')}`,
      keyword,
    )
  })
})

const filteredWincodeItems = computed(() => {
  if (wincodeBindFilter.value === 'all') return wincodeItems.value
  return wincodeItems.value.filter(item => {
    const bound = installedRemoteUrls.value.has(item.remoteUrl)
    return wincodeBindFilter.value === 'bound' ? bound : !bound
  })
})

async function loadLocalSkills() {
  localLoading.value = true
  localMessage.value = null
  try {
    const items = await fetchLocalSkills()
    localSkills.value = items.map(toCardView)
  } catch (error) {
    localSkills.value = []
    localMessage.value = error instanceof Error ? error.message : '加载本地技能失败'
  } finally {
    localLoading.value = false
  }
}

function isWincodeBound(item: WincodeSkillItem): boolean {
  return installedRemoteUrls.value.has(item.remoteUrl)
}

async function ensureLocalTargetsLoaded() {
  if (localTargetsLoaded.value) return
  try {
    const list = await fetchLocalList(useUserStore().requireUserCode())
    localAgents.value = list.filter(item => item.kind === 'agent')
    localAvatars.value = list.filter(item => item.kind === 'avatar')
    localTargetsLoaded.value = true
  } catch {
    localAgents.value = []
    localAvatars.value = []
  }
}

function buildBindingLabels(bindings: WincodeSkillBindings): string[] {
  const labels: string[] = []
  for (const user of bindings.users) {
    labels.push(`用户 ${user.userCode || user.username || '个人库'}`)
  }
  for (const agent of bindings.appAgents) {
    const id = agent.appAgentId || agent.agentCode || ''
    const matched = localAgents.value.find(item =>
      item.id === id || item.id === agent.agentCode,
    )
    labels.push(`智能体 ${matched?.name || agent.agentName || agent.agentCode || id}`)
  }
  for (const avatar of bindings.avatars) {
    const id = avatar.avatarInstanceId || avatar.avatarCode || ''
    const matched = localAvatars.value.find(item =>
      item.id === id || item.id === avatar.avatarCode,
    )
    labels.push(`分身 ${matched?.name || avatar.instanceName || avatar.avatarCode || id}`)
  }
  return labels
}

function bindingLabelsFor(remoteUrl: string): string[] {
  const bindings = wincodeBindingsMap.value[remoteUrl]
  if (!bindings) return []
  return buildBindingLabels(bindings)
}

async function loadWincodeBindingsForPage() {
  await ensureLocalTargetsLoaded()
  const boundItems = wincodeItems.value.filter(item => installedRemoteUrls.value.has(item.remoteUrl))
  if (boundItems.length === 0) return

  const entries = await Promise.all(
    boundItems.map(async (item) => {
      try {
        const data = await fetchWincodeSkillBindings({
          remoteUrl: item.remoteUrl,
          repoId: item.id,
          catalogCode: item.code,
        })
        return [item.remoteUrl, data] as const
      } catch {
        return null
      }
    }),
  )

  const next = { ...wincodeBindingsMap.value }
  for (const entry of entries) {
    if (entry) next[entry[0]] = entry[1]
  }
  wincodeBindingsMap.value = next
}

async function loadInstalledWincodeSkills() {
  try {
    const urls = await fetchInstalledWincodeSkills()
    installedRemoteUrls.value = new Set(urls)
  } catch {
    installedRemoteUrls.value = new Set()
  }
}

async function loadWincodeCatalog(page = wincodePage.value) {
  wincodeLoading.value = true
  wincodeMessage.value = null
  try {
    const response = await fetchWincodeSkillCatalog({
      keyword: query.value.trim() || undefined,
      page,
      size: wincodePageSize.value,
    })
    wincodeItems.value = response.page?.content ?? []
    wincodeTotal.value = response.page?.totalElements ?? 0
    wincodePage.value = response.page?.number ?? page
    if (!response.enabled && response.message) {
      wincodeMessage.value = response.message
    }
  } catch (error) {
    wincodeItems.value = []
    wincodeTotal.value = 0
    wincodeMessage.value = error instanceof Error ? error.message : '加载 WinCode 技能目录失败'
  } finally {
    wincodeLoading.value = false
  }
  void loadWincodeBindingsForPage()
}

function openWincodeInstallModal(item: WincodeSkillItem) {
  if (installingRemoteUrl.value) return
  installSkill.value = item
  installModalOpen.value = true
}

function closeWincodeInstallModal() {
  installModalOpen.value = false
  installSkill.value = null
}

async function onWincodeInstalled() {
  if (installSkill.value?.remoteUrl) {
    installedRemoteUrls.value = new Set([...installedRemoteUrls.value, installSkill.value.remoteUrl])
  }
  await loadInstalledWincodeSkills()
  await loadWincodeBindingsForPage()
  await loadLocalSkills()
}

function handleWincodePageChange(page: number) {
  wincodePage.value = page
  void loadWincodeCatalog(page)
}

function handleWincodeSearch() {
  wincodePage.value = 1
  void loadWincodeCatalog(1)
}

watch(localScopeFilter, (next) => {
  localAgentFilterId.value = ''
  localAvatarFilterId.value = ''
  if (next === '智能体' || next === '分身') {
    void ensureLocalTargetsLoaded()
  }
})

watch(tab, (next) => {
  query.value = ''
  if (next === 'wincode') {
    wincodeBindFilter.value = 'all'
    void loadInstalledWincodeSkills()
    void loadWincodeCatalog(1)
  } else {
    localScopeFilter.value = 'all'
    localAgentFilterId.value = ''
    localAvatarFilterId.value = ''
  }
})

onMounted(() => {
  void workspaceStore.init()
  void loadLocalSkills()
  if (isWincodeTab.value) {
    void loadInstalledWincodeSkills()
    void loadWincodeCatalog(1)
  }
})
</script>

<template>
  <div class="page-root">
    <!-- Header -->
    <div class="mb-6 flex items-start justify-between gap-4">
      <div class="min-w-0">
        <div class="flex flex-wrap items-center gap-3">
          <h2
            class="shrink-0 text-[22px] font-semibold"
            :style="{ color: C.text }"
          >
            技能
          </h2>
          <div
            v-if="!isWincodeTab"
            class="flex flex-wrap items-center gap-2.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, background: C.panel, color: C.textDim }"
          >
            <span class="flex items-center gap-1">
              <Globe :size="10" /> 公共 {{ countLocalByScope('公共技能') }}
            </span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1">
              <Share2 :size="10" /> 个人 {{ countLocalByScope(SHARED_SKILL_SCOPE) }}
            </span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1">
              <Bot :size="10" /> 智能体 {{ countLocalByScope('智能体技能') }}
            </span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1">
              <User :size="10" /> 分身 {{ countLocalByScope('分身技能') }}
            </span>
          </div>
          <div
            v-else
            class="flex flex-wrap items-center gap-2.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, background: C.panel, color: C.textDim }"
          >
            <span class="flex items-center gap-1">
              <Store :size="10" /> 目录 {{ wincodeTotal }}
            </span>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1">
              <Link2 :size="10" /> 已绑 {{ installedRemoteUrls.size }}
            </span>
          </div>
        </div>
      </div>
      <div v-if="!isWincodeTab" class="flex shrink-0 gap-2">
        <button
          type="button"
          class="rounded-xl border px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
          :style="{ borderColor: C.accent, background: C.accentSoft, color: C.accentStrong }"
          @click="openCreateSkill"
        >
          新增技能
        </button>
      </div>
    </div>

    <!-- Tab bar -->
    <div
      class="mb-4 flex items-center gap-6 border-b"
      :style="{ borderColor: C.border }"
    >
      <TabBar
        :tabs="tabs"
        :active-tab="tab"
        @update:active-tab="tab = ($event as SkillTab)"
      />
    </div>

    <!-- Filters + search -->
    <div class="mb-4 flex flex-wrap items-center gap-2">
      <div v-if="!isWincodeTab" class="flex flex-wrap items-center gap-1.5">
        <button
          v-for="option in localScopeOptions"
          :key="option.id"
          type="button"
          class="inline-flex h-7 items-center gap-1 rounded-full border px-2.5 text-[11px] font-medium transition-all"
          :style="localScopeFilter === option.id
            ? { borderColor: C.accent, background: C.accentSoft, color: C.accent }
            : { borderColor: C.border, background: C.panel, color: C.textDim }"
          @click="localScopeFilter = option.id"
        >
          <component :is="option.icon" :size="10" />
          {{ option.label }}
          <span
            class="rounded-full px-1 text-[10px]"
            :style="localScopeFilter === option.id
              ? { color: C.accentStrong }
              : { color: C.textMute }"
          >
            {{ option.count }}
          </span>
        </button>

        <ElSelect
          v-if="localScopeFilter === '智能体'"
          v-model="localAgentFilterId"
          class="ep-field-sm scope-target-filter"
          popper-class="ep-popper"
          clearable
          filterable
          placeholder="全部智能体"
        >
          <ElOption
            v-for="agent in agentFilterOptions"
            :key="agent.id"
            :label="agent.name"
            :value="agent.id"
          />
        </ElSelect>

        <ElSelect
          v-if="localScopeFilter === '分身'"
          v-model="localAvatarFilterId"
          class="ep-field-sm scope-target-filter"
          popper-class="ep-popper"
          clearable
          filterable
          placeholder="全部分身"
        >
          <ElOption
            v-for="avatar in avatarFilterOptions"
            :key="avatar.id"
            :label="avatar.name"
            :value="avatar.id"
          />
        </ElSelect>
      </div>

      <div v-else class="flex flex-wrap items-center gap-1.5">
        <button
          v-for="option in wincodeBindOptions"
          :key="option.id"
          type="button"
          class="inline-flex h-7 items-center gap-1 rounded-full border px-2.5 text-[11px] font-medium transition-all"
          :style="wincodeBindFilter === option.id
            ? { borderColor: C.accent, background: C.accentSoft, color: C.accent }
            : { borderColor: C.border, background: C.panel, color: C.textDim }"
          @click="wincodeBindFilter = option.id"
        >
          {{ option.label }}
          <span
            class="rounded-full px-1 text-[10px]"
            :style="wincodeBindFilter === option.id
              ? { color: C.accentStrong }
              : { color: C.textMute }"
          >
            {{ option.count }}
          </span>
        </button>
      </div>

      <div
        class="w-56 min-w-[12rem]"
        @keyup.enter="isWincodeTab ? handleWincodeSearch() : undefined"
      >
        <SearchBar
          v-model="query"
          :placeholder="isWincodeTab ? '搜索 WinCode 技能名称 / 编码' : '搜索技能名 / 描述 / 调用方'"
        />
      </div>
      <button
        v-if="isWincodeTab"
        class="flex h-9 items-center rounded-xl border px-3 text-[13px] transition-all hover:opacity-90 disabled:opacity-50"
        :style="{ borderColor: C.accent, background: C.accentSoft, color: C.accentStrong }"
        :disabled="wincodeLoading"
        @click="handleWincodeSearch"
      >
        {{ wincodeLoading ? '加载中…' : '搜索' }}
      </button>
    </div>

    <!-- WinCode tab -->
    <div v-if="isWincodeTab" class="flex flex-1 flex-col min-h-0">
      <div
        v-if="wincodeMessage"
        class="mb-4 rounded-xl border px-3 py-2 text-[12px]"
        :style="{ borderColor: '#FDE68A', background: '#FFFBEB', color: '#92400E' }"
      >
        {{ wincodeMessage }}
      </div>

      <div
        v-loading="wincodeLoading"
        class="flex-1 overflow-y-auto"
        style="scrollbar-width: none"
      >
        <div
          v-if="!wincodeLoading && filteredWincodeItems.length === 0"
          class="flex h-40 items-center justify-center text-[13px]"
          :style="{ color: C.textMute }"
        >
          {{ wincodeBindFilter === 'all' ? '暂无 WinCode 技能' : '当前筛选下暂无技能' }}
        </div>
        <div v-else class="grid grid-cols-3 xl:grid-cols-4 gap-4 pb-4">
          <WincodeSkillCard
            v-for="item in filteredWincodeItems"
            :key="item.id"
            :item="item"
            :bound="isWincodeBound(item)"
            :binding-labels="bindingLabelsFor(item.remoteUrl)"
            :installing="installingRemoteUrl === item.remoteUrl"
            @install="openWincodeInstallModal"
          />
        </div>
      </div>

      <div
        v-if="wincodeTotal > 0 && wincodeBindFilter === 'all'"
        class="mt-4 flex justify-end border-t pt-4"
        :style="{ borderColor: C.border }"
      >
        <ElPagination
          v-model:current-page="wincodePage"
          v-model:page-size="wincodePageSize"
          :total="wincodeTotal"
          :page-sizes="[12, 24, 48]"
          layout="total, sizes, prev, pager, next"
          background
          :disabled="wincodeLoading"
          @current-change="handleWincodePageChange"
          @size-change="() => { wincodePage = 1; loadWincodeCatalog(1) }"
        />
      </div>
    </div>

    <!-- Local skills tab -->
    <div v-else class="flex flex-1 flex-col min-h-0">
      <div
        v-if="localMessage"
        class="mb-4 rounded-xl border px-3 py-2 text-[12px]"
        :style="{ borderColor: '#FECACA', background: '#FEF2F2', color: '#991B1B' }"
      >
        {{ localMessage }}
      </div>

      <div
        v-loading="localLoading"
        class="flex-1 overflow-y-auto"
        style="scrollbar-width: none"
      >
        <div
          v-if="!localLoading && filteredSkills.length === 0"
          class="flex h-40 items-center justify-center text-[13px]"
          :style="{ color: C.textMute }"
        >
          {{
            localScopeFilter === 'all' && !query.trim() && !localAgentFilterId && !localAvatarFilterId
              ? '暂无本地技能'
              : '当前筛选下暂无技能'
          }}
        </div>
        <div v-else class="grid grid-cols-3 xl:grid-cols-4 gap-4 pb-8">
          <SkillCard
            v-for="item in filteredSkills"
            :key="item.id"
            :name="item.name"
            :desc="item.desc"
            :scenes="item.scenes"
            :used-by="item.usedBy"
            :recent="item.recent"
            :loaded="item.loaded"
            @select="openSkillDetail(item)"
          />
        </div>
      </div>
    </div>

    <WincodeInstallTargetModal
      :show="installModalOpen"
      :skill="installSkill"
      @close="closeWincodeInstallModal"
      @installed="onWincodeInstalled"
    />

    <LocalSkillDetailModal
      :show="detailModalOpen"
      :skill="selectedSkill"
      @close="closeSkillDetail"
    />

    <AutomationAgentPickerModal
      :show="showAgentPicker"
      hint="仅可选择本地创建的智能体/分身，技能将写入其 .agent/skills 目录"
      @close="closeAgentPicker"
      @confirm="onSkillCreateAgentPicked"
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

.scope-target-filter {
  width: 9.5rem;
  min-width: 9.5rem;
}
</style>
