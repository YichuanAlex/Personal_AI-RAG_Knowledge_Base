<script setup lang="ts">
import { ref, computed } from 'vue'
import {
  Search, Brain, MoreHorizontal, ChevronDown, Trash2, Power,
} from 'lucide-vue-next'
import { C } from '@/theme/colors'
import type { DurationFilter, MemoryTabId, MemoryView, MountFilter } from '@/types/memory'
import { useMemoryList } from '@/composables/useMemoryList'
import {
  MEMORY_TABS,
  showDurationMountColumns,
  showSecondaryFilters,
  isArchivedTab,
  formatRelativeTime,
  typeBadgeStyle,
} from '@/components/memory/memoryMeta'
import MemoryEditorModal from '@/components/memory/MemoryEditorModal.vue'
import { archiveMemory, deleteMemory, restoreMemory } from '@/api/memoryApi'

const {
  items,
  summary,
  loading,
  error,
  activeTab,
  keyword,
  durationFilter,
  mountFilter,
  load,
  setTab,
  setKeyword,
  setDurationFilter,
  setMountFilter,
  resolveDirectory,
} = useMemoryList()

const hoveredRow = ref<string | null>(null)
const editorOpen = ref(false)
const editingItem = ref<MemoryView | null>(null)
const menuOpenId = ref<string | null>(null)
const deleteConfirmId = ref<string | null>(null)

const durationOptions: { value: DurationFilter; label: string }[] = [
  { value: 'all', label: '全部时效' },
  { value: 'long', label: '长期' },
  { value: 'short', label: '短期' },
]

const mountOptions: { value: MountFilter; label: string }[] = [
  { value: 'all', label: '全部挂载' },
  { value: 'global', label: '全局' },
  { value: 'workspace', label: '当前工作空间' },
]

const gridCols = computed(() =>
  showDurationMountColumns(activeTab.value)
    ? 'grid-cols-[minmax(0,2.5fr)_minmax(0,1fr)_80px_minmax(0,1.5fr)_80px_100px]'
    : 'grid-cols-[minmax(0,2.5fr)_minmax(0,1fr)_80px_100px]',
)

function openCreate() {
  editingItem.value = null
  editorOpen.value = true
}

function openRow(item: MemoryView) {
  editingItem.value = item
  editorOpen.value = true
}

async function onArchive(item: MemoryView) {
  try {
    if (item.status === 'ARCHIVED') {
      await restoreMemory(item.id)
    } else {
      await archiveMemory(item.id)
    }
    await load()
  } catch (e) {
    console.error(e)
  }
}

async function onDelete(id: string) {
  try {
    await deleteMemory(id)
    deleteConfirmId.value = null
    menuOpenId.value = null
    await load()
  } catch (e) {
    console.error(e)
  }
}

function onTabClick(tab: MemoryTabId) {
  setTab(tab)
}

function toggleMenu(id: string) {
  menuOpenId.value = menuOpenId.value === id ? null : id
}
</script>

<template>
  <div class="page-root" @click="menuOpenId = null">
    <div class="mb-5 flex items-start justify-between">
      <div>
        <h2 class="text-[22px] font-semibold" :style="{ color: C.text }">记忆管理</h2>
        <div class="mt-2 flex flex-wrap items-center gap-2">
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ summary?.totalMemoryCount ?? items.length }} 条记忆
          </span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ summary?.globalCount ?? 0 }} 全局 · {{ summary?.workspaceCount ?? 0 }} 项目
          </span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ summary?.longTermCount ?? 0 }} 长期
          </span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ summary?.archiveCount ?? 0 }} 归档
          </span>
        </div>
        <p v-if="error" class="mt-2 text-[12px]" :style="{ color: C.red }">{{ error }}</p>
      </div>

      <div class="flex items-center gap-3">
        <button
          class="rounded-xl px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
          :style="{ background: C.text, color: '#fff' }"
          @click="openCreate"
        >
          创建记忆
        </button>
      </div>
    </div>

    <div
      class="flex items-center gap-6 border-b pb-2.5 text-[14px] font-medium"
      :style="{ borderColor: C.border }"
    >
      <button
        v-for="tab in MEMORY_TABS"
        :key="tab.id"
        class="relative pb-1 transition-colors"
        :style="{ color: tab.id === activeTab ? C.text : C.textMute }"
        @click="onTabClick(tab.id)"
      >
        {{ tab.label }}
        <div
          v-if="tab.id === activeTab"
          class="absolute bottom-0 left-0 right-0 h-[2px] rounded-full"
          :style="{ backgroundColor: C.text }"
        />
      </button>
    </div>

    <div class="mt-4 flex flex-wrap items-center gap-3">
      <div
        class="flex h-8 w-64 items-center gap-2 rounded-md border px-3"
        :style="{ borderColor: C.border, background: C.panel }"
      >
        <Search :size="13" :color="C.textMute" />
        <input
          :value="keyword"
          placeholder="搜索记忆内容…"
          class="flex-1 bg-transparent text-[13px] outline-none"
          :style="{ color: C.text }"
          @input="setKeyword(($event.target as HTMLInputElement).value)"
        />
      </div>

      <template v-if="showSecondaryFilters(activeTab)">
        <div class="relative">
          <select
            class="flex h-8 appearance-none items-center rounded-md border py-0 pl-3 pr-7 text-[13px] outline-none"
            :style="{ borderColor: C.border, color: C.textDim, background: C.panel }"
            :value="durationFilter"
            @change="setDurationFilter(($event.target as HTMLSelectElement).value as DurationFilter)"
          >
            <option v-for="opt in durationOptions" :key="opt.value" :value="opt.value">
              {{ opt.label }}
            </option>
          </select>
          <ChevronDown :size="10" class="pointer-events-none absolute right-2 top-1/2 -translate-y-1/2" :color="C.textMute" />
        </div>
        <div class="relative">
          <select
            class="flex h-8 appearance-none items-center rounded-md border py-0 pl-3 pr-7 text-[13px] outline-none"
            :style="{ borderColor: C.border, color: C.textDim, background: C.panel }"
            :value="mountFilter"
            @change="setMountFilter(($event.target as HTMLSelectElement).value as MountFilter)"
          >
            <option v-for="opt in mountOptions" :key="opt.value" :value="opt.value">
              {{ opt.label }}
            </option>
          </select>
          <ChevronDown :size="10" class="pointer-events-none absolute right-2 top-1/2 -translate-y-1/2" :color="C.textMute" />
        </div>
      </template>
    </div>

    <div
      class="mt-4 grid gap-4 border-b pb-3 text-[12px] font-medium"
      :class="gridCols"
      :style="{ borderColor: C.border, color: C.textMute }"
    >
      <div>摘要</div>
      <div>类型</div>
      <div v-if="showDurationMountColumns(activeTab)">时效</div>
      <div v-if="showDurationMountColumns(activeTab)">挂载</div>
      <div>更新时间</div>
      <div>操作</div>
    </div>

    <div v-if="loading" class="py-8 text-center text-[13px]" :style="{ color: C.textFaint }">
      加载中…
    </div>

    <div v-else class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <div
        v-for="m in items"
        :key="m.id"
        class="grid items-center gap-4 py-3 cursor-pointer transition-all"
        :class="gridCols"
        :style="{ background: hoveredRow === m.id ? 'rgba(0,0,0,0.05)' : 'transparent' }"
        @mouseenter="hoveredRow = m.id"
        @mouseleave="hoveredRow = null"
        @click="openRow(m)"
      >
        <div class="flex items-center gap-2 min-w-0">
          <div class="flex h-6 w-6 shrink-0 items-center justify-center rounded-md bg-black/5">
            <Brain :size="14" :color="C.accent" />
          </div>
          <span class="text-[13px] font-medium truncate" :style="{ color: C.text }">
            {{ m.summary || m.content }}
          </span>
        </div>

        <div class="flex items-center gap-2 min-w-0">
          <span
            class="inline-flex shrink-0 rounded-lg px-2 py-0.5 text-[11px] font-medium"
            :style="typeBadgeStyle(m.memoryType)"
          >
            {{ m.typeLabel }}
          </span>
          <span v-if="m.sourceHint" class="text-[11px] truncate" :style="{ color: C.textFaint }">
            {{ m.sourceHint }}
          </span>
        </div>

        <div v-if="showDurationMountColumns(activeTab)" class="text-[11px]" :style="{ color: C.textMute }">
          {{ m.durationLabel }}
        </div>
        <div v-if="showDurationMountColumns(activeTab)" class="text-[12px] truncate" :style="{ color: C.textDim }">
          {{ m.mountLabel }}
        </div>

        <div class="text-[11px]" :style="{ color: C.textMute }">
          {{ formatRelativeTime(m.updatedAt) }}
        </div>

        <div class="relative flex items-center gap-1" @click.stop>
          <button
            class="rounded p-1 transition-all hover:bg-black/10"
            :style="{ color: m.status === 'ARCHIVED' ? C.accentStrong : C.textDim }"
            :title="m.status === 'ARCHIVED' ? '恢复' : '归档'"
            @click="onArchive(m)"
          >
            <Power :size="13" />
          </button>
          <button
            class="rounded p-1 transition-all hover:bg-black/10"
            :style="{ color: C.textMute }"
            title="更多"
            @click.stop="toggleMenu(m.id)"
          >
            <MoreHorizontal :size="13" />
          </button>
          <div
            v-if="menuOpenId === m.id"
            class="absolute right-0 top-7 z-10 min-w-[120px] rounded-lg border py-1 shadow-lg"
            :style="{ background: C.panel, borderColor: C.border }"
          >
            <button
              class="flex w-full items-center gap-2 px-3 py-2 text-left text-[12px] hover:bg-black/5"
              :style="{ color: C.textDim }"
              @click="openRow(m)"
            >
              查看详情
            </button>
            <button
              class="flex w-full items-center gap-2 px-3 py-2 text-left text-[12px] hover:bg-red-50"
              :style="{ color: C.red }"
              @click="deleteConfirmId = m.id"
            >
              <Trash2 :size="12" /> 删除
            </button>
          </div>
        </div>
      </div>

      <div
        v-if="!loading && items.length === 0"
        class="py-16 flex flex-col items-center justify-center"
      >
        <p class="text-sm font-medium" :style="{ color: C.textDim }">
          {{ isArchivedTab(activeTab) ? '暂无归档记忆' : '暂无匹配记忆' }}
        </p>
        <p class="mt-1 text-xs" :style="{ color: C.textMute }">
          {{ isArchivedTab(activeTab) ? '归档后的记忆会显示在这里' : '试试切换分类或搜索条件' }}
        </p>
      </div>
    </div>

    <MemoryEditorModal
      :show="editorOpen"
      :directory="resolveDirectory() || 'default'"
      :initial="editingItem"
      @close="editorOpen = false"
      @saved="load()"
    />

    <Teleport to="body">
      <div
        v-if="deleteConfirmId"
        class="fixed inset-0 z-[60] flex items-center justify-center bg-black/30 p-4"
        @click.self="deleteConfirmId = null"
      >
        <div
          class="w-full max-w-sm rounded-2xl border p-5 shadow-xl"
          :style="{ background: C.panel, borderColor: C.border }"
        >
          <p class="text-[15px] font-semibold" :style="{ color: C.text }">确认删除？</p>
          <p class="mt-2 text-[13px]" :style="{ color: C.textMute }">
            物理删除后不可恢复，建议优先使用归档。
          </p>
          <div class="mt-4 flex justify-end gap-2">
            <button
              class="rounded-xl border px-4 py-2 text-[13px]"
              :style="{ borderColor: C.borderStrong, color: C.textDim }"
              @click="deleteConfirmId = null"
            >
              取消
            </button>
            <button
              class="rounded-xl px-4 py-2 text-[13px] font-medium text-white"
              :style="{ background: C.red }"
              @click="onDelete(deleteConfirmId!)"
            >
              删除
            </button>
          </div>
        </div>
      </div>
    </Teleport>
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
.page-root :deep(*) {
  scrollbar-width: none;
}
.page-root :deep(*::-webkit-scrollbar) {
  display: none;
}
input::placeholder {
  color: rgba(0, 0, 0, 0.3);
}
</style>
