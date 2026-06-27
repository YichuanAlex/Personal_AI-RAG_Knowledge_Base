<script setup lang="ts">
import { ref } from 'vue'
import {
  Search, Filter, ChevronDown, ChevronRight, Bot,
  FileText, FileSpreadsheet, PieChart, Image as ImageIcon,
  Star, UploadCloud, MoreHorizontal,
} from 'lucide-vue-next'
import { C } from '@/theme/colors'

interface FileRow {
  id: string
  name: string
  type: string
  updater: string
  time: string
  size: string
}

interface TaskGroup {
  id: string
  name: string
  files: FileRow[]
}

interface FileGroup {
  id: string
  name: string
  taskCount: number
  tasks: TaskGroup[]
}

const FILE_GROUPS: FileGroup[] = [
  {
    id: 'local',
    name: '本体',
    taskCount: 4,
    tasks: [
      {
        id: 't1',
        name: 'Q3 竞品分析汇报',
        files: [
          { id: 'f1', name: '竞品分析框架.md', type: '文档', updater: '陈', time: '刚刚', size: '35 KB' },
          { id: 'f2', name: '市场份额对比.csv', type: '表格', updater: '陈', time: '10分钟前', size: '12 KB' },
        ],
      },
      {
        id: 't2',
        name: 'CRM 迁移风险梳理',
        files: [
          { id: 'f3', name: '迁移风险评估.md', type: '文档', updater: '陈', time: '昨天', size: '18 KB' },
          { id: 'f4', name: '系统架构图.drawio', type: '图表', updater: '陈', time: '昨天', size: '156 KB' },
        ],
      },
      {
        id: 't3',
        name: '客户复盘邮件草稿',
        files: [
          { id: 'f5', name: '复盘邮件_v2.md', type: '文档', updater: '陈', time: '2天前', size: '8 KB' },
        ],
      },
      {
        id: 't4',
        name: '周会纪要分发',
        files: [
          { id: 'f6', name: '第32周周会纪要.md', type: '文档', updater: '陈', time: '3天前', size: '24 KB' },
          { id: 'f7', name: '周会合影.png', type: '图片', updater: '陈', time: '3天前', size: '1.2 MB' },
        ],
      },
    ],
  },
]

const expandedGroups = ref<Record<string, boolean>>({ local: true })
const hoveredFile = ref<string | null>(null)

function toggleGroup(id: string) {
  expandedGroups.value[id] = !expandedGroups.value[id]
}

function fileIconColor(type: string): string {
  switch (type) {
    case '文档': return C.blue
    case '表格': return C.accent
    case '图表': return C.amber
    case '图片': return C.olive
    default: return C.textMute
  }
}

function fileIconComponent(type: string) {
  switch (type) {
    case '文档': return FileText
    case '表格': return FileSpreadsheet
    case '图表': return PieChart
    case '图片': return ImageIcon
    default: return FileText
  }
}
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
          我的文件
        </h2>
        <p class="mt-1.5 text-[13px]" :style="{ color: C.textMute }">
          快捷查看任务成果，上传到云端网盘开启跨端同步。
        </p>
      </div>
      <div
        class="flex h-8 w-64 items-center gap-2 rounded-md border px-3"
        :style="{ borderColor: C.border, background: C.panel }"
      >
        <Search :size="13" :color="C.textMute" />
        <input
          placeholder="搜索文件或任务"
          class="flex-1 bg-transparent text-[13px] outline-none"
          :style="{ color: C.text }"
        />
      </div>
    </div>

    <!-- File list -->
    <div class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <!-- Column header -->
      <div
        class="grid grid-cols-[minmax(240px,1fr)_80px_80px_100px_80px] gap-4 border-b pb-2 text-[12px] font-medium"
        :style="{ borderColor: C.border, color: C.textMute }"
      >
        <div class="pl-6">名称</div>
        <div class="flex cursor-pointer items-center gap-1 transition-colors hover:text-black">
          类型 <Filter :size="10" />
        </div>
        <div>更新人</div>
        <div class="flex cursor-pointer items-center gap-1 transition-colors hover:text-black">
          更新时间 <ChevronDown :size="10" />
        </div>
        <div>大小</div>
      </div>

      <!-- Groups -->
      <div class="mt-1 flex flex-col pb-6">
        <div v-for="group in FILE_GROUPS" :key="group.id" class="flex flex-col">
          <!-- Group header -->
          <button
            class="group flex items-center gap-1.5 py-2 text-left transition-all hover:bg-black/5"
            @click="toggleGroup(group.id)"
          >
            <div class="flex w-5 items-center justify-center" :style="{ color: C.textMute }">
              <ChevronDown v-if="expandedGroups[group.id]" :size="12" />
              <ChevronRight v-else :size="12" />
            </div>
            <span class="text-[13px] font-semibold" :style="{ color: C.text }">
              {{ group.name }}
            </span>
            <span class="text-[11px]" :style="{ color: C.textMute }">
              {{ group.taskCount }} 个任务
            </span>
          </button>

          <!-- Expanded tasks and files -->
          <template v-if="expandedGroups[group.id]">
            <div v-for="task in group.tasks" :key="task.id" class="flex flex-col">
              <!-- Task header row -->
              <div class="flex items-center gap-2 py-1.5 pl-6">
                <div
                  class="flex h-4 w-4 items-center justify-center rounded bg-black/5"
                  :style="{ color: C.textDim }"
                >
                  <Bot :size="10" />
                </div>
                <span class="text-[12px] font-medium" :style="{ color: C.text }">
                  {{ task.name }}
                </span>
              </div>

              <!-- File rows -->
              <div
                v-for="file in task.files"
                :key="file.id"
                class="grid grid-cols-[minmax(240px,1fr)_80px_80px_100px_80px] items-center gap-4 py-1.5 transition-all hover:bg-black/5"
                @mouseenter="hoveredFile = file.id"
                @mouseleave="hoveredFile = null"
              >
                <!-- Name column -->
                <div class="flex items-center gap-2.5 pl-12 pr-4">
                  <div class="flex items-center justify-center rounded bg-black/5 p-1">
                    <component
                      :is="fileIconComponent(file.type)"
                      :size="14"
                      :color="fileIconColor(file.type)"
                    />
                  </div>
                  <span class="truncate text-[12px]" :style="{ color: C.textDim }">
                    {{ file.name }}
                  </span>
                  <!-- Hover actions -->
                  <div
                    v-if="hoveredFile === file.id"
                    class="ml-auto flex items-center gap-0.5"
                  >
                    <button
                      class="rounded p-1 transition-all hover:bg-black/10"
                      :style="{ color: C.textMute }"
                      title="收藏"
                    >
                      <Star :size="12" />
                    </button>
                    <button
                      class="rounded p-1 transition-all hover:bg-black/10"
                      :style="{ color: C.textMute }"
                      title="上传到云端"
                    >
                      <UploadCloud :size="12" />
                    </button>
                    <button
                      class="rounded p-1 transition-all hover:bg-black/10"
                      :style="{ color: C.textMute }"
                      title="更多"
                    >
                      <MoreHorizontal :size="12" />
                    </button>
                  </div>
                </div>
                <!-- Type column -->
                <div class="text-[11px]" :style="{ color: C.textMute }">{{ file.type }}</div>
                <!-- Updater column -->
                <div class="text-[11px]" :style="{ color: C.textMute }">{{ file.updater }}</div>
                <!-- Time column -->
                <div class="text-[11px]" :style="{ color: C.textMute }">{{ file.time }}</div>
                <!-- Size column -->
                <div class="text-[11px]" :style="{ color: C.textMute }">{{ file.size }}</div>
              </div>
            </div>
          </template>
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
