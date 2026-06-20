import { ref, onMounted } from 'vue'

export interface GroupItem {
  id: string
  displayName: string
  description?: string
  coordinator?: string
  memberCount?: number
  discussionEnabled?: boolean
}

interface ApiResult<T> {
  code?: number
  data?: T
  message?: string
}

/**
 * 群组列表 + 启动群组会话。
 *
 * - GET /agentrt/group 拉取可用群组
 * - POST /agentrt/group/{id}/start 创建并绑定群组会话，回调导航到返回的 sessionId
 */
export function useGroupList(opts: {
  onNavigate: (sessionId: string) => void
}) {
  const groups = ref<GroupItem[]>([])
  const loading = ref(false)
  const starting = ref<string | null>(null)

  async function loadGroups() {
    loading.value = true
    try {
      const res = await fetch('/agentrt/group')
      if (!res.ok) throw new Error(`GET /group failed: ${res.status}`)
      const j: ApiResult<GroupItem[]> = await res.json()
      groups.value = Array.isArray(j.data) ? j.data : []
    } catch (e) {
      console.error('Failed to load groups:', e)
    } finally {
      loading.value = false
    }
  }

  async function startGroup(groupId: string, sessionId?: string) {
    starting.value = groupId
    try {
      const res = await fetch(`/agentrt/group/${encodeURIComponent(groupId)}/start`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(sessionId ? { sessionId } : {}),
      })
      if (!res.ok) throw new Error(`POST /group/${groupId}/start failed: ${res.status}`)
      const j: ApiResult<{ sessionId: string; coordinator?: string }> = await res.json()
      const sid = j.data?.sessionId
      if (sid) opts.onNavigate(sid)
      return j.data
    } catch (e) {
      console.error('Failed to start group:', e)
      return null
    } finally {
      starting.value = null
    }
  }

  onMounted(() => {
    loadGroups()
  })

  return { groups, loading, starting, loadGroups, startGroup }
}
