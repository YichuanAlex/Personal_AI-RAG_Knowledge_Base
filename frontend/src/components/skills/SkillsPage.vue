<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { Zap, ChevronDown } from 'lucide-vue-next'
import { ElPagination } from 'element-plus'
import { C } from '@/theme/colors'
import TabBar from '@/components/shared/TabBar.vue'
import SearchBar from '@/components/shared/SearchBar.vue'
import SkillCard from './SkillCard.vue'
import WincodeSkillCard from './WincodeSkillCard.vue'
import WincodeInstallTargetModal from './WincodeInstallTargetModal.vue'
import { fetchLocalSkills } from '@/api/localSkillApi'
import {
  fetchInstalledWincodeSkills,
  fetchWincodeSkillCatalog,
} from '@/api/wincodeSkillApi'
import type { LocalSkillCardView } from '@/types/localSkill'
import type { WincodeSkillItem } from '@/types/wincodeSkill'

type SkillTab = 'all' | 'enabled' | 'trial' | 'wincode'

const tab = ref<SkillTab>('all')
const query = ref('')

const localSkills = ref<LocalSkillCardView[]>([])
const localLoading = ref(false)
const localMessage = ref<string | null>(null)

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

function toCardView(item: Awaited<ReturnType<typeof fetchLocalSkills>>[number]): LocalSkillCardView {
  return {
    id: item.id,
    name: item.name,
    desc: item.description || '暂无描述',
    status: item.status,
    scope: item.scope,
    scenes: item.scenes ?? [],
    usedBy: item.usedBy ?? [],
    recent: item.scope ? `来源：${item.scope}` : '本地技能',
  }
}

const tabs = computed(() => [
  { id: 'all', label: '全部' },
  { id: 'enabled', label: '已启用' },
  { id: 'trial', label: '试运行' },
  { id: 'wincode', label: 'WinCode' },
])

const isWincodeTab = computed(() => tab.value === 'wincode')

const enabledCount = computed(() => localSkills.value.filter(s => s.status === '已启用').length)
const trialCount = computed(() => localSkills.value.filter(s => s.status === '试运行').length)

const filteredSkills = computed(() => {
  return localSkills.value.filter(item => {
    const matchesTab = tab.value === 'all'
      || (tab.value === 'enabled' ? item.status === '已启用' : item.status === '试运行')
    const keyword = query.value.trim().toLowerCase()
    const matchesQuery = !keyword
      || `${item.name}${item.desc}${item.scenes.join('')}${item.usedBy.join('')}`.toLowerCase().includes(keyword)
    return matchesTab && matchesQuery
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
}

function handleWincodePageChange(page: number) {
  wincodePage.value = page
  void loadWincodeCatalog(page)
}

function handleWincodeSearch() {
  wincodePage.value = 1
  void loadWincodeCatalog(1)
}

watch(tab, (next) => {
  if (next === 'wincode') {
    void loadInstalledWincodeSkills()
    void loadWincodeCatalog(1)
  }
})

onMounted(() => {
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
    <div class="mb-6 flex items-start justify-between">
      <div>
        <h2
          class="text-[22px] font-semibold"
          :style="{ color: C.text }"
        >
          技能
        </h2>
        <div
          class="mt-1.5 flex items-center gap-2.5 rounded-full border px-2.5 py-1 text-[11px]"
          :style="{ borderColor: C.border, background: C.panel, color: C.textDim }"
        >
          <span v-if="!isWincodeTab" class="flex items-center gap-1">
            <Zap :size="10" /> 技能 {{ localSkills.length }}
          </span>
          <span v-else class="flex items-center gap-1">
            <Zap :size="10" /> WinCode {{ wincodeTotal }}
          </span>
          <template v-if="!isWincodeTab">
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span class="flex items-center gap-1">
              <span class="h-1.5 w-1.5 rounded-full" :style="{ background: '#28C840' }" />
              已启用 {{ enabledCount }}
            </span>
            <span class="flex items-center gap-1">
              <span class="h-1.5 w-1.5 rounded-full" :style="{ background: '#FEBC2E' }" />
              试运行 {{ trialCount }}
            </span>
          </template>
          <template v-else>
            <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
            <span>已绑定 {{ installedRemoteUrls.size }}</span>
          </template>
        </div>
      </div>
      <div v-if="!isWincodeTab" class="flex gap-2">
        <button
          class="rounded-xl px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
          :style="{ background: C.text, color: C.onDark }"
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

    <!-- Search + status filter -->
    <div class="mb-4 flex items-center gap-3">
      <div class="w-64" @keyup.enter="isWincodeTab ? handleWincodeSearch() : undefined">
        <SearchBar
          v-model="query"
          :placeholder="isWincodeTab ? '搜索 WinCode 技能名称 / 编码' : undefined"
        />
      </div>
      <button
        v-if="isWincodeTab"
        class="flex h-8 items-center rounded-md border px-3 text-[13px] transition-all hover:bg-black/5 disabled:opacity-50"
        :style="{ borderColor: C.border, color: C.textDim }"
        :disabled="wincodeLoading"
        @click="handleWincodeSearch"
      >
        {{ wincodeLoading ? '加载中…' : '搜索' }}
      </button>
      <button
        v-else
        class="flex h-8 items-center gap-1.5 rounded-md border px-3 text-[13px] transition-all hover:bg-black/5"
        :style="{ borderColor: C.border, color: C.textDim }"
      >
        全部状态
        <ChevronDown :size="13" class="ml-0.5 opacity-50" />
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
          v-if="!wincodeLoading && wincodeItems.length === 0"
          class="flex h-40 items-center justify-center text-[13px]"
          :style="{ color: C.textMute }"
        >
          暂无 WinCode 技能
        </div>
        <div v-else class="grid grid-cols-3 xl:grid-cols-4 gap-4 pb-4">
          <WincodeSkillCard
            v-for="item in wincodeItems"
            :key="item.id"
            :item="item"
            :bound="isWincodeBound(item)"
            :installing="installingRemoteUrl === item.remoteUrl"
            @install="openWincodeInstallModal"
          />
        </div>
      </div>

      <div
        v-if="wincodeTotal > 0"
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

    <!-- Default skill tabs -->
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
          暂无技能
        </div>
        <div v-else class="grid grid-cols-3 xl:grid-cols-4 gap-4 pb-8">
          <SkillCard
            v-for="item in filteredSkills"
            :key="item.id"
            :name="item.name"
            :desc="item.desc"
            :status="item.status"
            :scope="item.scope"
            :scenes="item.scenes"
            :used-by="item.usedBy"
            :recent="item.recent"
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
