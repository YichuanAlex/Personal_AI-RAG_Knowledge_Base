import { ref, watch } from 'vue'
import { listAutomations } from '@/api/automationApi'
import { useWorkspaceStore } from '@/stores/workspace'
import type { AutomationView } from '@/types/automation'

export function useAutomationList() {
  const items = ref<AutomationView[]>([])
  const loading = ref(false)
  const error = ref<string | null>(null)
  const workspaceStore = useWorkspaceStore()

  function resolveDirectory(): string | null {
    const dir = workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace
    return dir || null
  }

  async function load(force = false) {
    void force
    const dir = resolveDirectory()
    if (!dir) {
      items.value = []
      return
    }
    loading.value = true
    error.value = null
    try {
      items.value = await listAutomations(dir)
    } catch (e) {
      error.value = e instanceof Error ? e.message : '加载失败'
      items.value = []
    } finally {
      loading.value = false
    }
  }

  watch(
    () => workspaceStore.activeWorkspace,
    () => { void load(true) },
  )

  return { items, loading, error, load, refresh: () => load(true) }
}
