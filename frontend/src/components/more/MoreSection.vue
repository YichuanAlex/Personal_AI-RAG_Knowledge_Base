<script setup lang="ts">
import { useShellStore, type MoreSubPage } from '@/stores/shell'
import { C } from '@/theme/colors'
import FilesPage from './FilesPage.vue'
import ConnectionsPage from './ConnectionsPage.vue'
import DataSourcesPage from './DataSourcesPage.vue'
import MemoriesPage from './MemoriesPage.vue'

const shell = useShellStore()

const tabs: { id: MoreSubPage; label: string }[] = [
  { id: 'files', label: '文件' },
  { id: 'connections', label: '连接' },
  { id: 'dataSources', label: '数据源' },
  { id: 'memories', label: '记忆' },
]

const currentSubPage = shell.moreSubPage

function setSubPage(id: MoreSubPage) {
  shell.setMoreSubPage(id)
}
</script>

<template>
  <div class="flex h-full flex-col" :style="{ background: C.mainBg }">
    <!-- Tab bar -->
    <div
      class="flex items-center gap-6 border-b px-8 py-2"
      :style="{ borderColor: C.border }"
    >
      <button
        v-for="tab in tabs"
        :key="tab.id"
        class="relative pb-2 text-[14px] font-medium transition-colors"
        :style="{ color: tab.id === currentSubPage ? C.text : C.textMute }"
        @click="setSubPage(tab.id)"
      >
        {{ tab.label }}
        <div
          v-if="tab.id === currentSubPage"
          class="absolute bottom-0 left-0 right-0 h-[2px] rounded-full transition-all"
          :style="{ backgroundColor: C.text }"
        />
      </button>
    </div>

    <!-- Sub-page content -->
    <div class="flex-1 overflow-hidden">
      <FilesPage v-if="currentSubPage === 'files'" />
      <ConnectionsPage v-if="currentSubPage === 'connections'" />
      <DataSourcesPage v-if="currentSubPage === 'dataSources'" />
      <MemoriesPage v-if="currentSubPage === 'memories'" />
    </div>
  </div>
</template>

<style scoped></style>
