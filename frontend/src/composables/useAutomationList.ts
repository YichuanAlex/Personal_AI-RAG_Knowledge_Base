import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { listAutomations } from '@/api/automationApi'
import type { AutomationView } from '@/types/automation'

export function useAutomationList() {
  const items = ref<AutomationView[]>([])
  const loading = ref(false)
  const error = ref<string | null>(null)

  async function load(force = false) {
    void force
    loading.value = true
    error.value = null
    try {
      items.value = await listAutomations()
    } catch (e) {
      const msg = e instanceof Error ? e.message : '加载失败'
      error.value = msg
      ElMessage.error(msg)
      items.value = []
    } finally {
      loading.value = false
    }
  }

  return { items, loading, error, load, refresh: () => load(true) }
}
