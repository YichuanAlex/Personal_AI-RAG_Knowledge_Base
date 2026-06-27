<script setup lang="ts">
import { ref, computed } from 'vue'
import { Zap, ChevronDown } from 'lucide-vue-next'
import { C } from '@/theme/colors'
import TabBar from '@/components/shared/TabBar.vue'
import SearchBar from '@/components/shared/SearchBar.vue'
import SkillCard from './SkillCard.vue'

type SkillTab = 'all' | 'enabled' | 'trial'

const tab = ref<SkillTab>('all')
const query = ref('')

// Enriched skill cards with extra display data (matching reference App.tsx)
const skillCards = computed(() => [
  {
    name: '网页检索',
    desc: '检索公开网页、新闻和资料来源，为会话补充可核验的信息。',
    status: '已启用',
    scope: '公共技能',
    scenes: ['资料核验', '竞品动态', '公开信息'],
    usedBy: ['市场情报雷达', '专业顾问'],
    recent: '最近用于：Q3 竞品分析汇报 · 刚刚',
  },
  {
    name: '文档生成',
    desc: '把会话内容整理成汇报、纪要、邮件、周报和结构化文档。',
    status: '已启用',
    scope: '公共技能',
    scenes: ['汇报', '纪要', '邮件草稿'],
    usedBy: ['周报自动撰写', '创意伙伴'],
    recent: '最近用于：客户复盘邮件草稿 · 38 分钟前',
  },
  {
    name: '数据透视',
    desc: '清洗 CSV 和表格数据，生成统计、透视和趋势判断。',
    status: '试运行',
    scope: '受控技能',
    scenes: ['表格清洗', '指标分析', '趋势判断'],
    usedBy: ['数据清洗流水线'],
    recent: '最近用于：价格带对比表 · 12 分钟前',
  },
])

const tabs = computed(() => [
  { id: 'all', label: '全部' },
  { id: 'enabled', label: '已启用' },
  { id: 'trial', label: '试运行' },
])

const filteredSkills = computed(() => {
  return skillCards.value.filter(item => {
    const matchesTab = tab.value === 'all'
      || (tab.value === 'enabled' ? item.status === '已启用' : item.status === '试运行')
    const keyword = query.value.trim().toLowerCase()
    const matchesQuery = !keyword
      || `${item.name}${item.desc}${item.scenes.join('')}${item.usedBy.join('')}`.toLowerCase().includes(keyword)
    return matchesTab && matchesQuery
  })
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
          <span class="flex items-center gap-1"><Zap :size="10" /> 技能 {{ skillCards.length }}</span>
          <div class="h-2.5 w-px" :style="{ background: C.borderStrong }" />
          <span class="flex items-center gap-1">
            <span class="h-1.5 w-1.5 rounded-full" :style="{ background: '#28C840' }" />
            已启用 {{ skillCards.filter(s => s.status === '已启用').length }}
          </span>
          <span class="flex items-center gap-1">
            <span class="h-1.5 w-1.5 rounded-full" :style="{ background: '#FEBC2E' }" />
            试运行 {{ skillCards.filter(s => s.status === '试运行').length }}
          </span>
        </div>
      </div>
      <div class="flex gap-2">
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
      <div class="w-64"><SearchBar v-model="query" /></div>
      <button
        class="flex h-8 items-center gap-1.5 rounded-md border px-3 text-[13px] transition-all hover:bg-black/5"
        :style="{ borderColor: C.border, color: C.textDim }"
      >
        全部状态
        <ChevronDown :size="13" class="ml-0.5 opacity-50" />
      </button>
    </div>

    <!-- Card grid -->
    <div class="flex-1 overflow-y-auto" style="scrollbar-width: none">
      <div class="grid grid-cols-3 xl:grid-cols-4 gap-4 pb-8">
        <SkillCard
          v-for="item in filteredSkills"
          :key="item.name"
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
