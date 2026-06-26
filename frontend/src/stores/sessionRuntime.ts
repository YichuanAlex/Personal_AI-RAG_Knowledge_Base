import { defineStore } from 'pinia'
import { ref } from 'vue'
import { isSessionExecutionActive } from '@/api/sessionWorkStatus'

export type SessionRunStatus = 'busy' | 'idle'

export interface MountedSession {
  directory: string
  sessionId: string
}

export function sessionKey(directory: string, sessionId: string): string {
  return `${directory}::${sessionId}`
}

export function parseSessionKey(key: string): { directory: string; sessionId: string } | null {
  const idx = key.indexOf('::')
  if (idx <= 0) return null
  return {
    directory: key.slice(0, idx),
    sessionId: key.slice(idx + 2),
  }
}

export type SessionListStatusIcon = 'busy' | 'stopped'

/**
 * 跨会话运行时状态：侧栏展示进行中 / 已完成（未读）标记。
 * 状态按 directory::sessionId 隔离；轮询走全局 /session/status，再映射到所属 workspace。
 */
export const useSessionRuntimeStore = defineStore('sessionRuntime', () => {
  const statusMap = ref<Record<string, SessionRunStatus>>({})
  /** 会话由 busy→idle 后尚未在侧栏点击确认 */
  const stoppedUnread = ref<Set<string>>(new Set())
  const mountedSessions = ref<MountedSession[]>([])
  /** sessionId → 所属 workspace directory（由列表加载 / prompt 注册） */
  const ownerDirectory = ref<Record<string, string>>({})
  /** 曾进入执行期的 sessionKey，用于子任务间隙恢复侧栏进行中图标 */
  const executionWatch = ref<Set<string>>(new Set())

  function registerOwner(sessionId: string, directory: string) {
    if (!sessionId || !directory) return
    if (ownerDirectory.value[sessionId] === directory) return
    ownerDirectory.value = { ...ownerDirectory.value, [sessionId]: directory }
  }

  function unregisterOwner(sessionId: string) {
    if (!ownerDirectory.value[sessionId]) return
    const next = { ...ownerDirectory.value }
    delete next[sessionId]
    ownerDirectory.value = next
  }

  function resolveOwner(sessionId: string, fallback?: string): string | undefined {
    return ownerDirectory.value[sessionId] ?? fallback
  }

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
    registerOwner(sessionId, directory)
    const key = sessionKey(directory, sessionId)
    const prev = statusMap.value[key]
    statusMap.value = { ...statusMap.value, [key]: status }

    if (status === 'busy') {
      stoppedUnread.value = new Set([...stoppedUnread.value].filter((k) => k !== key))
      executionWatch.value = new Set([...executionWatch.value, key])
      ensureMounted(directory, sessionId)
      return
    }

    if (prev === 'busy' && status === 'idle') {
      // 完成态统一进 stoppedUnread（绿点）；点击侧栏项时再 acknowledge
      stoppedUnread.value = new Set([...stoppedUnread.value, key])
      executionWatch.value = new Set([...executionWatch.value].filter((k) => k !== key))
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
    // 子任务间隙 statusMap 可能短暂 idle，executionWatch 仍应显示进行中
    if (executionWatch.value.has(key)) return 'busy'
    return null
  }

  /** 导航前同步锁定 busy，避免树刷新 / 路由切换间隙图标闪没 */
  function pinBusy(directory: string, sessionId: string) {
    if (!directory || !sessionId) return
    registerOwner(sessionId, directory)
    const key = sessionKey(directory, sessionId)
    executionWatch.value = new Set([...executionWatch.value, key])
    if (statusMap.value[key] === 'busy') return
    statusMap.value = { ...statusMap.value, [key]: 'busy' }
    stoppedUnread.value = new Set([...stoppedUnread.value].filter((k) => k !== key))
  }

  function isInExecutionWatch(directory: string, sessionId: string): boolean {
    return executionWatch.value.has(sessionKey(directory, sessionId))
  }

  function isBusy(directory: string, sessionId: string): boolean {
    return statusMap.value[sessionKey(directory, sessionId)] === 'busy'
  }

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
    unregisterOwner(sessionId)
  }

  async function refreshStatuses(
    activeDirectory?: string,
    activeSessionId?: string,
  ) {
    try {
      const res = await fetch('/agentrt/session/status')
      if (!res.ok) return
      const map = (await res.json()) as Record<string, { type?: string }>
      const busyIds = new Set<string>()

      for (const [sid, info] of Object.entries(map)) {
        const directory = resolveOwner(sid)
        if (!directory) continue
        if (info?.type === 'busy') busyIds.add(sid)
        const status: SessionRunStatus = info?.type === 'busy' ? 'busy' : 'idle'
        setStatus(directory, sid, status, activeDirectory, activeSessionId)
      }

      // tracker 在子任务间隙会 idle；需结合编排器 / todo 再判定是否仍执行中
      const staleBusyKeys = Object.entries(statusMap.value)
        .filter(([key, current]) => {
          if (current !== 'busy') return false
          const parsed = parseSessionKey(key)
          return parsed && !busyIds.has(parsed.sessionId)
        })

      await Promise.all(
        staleBusyKeys.map(async ([key]) => {
          const parsed = parseSessionKey(key)
          if (!parsed) return
          const stillActive = await isSessionExecutionActive(
            parsed.sessionId,
            parsed.directory,
            false,
          )
          if (stillActive) {
            pinBusy(parsed.directory, parsed.sessionId)
            return
          }
          setStatus(parsed.directory, parsed.sessionId, 'idle', activeDirectory, activeSessionId)
        }),
      )

      // 子任务间隙可能被误标 idle：对 executionWatch 中的会话尝试恢复 busy
      await Promise.all(
        [...executionWatch.value].map(async (key) => {
          if (statusMap.value[key] === 'busy') return
          const parsed = parseSessionKey(key)
          if (!parsed) return
          const stillActive = await isSessionExecutionActive(
            parsed.sessionId,
            parsed.directory,
            busyIds.has(parsed.sessionId),
          )
          if (stillActive) {
            setStatus(parsed.directory, parsed.sessionId, 'busy', activeDirectory, activeSessionId)
          }
        }),
      )
    } catch {
      /* 后端未就绪时静默 */
    }
  }

  /** 子任务 round-end 时调用：仅当确认不在执行期才标记 idle */
  async function markIdleIfExecutionFinished(
    directory: string,
    sessionId: string,
    trackerBusy = false,
    activeDirectory?: string,
    activeSessionId?: string,
  ) {
    if (!directory || !sessionId) return
    const stillActive = await isSessionExecutionActive(sessionId, directory, trackerBusy)
    if (stillActive) return
    setStatus(directory, sessionId, 'idle', activeDirectory, activeSessionId)
  }

  async function refreshSessionStatus(
    directory: string,
    sessionId: string,
    activeDirectory?: string,
    activeSessionId?: string,
  ) {
    if (!directory || !sessionId) return
    registerOwner(sessionId, directory)
    let trackerBusy = false
    try {
      const res = await fetch('/agentrt/session/status')
      if (res.ok) {
        const map = (await res.json()) as Record<string, { type?: string }>
        trackerBusy = map[sessionId]?.type === 'busy'
      }
    } catch {
      /* ignore */
    }
    const stillActive = await isSessionExecutionActive(sessionId, directory, trackerBusy)
    if (stillActive) {
      setStatus(directory, sessionId, 'busy', activeDirectory, activeSessionId)
      return
    }
    const key = sessionKey(directory, sessionId)
    if (statusMap.value[key] === 'busy' || executionWatch.value.has(key)) {
      await markIdleIfExecutionFinished(
        directory,
        sessionId,
        trackerBusy,
        activeDirectory,
        activeSessionId,
      )
    }
  }

  async function refreshAllStatuses(
    _directories: string[],
    activeDirectory?: string,
    activeSessionId?: string,
  ) {
    await refreshStatuses(activeDirectory, activeSessionId)
  }

  return {
    statusMap,
    stoppedUnread,
    mountedSessions,
    ownerDirectory,
    executionWatch,
    sessionKey,
    registerOwner,
    unregisterOwner,
    resolveOwner,
    setStatus,
    acknowledge,
    listStatusIcon,
    isBusy,
    pinBusy,
    isInExecutionWatch,
    ensureMounted,
    removeMounted,
    releaseInactiveMounts,
    refreshStatuses,
    refreshSessionStatus,
    refreshAllStatuses,
    markIdleIfExecutionFinished,
  }
})
