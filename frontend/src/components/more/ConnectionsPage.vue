<script setup lang="ts">
import { ref } from 'vue'
import {
  Search, Filter, Plug, Globe, Zap, Settings, MoreHorizontal,
} from 'lucide-vue-next'
import { C } from '@/theme/colors'

type ConnTab = 'mcp' | 'rest'
const activeTab = ref<ConnTab>('mcp')

interface ConnectorRow {
  id: string
  name: string
  type: string
  status: string
  address: string
  targets: string
  lastCall: string
}

const connectorRows: ConnectorRow[] = [
  { id: 'c1', name: '飞书 MCP', type: 'MCP', status: '已连接', address: 'mcp.feishu.cn:443/std', targets: '市场情报雷达 · 周报自动撰写', lastCall: '2 分钟前' },
  { id: 'c2', name: '企微 MCP', type: 'MCP', status: '已连接', address: 'mcp.wecom.cn:443/std', targets: '默认会话', lastCall: '15 分钟前' },
  { id: 'c3', name: 'GitHub REST', type: 'REST', status: '待授权', address: 'api.github.com/v1/repos', targets: '架构顾问', lastCall: '3 天前' },
  { id: 'c4', name: '内部知识库 MCP', type: 'MCP', status: '已连接', address: 'mcp.internal.corp:8443/kb', targets: '专业顾问 · 数据清洗流水线', lastCall: '1 小时前' },
]

const statusDotColor = (status: string): string => {
  if (status === '已连接' || status === '在线') return '#28C840'
  if (status === '待授权' || status === '上次失败需复核') return '#FEBC2E'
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
          连接管理
        </h2>
        <!-- Status summary badges -->
        <div class="mt-2 flex items-center gap-2">
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            <span class="h-1.5 w-1.5 rounded-full" :style="{ background: '#28C840' }" />
            {{ connectorRows.filter(r => r.status === '已连接').length }} 在线
          </span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span
            class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[11px]"
            :style="{ borderColor: C.border, color: C.textDim }"
          >
            <span class="h-1.5 w-1.5 rounded-full" :style="{ background: '#FEBC2E' }" />
            {{ connectorRows.filter(r => r.status === '待授权').length }} 待授权
          </span>
        </div>
      </div>

      <!-- Action buttons -->
      <div class="flex items-center gap-3">
        <button
          class="rounded-xl border px-4 py-2 text-[13px] font-medium transition-all hover:bg-black/5"
          :style="{ borderColor: C.borderStrong, color: C.textDim, background: C.panel }"
        >
          MCP
        </button>
        <button
          class="rounded-xl px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
          :style="{ background: C.text, color: C.onDark }"
        >
          创建连接
        </button>
      </div>
    </div>

    <!-- Tabs -->
    <div
      class="flex items-center gap-6 border-b pb-2.5 text-[14px] font-medium"
      :style="{ borderColor: C.border }"
    >
      <button
        class="relative pb-1 transition-colors"
        :style="{ color: activeTab === 'mcp' ? C.text : C.textMute }"
        @click="activeTab = 'mcp'"
      >
        MCP
        <div
          v-if="activeTab === 'mcp'"
          class="absolute bottom-0 left-0 right-0 h-[2px] rounded-full"
          :style="{ backgroundColor: C.text }"
        />
      </button>
      <button
        class="relative pb-1 transition-colors"
        :style="{ color: activeTab === 'rest' ? C.text : C.textMute }"
        @click="activeTab = 'rest'"
      >
        REST
        <div
          v-if="activeTab === 'rest'"
          class="absolute bottom-0 left-0 right-0 h-[2px] rounded-full"
          :style="{ backgroundColor: C.text }"
        />
      </button>
    </div>

    <!-- Search + filter -->
    <div class="mt-4 flex items-center gap-3">
      <div
        class="flex h-8 w-64 items-center gap-2 rounded-md border px-3"
        :style="{ borderColor: C.border, background: C.panel }"
      >
        <Search :size="13" :color="C.textMute" />
        <input
          placeholder="搜索连接..."
          class="flex-1 bg-transparent text-[13px] outline-none"
          :style="{ color: C.text }"
        />
      </div>
      <button
        class="flex h-8 items-center gap-1.5 rounded-md border px-3 text-[13px]"
        :style="{ borderColor: C.border, color: C.textDim, background: C.panel }"
      >
        <Filter :size="14" />
        状态筛选
      </button>
    </div>

    <!-- Column header -->
    <div
      class="mt-4 grid grid-cols-[minmax(160px,1.5fr)_80px_80px_minmax(200px,2fr)_minmax(160px,1.5fr)_100px_100px] gap-4 border-b pb-2 text-[12px] font-medium"
      :style="{ borderColor: C.border, color: C.textMute }"
    >
      <div>名称</div>
      <div>类型</div>
      <div>状态</div>
      <div>地址</div>
      <div>挂载对象</div>
      <div>最近调用</div>
      <div>操作</div>
    </div>

    <!-- Rows -->
    <div class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <div
        v-for="row in connectorRows"
        :key="row.id"
        class="grid grid-cols-[minmax(160px,1.5fr)_80px_80px_minmax(200px,2fr)_minmax(160px,1.5fr)_100px_100px] items-center gap-4 rounded-lg py-3 transition-all hover:bg-black/5"
      >
        <!-- Name -->
        <div class="flex items-center gap-2">
          <div class="flex h-6 w-6 items-center justify-center rounded-md bg-black/5">
            <Plug v-if="row.type === 'MCP'" :size="14" :color="C.accent" />
            <Globe v-else :size="14" :color="C.blue" />
          </div>
          <span class="text-[13px] font-medium" :style="{ color: C.text }">
            {{ row.name }}
          </span>
        </div>
        <!-- Type -->
        <div class="text-[11px]" :style="{ color: C.textMute }">{{ row.type }}</div>
        <!-- Status -->
        <div class="flex items-center gap-1.5">
          <span class="h-1.5 w-1.5 rounded-full" :style="{ background: statusDotColor(row.status) }" />
          <span class="text-[11px]" :style="{ color: statusDotColor(row.status) }">{{ row.status }}</span>
        </div>
        <!-- Address -->
        <div
          class="truncate text-[12px]"
          :style="{ color: C.textMute, fontFamily: 'JetBrains Mono, monospace' }"
        >
          {{ row.address }}
        </div>
        <!-- Targets -->
        <div class="text-[12px]" :style="{ color: C.textDim }">{{ row.targets }}</div>
        <!-- Last call -->
        <div class="text-[11px]" :style="{ color: C.textMute }">{{ row.lastCall }}</div>
        <!-- Actions -->
        <div class="flex items-center gap-1">
          <button
            class="rounded p-1 transition-all hover:bg-black/10"
            :style="{ color: C.accent }"
            title="测试"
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
