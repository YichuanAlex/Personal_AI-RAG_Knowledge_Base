import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useSessionRuntimeStore } from '@/stores/sessionRuntime'
import { useWorkspaceStore } from '@/stores/workspace'

/** 从 /session/:sessionId 路由解析当前会话 id（欢迎页为 undefined） */
export function useActiveSessionId() {
  const route = useRoute()
  return computed(() => {
    const raw = route.params.sessionId
    if (typeof raw === 'string' && raw.trim()) return raw.trim()
    return undefined
  })
}

/** 当前查看会话所属 workspace（优先 route.query.dir） */
export function useSessionViewDirectory() {
  const route = useRoute()
  const workspaceStore = useWorkspaceStore()
  const runtimeStore = useSessionRuntimeStore()
  const activeSessionId = useActiveSessionId()

  return computed(() => {
    const rawDir = route.query.dir
    if (typeof rawDir === 'string' && rawDir.trim()) {
      return decodeURIComponent(rawDir.trim())
    }
    const sid = activeSessionId.value
    if (sid) {
      const resolved = runtimeStore.resolveOwner(
        sid,
        workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace,
      )
      if (resolved) return resolved
    }
    return workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace
  })
}

/** 构建会话详情路径 */
export function sessionDetailPath(
  sessionId: string,
  directory?: string,
  extraQuery?: Record<string, string | undefined>,
): string {
  const base = `/session/${encodeURIComponent(sessionId)}`
  const params = new URLSearchParams()
  if (directory) params.set('dir', directory)
  if (extraQuery) {
    for (const [key, value] of Object.entries(extraQuery)) {
      if (value) params.set(key, value)
    }
  }
  const qs = params.toString()
  return qs ? `${base}?${qs}` : base
}

export function useAutomationSessionReturn() {
  const route = useRoute()
  const router = useRouter()

  const fromAutomation = computed(() => route.query.from === 'automation')
  const automationTitle = computed(() => {
    const raw = route.query.automationTitle
    return typeof raw === 'string' && raw.trim() ? raw.trim() : '自动化任务'
  })

  function backToAutomation() {
    router.push('/automation')
  }

  return { fromAutomation, automationTitle, backToAutomation }
}
