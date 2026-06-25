<script setup lang="ts">
import { useShellStore } from '@/stores/shell'
import FilesPage from './FilesPage.vue'
import ConnectionsPage from './ConnectionsPage.vue'
import DataSourcesPage from './DataSourcesPage.vue'
import MemoriesPage from '@/components/memory/MemoriesPage.vue'

const shell = useShellStore()
</script>

<template>
  <div class="more-section">
    <FilesPage v-if="shell.moreSubPage === 'files'" />
    <ConnectionsPage v-if="shell.moreSubPage === 'connections'" />
    <DataSourcesPage v-if="shell.moreSubPage === 'dataSources'" />
    <MemoriesPage v-if="shell.moreSubPage === 'memories'" />
  </div>
</template>

<style scoped>
.more-section {
  display: flex;
  flex: 1;
  min-height: 0;
  width: 100%;
  height: 100%;
  background: var(--lx-main-bg);
}
</style>
