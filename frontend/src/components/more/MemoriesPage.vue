<script setup lang="ts">
import { ref, computed } from 'vue'
import {
  Search, Brain, MoreHorizontal, ChevronDown, Trash2, Power,
} from 'lucide-vue-next'
import { C } from '@/theme/colors'

type MemTab = 'all' | 'identity' | 'preference' | 'habit' | 'portrait' | 'journal' | 'lesson'
const activeTab = ref<MemTab>('all')

interface MemoryRow {
  id: string
  summary: string
  content: string
  type: MemTab
  typeLabel: string
  duration: string
  mount: string
  updated: string
  source: string
}

const memoryRows: MemoryRow[] = [
  { id: 'm1', summary: '汇报偏好', content: '你更喜欢表格化结论和一句话建议并排展示。', type: 'preference', typeLabel: '偏好', duration: '长期', mount: '全局', updated: '今天', source: '专业顾问' },
  { id: 'm2', summary: '空间背景', content: 'Q3 重点关注免费层转化与中型客户留存。', type: 'identity', typeLabel: '身份', duration: '长期', mount: '项目', updated: '今天', source: '市场情报雷达' },
  { id: 'm3', summary: '协作习惯', content: '任务产物需要同步进当前工作空间再通知相关成员。', type: 'habit', typeLabel: '习惯', duration: '长期', mount: '全局', updated: '昨天', source: '默认会话' },
  { id: 'm4', summary: '竞品追踪教训', content: '竞品数据每月初变化最大，应在月初安排重点抓取。', type: 'lesson', typeLabel: '教训', duration: '长期', mount: '项目', updated: '3 天前', source: '市场情报雷达' },
  { id: 'm5', summary: '写作风格画像', content: '偏好简洁的商务中文，避免过多形容词堆叠。', type: 'portrait', typeLabel: '画像', duration: '长期', mount: '全局', updated: '上周', source: '创意伙伴' },
]

const tabs: { id: MemTab; label: string }[] = [
  { id: 'all', label: '全部' },
  { id: 'identity', label: '身份' },
  { id: 'preference', label: '偏好' },
  { id: 'habit', label: '习惯' },
  { id: 'portrait', label: '画像' },
  { id: 'journal', label: '日志' },
  { id: 'lesson', label: '教训' },
]

const filteredMemories = computed(() => {
  if (activeTab.value === 'all') return memoryRows
  return memoryRows.filter(m => m.type === activeTab.value)
})

const hoveredRow = ref<string | null>(null)

const typeBadgeStyle = (type: string): { background: string; color: string } => {
  switch (type) {
    case 'identity': return { background: C.blueSoft, color: C.blue }
    case 'preference': return { background: C.accentSoft, color: C.accentStrong }
    case 'habit': return { background: C.amberSoft, color: C.amber }
    case 'portrait': return { background: C.panelAlt, color: C.olive }
    case 'journal': return { background: C.panelAlt, color: C.textDim }
    case 'lesson': return { background: C.redSoft, color: C.red }
    default: return { background: C.panelAlt, color: C.textMute }
  }
}
</script>

<template>
  <div class="page-root">
    <!-- Header -->
    <div class="mb-5 flex items-start justify-between">
      <div>
        <h2 class="text-[22px] font-semibold" :style="{ color: C.text }">
          记忆管理
        </h2>
        <!-- Status summary -->
        <div class="mt-2 flex items-center gap-2">
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ memoryRows.length }} 条记忆
          </span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ memoryRows.filter(m => m.mount === '全局').length }} 全局 · {{ memoryRows.filter(m => m.mount === '项目').length }} 项目
          </span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ memoryRows.filter(m => m.duration === '长期').length }} 长期
          </span>
        </div>
      </div>

      <!-- Action buttons -->
      <div class="flex items-center gap-3">
        <button
          class="rounded-xl border px-4 py-2 text-[13px] font-medium transition-all hover:bg-black/5"
          :style="{ borderColor: C.borderStrong, color: C.textDim, background: C.panel }"
        >
          清理建议
        </button>
        <button
          class="rounded-xl px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
          :style="{ background: C.text, color: '#fff' }"
        >
          创建记忆
        </button>
      </div>
    </div>

    <!-- Tabs -->
    <div
      class="flex items-center gap-6 border-b pb-2.5 text-[14px] font-medium"
      :style="{ borderColor: C.border }"
    >
      <button
        v-for="tab in tabs"
        :key="tab.id"
        class="relative pb-1 transition-colors"
        :style="{ color: tab.id === activeTab ? C.text : C.textMute }"
        @click="activeTab = tab.id"
      >
        {{ tab.label }}
        <div
          v-if="tab.id === activeTab"
          class="absolute bottom-0 left-0 right-0 h-[2px] rounded-full"
          :style="{ backgroundColor: C.text }"
        />
      </button>
    </div>

    <!-- Search + filters -->
    <div class="mt-4 flex items-center gap-3">
      <div
        class="flex h-8 w-64 items-center gap-2 rounded-md border px-3"
        :style="{ borderColor: C.border, background: C.panel }"
      >
        <Search :size="13" :color="C.textMute" />
        <input
          placeholder="搜索记忆..."
          class="flex-1 bg-transparent text-[13px] outline-none"
          :style="{ color: C.text }"
        />
      </div>
      <button
        class="flex h-8 items-center gap-1.5 rounded-md border px-3 text-[13px]"
        :style="{ borderColor: C.border, color: C.textDim, background: C.panel }"
      >
        全部时效 <ChevronDown :size="10" />
      </button>
      <button
        class="flex h-8 items-center gap-1.5 rounded-md border px-3 text-[13px]"
        :style="{ borderColor: C.border, color: C.textDim, background: C.panel }"
      >
        全部挂载 <ChevronDown :size="10" />
      </button>
    </div>

    <!-- Column header -->
    <div
      class="mt-4 grid grid-cols-[minmax(0,2.5fr)_minmax(0,1fr)_80px_minmax(0,1.5fr)_80px_100px] gap-4 border-b pb-3 text-[12px] font-medium"
      :style="{ borderColor: C.border, color: C.textMute }"
    >
      <div>摘要</div>
      <div>类型</div>
      <div>时效</div>
      <div>挂载</div>
      <div>更新时间</div>
      <div>操作</div>
    </div>

    <!-- Rows -->
    <div class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <div
        v-for="m in filteredMemories"
        :key="m.id"
        class="grid grid-cols-[minmax(0,2.5fr)_minmax(0,1fr)_80px_minmax(0,1.5fr)_80px_100px] items-center gap-4 py-3 cursor-pointer transition-all"
        :style="{ background: hoveredRow === m.id ? 'rgba(0,0,0,0.05)' : 'transparent' }"
        @mouseenter="hoveredRow = m.id"
        @mouseleave="hoveredRow = null"
      >
        <!-- Summary -->
        <div class="flex items-center gap-2">
          <div
            class="flex h-6 w-6 items-center justify-center rounded-md bg-black/5"
          >
            <Brain :size="14" :color="C.accent" />
          </div>
          <span class="text-[13px] font-medium truncate" :style="{ color: C.text }">
            {{ m.summary }}
          </span>
        </div>
        <!-- Type badge -->
        <div class="flex items-center gap-2">
          <span
            class="inline-flex rounded-lg px-2 py-0.5 text-[11px] font-medium"
            :style="typeBadgeStyle(m.type)"
          >
            {{ m.typeLabel }}
          </span>
          <span class="text-[11px]" :style="{ color: C.textFaint }">{{ m.source }}</span>
        </div>
        <!-- Duration -->
        <div class="text-[11px]" :style="{ color: C.textMute }">{{ m.duration }}</div>
        <!-- Mount -->
        <div class="text-[12px]" :style="{ color: C.textDim }">{{ m.mount }}</div>
        <!-- Updated -->
        <div class="text-[11px]" :style="{ color: C.textMute }">{{ m.updated }}</div>
        <!-- Actions -->
        <div class="flex items-center gap-1">
          <button
            class="rounded p-1 transition-all hover:bg-black/10 text-[12px] font-medium"
            :style="{ color: C.textDim }"
            title="停用/启用"
          >
            <Power :size="13" />
          </button>
          <button
            class="rounded p-1 transition-all hover:bg-red-50 text-[12px] font-medium"
            :style="{ color: C.red }"
            title="删除"
          >
            <Trash2 :size="13" />
          </button>
          <button
            class="rounded p-1 transition-all hover:bg-black/10"
            :style="{ color: C.textMute }"
            title="更多"
          >
            <MoreHorizontal :size="13" />
          </button>
        </div>
      </div>

      <!-- Empty state -->
      <div
        v-if="filteredMemories.length === 0"
        class="py-16 flex flex-col items-center justify-center"
      >
        <p class="text-sm font-medium" :style="{ color: C.textDim }">
          暂无匹配记忆
        </p>
        <p class="mt-1 text-xs" :style="{ color: C.textMute }">
          试试切换分类或搜索条件
        </p>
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
