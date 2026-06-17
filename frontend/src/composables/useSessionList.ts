import { ref, computed, onMounted } from 'vue'

export interface SessionItem {
  id: string
  title: string
}

export function useSessionList(opts: {
  directory: () => string
  currentSessionId: () => string | undefined
  onNavigate: (id: string) => void
}) {
  const sessions = ref<SessionItem[]>([])
  const loading = ref(false)
  const searchQuery = ref('')
  const collapsed = ref(false)
  const showDeleteConfirm = ref(false)
  const deleteTarget = ref<SessionItem | null>(null)
  const deletingId = ref<string | null>(null)

  const filteredSessions = computed(() => {
    const q = searchQuery.value.toLowerCase().trim()
    if (!q) return sessions.value
    return sessions.value.filter((s) => s.title.toLowerCase().includes(q))
  })

  async function loadSessions() {
    const dir = opts.directory()
    if (!dir) return
    loading.value = true
    try {
      const res = await fetch(`/agentrt/session?directory=${encodeURIComponent(dir)}`)
      if (!res.ok) throw new Error(`GET /session list failed: ${res.status}`)
      const rows: { id: string; title?: string }[] = await res.json()
      sessions.value = rows.map((r) => ({ id: r.id, title: r.title ?? '未命名会话' }))
    } catch (e) {
      console.error('Failed to load sessions:', e)
    } finally {
      loading.value = false
    }
  }

  async function createNewSession() {
    const dir = opts.directory()
    if (!dir) return
    try {
      const res = await fetch(`/agentrt/session?directory=${encodeURIComponent(dir)}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ title: '新会话' }),
      })
      if (!res.ok) throw new Error(`POST /session failed: ${res.status}`)
      const j: { id: string } = await res.json()
      await loadSessions()
      opts.onNavigate(j.id)
    } catch (e) {
      console.error('Failed to create session:', e)
    }
  }

  function requestDelete(session: SessionItem) {
    deleteTarget.value = session
    showDeleteConfirm.value = true
  }

  function cancelDelete() {
    showDeleteConfirm.value = false
    deleteTarget.value = null
  }

  async function confirmDelete() {
    const target = deleteTarget.value
    if (!target) return
    deletingId.value = target.id
    const dir = opts.directory()
    try {
      const res = await fetch(
        `/agentrt/session/${encodeURIComponent(target.id)}?directory=${encodeURIComponent(dir!)}`,
        { method: 'DELETE' },
      )
      if (!res.ok) throw new Error(`DELETE /session failed: ${res.status}`)
      sessions.value = sessions.value.filter((s) => s.id !== target.id)
    } catch (e) {
      console.error('Failed to delete session:', e)
    } finally {
      deletingId.value = null
      showDeleteConfirm.value = false
      deleteTarget.value = null
      // 若删除的是当前会话，跳转到新会话
      if (opts.currentSessionId() === target.id) {
        opts.onNavigate(sessions.value[0]?.id ?? '')
      }
    }
  }

  function toggleCollapsed() {
    collapsed.value = !collapsed.value
  }

  onMounted(() => {
    loadSessions()
  })

  return {
    sessions,
    filteredSessions,
    loading,
    searchQuery,
    collapsed,
    showDeleteConfirm,
    deleteTarget,
    deletingId,
    loadSessions,
    createNewSession,
    requestDelete,
    cancelDelete,
    confirmDelete,
    toggleCollapsed,
  }
}
