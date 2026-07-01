import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getKnowledgeSummary, listKnowledge } from '@/api/knowledgeApi'
import { useWorkspaceStore } from '@/stores/workspace'
import type { KnowledgeDocView, KnowledgeSummaryView, MountFilter } from '@/types/knowledge'

export function useKnowledgeList() {
  const items = ref<KnowledgeDocView[]>([])
  const summary = ref<KnowledgeSummaryView | null>(null)
  const loading = ref(false)
  const loadError = ref('')
  const keyword = ref('')
  const collectionFilter = ref('')
  const mountFilter = ref<MountFilter>('all')
  const page = ref(1)
  const pageSize = ref(20)
  const totalElements = ref(0)
  const totalPages = ref(0)
  const workspaceStore = useWorkspaceStore()

  let keywordTimer: ReturnType<typeof setTimeout> | null = null

  function resolveDirectory(): string | null {
    return workspaceStore.activeWorkspace || null
  }

  async function load() {
    const dir = resolveDirectory()
    if (!dir) return
    loading.value = true
    loadError.value = ''
    try {
      const [listResult, summaryResult] = await Promise.all([
        listKnowledge({
          directory: dir,
          keyword: keyword.value || undefined,
          collection: collectionFilter.value || undefined,
          page: page.value,
          size: pageSize.value,
        }),
        getKnowledgeSummary(dir),
      ])
      items.value = listResult.content
      totalElements.value = listResult.totalElements
      totalPages.value = listResult.totalPages
      summary.value = summaryResult
    } catch (e: any) {
      items.value = []
      totalElements.value = 0
      totalPages.value = 0
      loadError.value = e.message || '加载失败'
      ElMessage.error('加载知识库失败: ' + (e.message || '未知错误'))
    } finally {
      loading.value = false
    }
  }

  function setKeyword(value: string) {
    keyword.value = value
    page.value = 1
    if (keywordTimer) clearTimeout(keywordTimer)
    keywordTimer = setTimeout(() => void load(), 300)
  }

  function setCollectionFilter(value: string) {
    collectionFilter.value = value
    page.value = 1
    void load()
  }

  function setMountFilter(value: MountFilter) {
    mountFilter.value = value
    page.value = 1
    void load()
  }

  function setPage(value: number) {
    page.value = value
    void load()
  }

  function setPageSize(value: number) {
    pageSize.value = value
    page.value = 1
    void load()
  }

  watch(
    () => workspaceStore.activeWorkspace,
    () => {
      keyword.value = ''
      collectionFilter.value = ''
      mountFilter.value = 'all'
      page.value = 1
      void load()
    }
  )

  void load()

  return {
    items,
    summary,
    loading,
    loadError,
    keyword,
    collectionFilter,
    mountFilter,
    page,
    pageSize,
    totalElements,
    totalPages,
    load,
    setKeyword,
    setCollectionFilter,
    setMountFilter,
    setPage,
    setPageSize,
    resolveDirectory,
  }
}
