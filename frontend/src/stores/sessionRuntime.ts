import { defineStore } from 'pinia'
import { ref } from 'vue'

export type SessionRunStatus = 'busy' | 'idle'

export interface MountedSession {
  directory: string
  sessionId: string
}

export function sessionKey(directory: string, sessionId: string): string {
  return `${directory}::${sessionId}`
}

export type SessionListStatusIcon = 'busy' | 'stopped'

/**
 * 跨会话运行时状态：支持多 SessionPageView 并行挂载，侧边栏展示进行中/已停止标记。
 */
export const useSessionRuntimeStore = defineStore('sessionRuntime', () => {
  const statusMap = ref<Record<string, SessionRunStatus>>({})
  /** 会话由 busy→idle 后尚未在侧栏点击确认的 key */
  const stoppedUnread = ref<Set<string>>(new Set())
  const mountedSessions = ref<MountedSession[]>([])

  function isActiveSession(
    directory: string,
    sessionId: string,
    activeDirectory: string | undefined,
    activeSessionId: string | undefined,
  ): boolean {
    return activeSessionId === sessionId && activeDirectory === directory
  }

  function setStatus(
    directory: string,
    sessionId: string,
    status: SessionRunStatus,
    activeDirectory?: string,
    activeSessionId?: string,
  ) {
    if (!directory || !sessionId) return
    const key = sessionKey(directory, sessionId)
    const prev = statusMap.value[key]
    statusMap.value = { ...statusMap.value, [key]: status }

    if (status === 'busy') {
      ensureMounted(directory, sessionId)
      return
    }

    if (prev === 'busy' && status === 'idle') {
      if (isActiveSession(directory, sessionId, activeDirectory, activeSessionId)) {
        acknowledge(directory, sessionId)
      } else {
        stoppedUnread.value = new Set([...stoppedUnread.value, key])
      }
    }
  }

  function acknowledge(directory: string, sessionId: string) {
    const key = sessionKey(directory, sessionId)
    if (statusMap.value[key] === 'busy') return
    const next = new Set(stoppedUnread.value)
    next.delete(key)
    stoppedUnread.value = next
  }

  function listStatusIcon(directory: string, sessionId: string): SessionListStatusIcon | null {
    const key = sessionKey(directory, sessionId)
    if (statusMap.value[key] === 'busy') return 'busy'
    if (stoppedUnread.value.has(key)) return 'stopped'
    return null
  }

  function isBusy(directory: string, sessionId: string): boolean {
    return statusMap.value[sessionKey(directory, sessionId)] === 'busy'
  }

  /**
   * 释放非 busy 且非当前查看的挂载会话，减少后台 SSE 连接与层叠遮挡。
   */
  function releaseInactiveMounts(
    activeDirectory: string | undefined,
    activeSessionId: string | undefined,
  ) {
    mountedSessions.value = mountedSessions.value.filter((item) => {
      const key = sessionKey(item.directory, item.sessionId)
      if (statusMap.value[key] === 'busy') return true
      if (
        activeSessionId
        && activeSessionId === item.sessionId
        && activeDirectory === item.directory
      ) {
        return true
      }
      return false
    })
  }

  function ensureMounted(directory: string, sessionId: string) {
    if (!directory || !sessionId) return
    const exists = mountedSessions.value.some(
      (s) => s.directory === directory && s.sessionId === sessionId,
    )
    if (!exists) {
      mountedSessions.value = [...mountedSessions.value, { directory, sessionId }]
    }
  }

  function removeMounted(directory: string, sessionId: string) {
    mountedSessions.value = mountedSessions.value.filter(
      (s) => !(s.directory === directory && s.sessionId === sessionId),
    )
    const key = sessionKey(directory, sessionId)
    const nextMap = { ...statusMap.value }
    delete nextMap[key]
    statusMap.value = nextMap
    const nextUnread = new Set(stoppedUnread.value)
    nextUnread.delete(key)
    stoppedUnread.value = nextUnread
  }

  async function refreshStatuses(
    directory: string,
    activeDirectory?: string,
    activeSessionId?: string,
  ) {
    if (!directory) return
    try {
      const res = await fetch(
        `/agentrt/session/status?directory=${encodeURIComponent(directory)}`,
      )
      if (!res.ok) return
      const map = (await res.json()) as Record<string, { type?: string }>
      for (const [sid, info] of Object.entries(map)) {
        const status: SessionRunStatus = info?.type === 'busy' ? 'busy' : 'idle'
        setStatus(directory, sid, status, activeDirectory, activeSessionId)
      }
    } catch {
      /* 后端未就绪时静默 */
    }
  }

  async function refreshAllStatuses(
    directories: string[],
    activeDirectory?: string,
    activeSessionId?: string,
  ) {
    await Promise.all(
      directories.map((dir) => refreshStatuses(dir, activeDirectory, activeSessionId)),
    )
  }

  return {
    statusMap,
    stoppedUnread,
    mountedSessions,
    sessionKey,
    setStatus,
    acknowledge,
    listStatusIcon,
    isBusy,
    ensureMounted,
    removeMounted,
    releaseInactiveMounts,
    refreshStatuses,
    refreshAllStatuses,
  }
})
