import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { listAutomations } from '@/api/automationApi'
import { useWorkspaceStore } from '@/stores/workspace'
import type { AutomationView } from '@/types/automation'

export function useAutomationList() {
  const items = ref<AutomationView[]>([])
  const loading = ref(false)
  const error = ref<string | null>(null)
  const workspaceStore = useWorkspaceStore()

  /** 列表应覆盖的工作空间（默认 + 已注册 + 当前活跃） */
  function collectDirectories(): string[] {
    const dirs = new Set<string>()
    const def = workspaceStore.defaultWorkspace
    if (def) dirs.add(def)
    if (workspaceStore.activeWorkspace) dirs.add(workspaceStore.activeWorkspace)
    for (const ws of workspaceStore.workspaces) {
      if (ws.directory) dirs.add(ws.directory)
    }
    return [...dirs]
  }

  async function load(force = false) {
    void force
    const directories = collectDirectories()
    if (directories.length === 0) {
      items.value = []
      return
    }
    loading.value = true
    error.value = null
    try {
      const batches = await Promise.all(
        directories.map(async (directory) => {
          try {
            return await listAutomations(directory)
          } catch {
            return [] as AutomationView[]
          }
        }),
      )
      const merged = new Map<string, AutomationView>()
      for (const list of batches) {
        for (const item of list) {
          const prev = merged.get(item.jobKey)
          if (!prev || item.updatedAt > prev.updatedAt) {
            merged.set(item.jobKey, item)
          }
        }
      }
      items.value = [...merged.values()].sort((a, b) => b.updatedAt - a.updatedAt)
    } catch (e) {
      const msg = e instanceof Error ? e.message : '加载失败'
      error.value = msg
      ElMessage.error(msg)
      items.value = []
    } finally {
      loading.value = false
    }
  }

  watch(
    () => [workspaceStore.activeWorkspace, workspaceStore.workspaces] as const,
    () => { void load(true) },
    { deep: true },
  )

  return { items, loading, error, load, refresh: () => load(true) }
}
