import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import type { DurationFilter, MemorySummaryView, MemoryTabId, MemoryView, MountFilter } from '@/types/memory'
import { getMemorySummary, listMemories } from '@/api/memoryApi'
import { useWorkspaceStore } from '@/stores/workspace'
import { useUserStore } from '@/stores/user'
import { showSecondaryFilters, tabToApiTab, isArchivedTab } from '@/components/memory/memoryMeta'

export function useMemoryList() {
  const items = ref<MemoryView[]>([])
  const summary = ref<MemorySummaryView | null>(null)
  const loading = ref(false)
  const error = ref<string | null>(null)
  const activeTab = ref<MemoryTabId>('all')
  const keyword = ref('')
  const durationFilter = ref<DurationFilter>('all')
  const mountFilter = ref<MountFilter>('all')
  const workspaceStore = useWorkspaceStore()
  const userStore = useUserStore()

  userStore.init()

  let keywordTimer: ReturnType<typeof setTimeout> | null = null

  function resolveDirectory(): string | null {
    return workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace || null
  }

  function resolveUserId(): string {
    return userStore.requireUserId()
  }

  async function loadSummary() {
    const dir = resolveDirectory()
    if (!dir) {
      summary.value = null
      return
    }
    try {
      summary.value = await getMemorySummary(dir, resolveUserId())
    } catch {
      summary.value = null
    }
  }

  async function load() {
    const dir = resolveDirectory()
    if (!dir) {
      items.value = []
      summary.value = null
      return
    }
    loading.value = true
    error.value = null
    try {
      const page = await listMemories({
        directory: dir,
        userId: resolveUserId(),
        keyword: keyword.value.trim() || undefined,
        tab: tabToApiTab(activeTab.value),
        duration: showSecondaryFilters(activeTab.value) ? durationFilter.value : undefined,
        mount: showSecondaryFilters(activeTab.value) ? mountFilter.value : undefined,
        status: isArchivedTab(activeTab.value) ? 'ARCHIVED' : 'ACTIVE',
        page: 1,
        size: 100,
      })
      items.value = page.content
      await loadSummary()
    } catch (e) {
      const msg = e instanceof Error ? e.message : '加载失败'
      ElMessage.error(msg)
      items.value = []
    } finally {
      loading.value = false
    }
  }

  function setTab(tab: MemoryTabId) {
    activeTab.value = tab
    if (!showSecondaryFilters(tab)) {
      durationFilter.value = 'all'
      mountFilter.value = 'all'
    }
    void load()
  }

  function setKeyword(value: string) {
    keyword.value = value
    if (keywordTimer) clearTimeout(keywordTimer)
    keywordTimer = setTimeout(() => { void load() }, 300)
  }

  function setDurationFilter(value: DurationFilter) {
    durationFilter.value = value
    void load()
  }

  function setMountFilter(value: MountFilter) {
    mountFilter.value = value
    void load()
  }

  watch(
    () => workspaceStore.activeWorkspace,
    () => {
      activeTab.value = 'all'
      durationFilter.value = 'all'
      mountFilter.value = 'all'
      void load()
    },
  )

  void load()

  return {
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
  }
}
