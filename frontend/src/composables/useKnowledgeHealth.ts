import { ref, onMounted } from 'vue'

interface RagHealth {
  ready: boolean
  embedderReady: boolean
  vectorStoreReady: boolean
  lexicalReady: boolean
  rerankerReady: boolean
  providerInfo: string
}

export function useKnowledgeHealth() {
  const health = ref<RagHealth | null>(null)
  const healthLoading = ref(false)
  const healthError = ref('')

  async function fetchHealth() {
    healthLoading.value = true
    healthError.value = ''
    try {
      const res = await fetch('/api/knowledge/health', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({}),
      })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      const json = await res.json()
      if (!json.success) throw new Error(json.message || 'health failed')
      health.value = json.data as RagHealth
    } catch (e: any) {
      healthError.value = e.message || '获取配置失败'
    } finally {
      healthLoading.value = false
    }
  }

  onMounted(() => fetchHealth())

  return { health, healthLoading, healthError, fetchHealth }
}
