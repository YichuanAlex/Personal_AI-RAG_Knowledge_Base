<script setup lang="ts">
import { ref } from 'vue'
import {
  Search, Database, Zap, Settings, MoreHorizontal,
} from 'lucide-vue-next'
import { C } from '@/theme/colors'

interface DataSourceRow {
  id: string
  name: string
  type: string
  status: string
  database: string
  targets: string
  lastQuery: string
  isDefault: boolean
}

const dataSources: DataSourceRow[] = [
  { id: 'ds1', name: '主业务库', type: 'PostgreSQL', status: '已连接', database: 'biz_core', targets: '数据清洗流水线 · 专业顾问', lastQuery: '5 分钟前', isDefault: true },
  { id: 'ds2', name: '日志分析库', type: 'ClickHouse', status: '已连接', database: 'event_logs', targets: '市场情报雷达', lastQuery: '30 分钟前', isDefault: false },
  { id: 'ds3', name: '客户画像库', type: 'MySQL', status: '试运行', database: 'crm_profile', targets: '架构顾问', lastQuery: '2 小时前', isDefault: false },
]

const hoveredRow = ref<string | null>(null)

const statusDotColor = (status: string): string => {
  if (status === '已连接' || status === '在线') return '#28C840'
  if (status === '试运行') return '#FEBC2E'
  if (status === '断开' || status === '错误') return '#FF5F57'
  return C.textMute
}
</script>

<template>
  <div class="page-root">
    <!-- Header -->
    <div class="mb-5 flex items-start justify-between">
      <div>
        <h2 class="text-[22px] font-semibold" :style="{ color: C.text }">
          数据源
        </h2>
        <!-- Status summary -->
        <div class="mt-2 flex items-center gap-2">
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ dataSources.length }} 个数据源
          </span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            <span class="h-1.5 w-1.5 rounded-full" :style="{ background: '#28C840' }" />
            {{ dataSources.filter(ds => ds.status === '已连接').length }} 可用
          </span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            {{ dataSources.filter(ds => ds.isDefault).length }} 默认
          </span>
        </div>
      </div>

      <button
        class="rounded-xl px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
        :style="{ background: C.text, color: C.onDark }"
      >
        创建数据源
      </button>
    </div>

    <!-- Search + filter -->
    <div class="mt-3 flex items-center gap-3">
      <div
        class="flex h-8 w-64 items-center gap-2 rounded-md border px-3"
        :style="{ borderColor: C.border, background: C.panel }"
      >
        <Search :size="13" :color="C.textMute" />
        <input
          placeholder="搜索数据源..."
          class="flex-1 bg-transparent text-[13px] outline-none"
          :style="{ color: C.text }"
        />
      </div>
      <button
        class="flex h-8 items-center gap-1.5 rounded-md border px-3 text-[13px]"
        :style="{ borderColor: C.border, color: C.textDim, background: C.panel }"
      >
        类型筛选
      </button>
    </div>

    <!-- Column header -->
    <div
      class="mt-4 grid grid-cols-[minmax(160px,1.5fr)_100px_80px_minmax(160px,1.5fr)_minmax(160px,1.5fr)_100px_100px] gap-4 border-b pb-2 text-[12px] font-medium"
      :style="{ borderColor: C.border, color: C.textMute }"
    >
      <div>名称</div>
      <div>类型</div>
      <div>状态</div>
      <div>数据库</div>
      <div>挂载对象</div>
      <div>最近查询</div>
      <div>操作</div>
    </div>

    <!-- Rows -->
    <div class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <div
        v-for="ds in dataSources"
        :key="ds.id"
        class="grid grid-cols-[minmax(160px,1.5fr)_100px_80px_minmax(160px,1.5fr)_minmax(160px,1.5fr)_100px_100px] items-center gap-4 rounded-lg py-3 transition-all"
        :style="{ background: hoveredRow === ds.id ? 'rgba(24,33,22,0.06)' : 'transparent' }"
        @mouseenter="hoveredRow = ds.id"
        @mouseleave="hoveredRow = null"
      >
        <!-- Name -->
        <div class="flex items-center gap-2">
          <div class="flex h-6 w-6 items-center justify-center rounded-md bg-black/5">
            <Database :size="14" :color="C.accent" />
          </div>
          <span class="text-[13px] font-medium" :style="{ color: C.text }">
            {{ ds.name }}
          </span>
          <span
            v-if="ds.isDefault"
            class="rounded bg-black/5 px-1.5 py-0.5 text-[10px] font-medium"
            :style="{ color: C.textDim }"
          >
            默认
          </span>
        </div>
        <!-- Type -->
        <div class="text-[11px]" :style="{ color: C.textMute }">{{ ds.type }}</div>
        <!-- Status -->
        <div class="flex items-center gap-1.5">
          <span class="h-1.5 w-1.5 rounded-full" :style="{ background: statusDotColor(ds.status) }" />
          <span class="text-[11px]" :style="{ color: statusDotColor(ds.status) }">{{ ds.status }}</span>
        </div>
        <!-- Database -->
        <div
          class="truncate text-[12px]"
          :style="{ color: C.textMute, fontFamily: 'JetBrains Mono, monospace' }"
        >
          {{ ds.database }}
        </div>
        <!-- Targets -->
        <div class="text-[12px]" :style="{ color: C.textDim }">{{ ds.targets }}</div>
        <!-- Last query -->
        <div class="text-[11px]" :style="{ color: C.textMute }">{{ ds.lastQuery }}</div>
        <!-- Actions -->
        <div class="flex items-center gap-1">
          <button
            class="rounded p-1 transition-all hover:bg-black/10"
            :style="{ color: C.accent }"
            title="查询"
          >
            <Zap :size="13" />
          </button>
          <button
            class="rounded p-1 transition-all hover:bg-black/10"
            :style="{ color: C.textDim }"
            title="管理"
          >
            <Settings :size="13" />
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
input::placeholder {
  color: var(--lx-text-mute);
}
</style>
