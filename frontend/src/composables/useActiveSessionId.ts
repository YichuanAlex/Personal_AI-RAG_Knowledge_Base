import { computed } from 'vue'
import { useRoute } from 'vue-router'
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

export function sessionDetailPath(sessionId: string, directory?: string): string {
  const base = `/session/${encodeURIComponent(sessionId)}`
  if (!directory) return base
  return `${base}?dir=${encodeURIComponent(directory)}`
}

/** 与 chatmsg demo 一致：SessionPageView navigate 回调走整页跳转 */
export function navigateToSessionPath(path: string) {
  window.location.href = path
}
