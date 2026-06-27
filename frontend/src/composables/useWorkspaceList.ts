import { ref, reactive } from 'vue'
import { useWorkspaceStore, type WorkspaceInfo } from '@/stores/workspace'
import { useSessionRuntimeStore } from '@/stores/sessionRuntime'

export interface WorkspaceSessionItem {
  id: string
  title: string
}

export interface WorkspaceGroup {
  workspace: WorkspaceInfo | null   // null = default workspace
  directory: string
  name: string
  sessions: WorkspaceSessionItem[]
  loading: boolean
  collapsed: boolean
}

/**
 * 工作空间分组会话列表管理。
 * default 空间在"任务"组下，其他空间在"工作空间"组下。
 */
export function useWorkspaceList() {
  const workspaceStore = useWorkspaceStore()
  const runtimeStore = useSessionRuntimeStore()

  const defaultDir = import.meta.env.VITE_DEFAULT_WORKSPACE || 'default'

  // "任务"组 — default 空间的会话
  const defaultGroup = reactive<WorkspaceGroup>({
    workspace: null,
    directory: defaultDir,
    name: '任务',
    sessions: [],
    loading: false,
    collapsed: false,
  })

  // "工作空间"组 — 各具体空间的子组
  const workspaceSectionCollapsed = ref(false)
  const otherGroups = reactive<Map<string, WorkspaceGroup>>(new Map())
  /** 忽略过期的并发列表请求 */
  const loadGeneration = new Map<string, number>()

  function parseSessionRows(json: unknown): { id: string; title?: string }[] {
    if (Array.isArray(json)) return json
    if (json && typeof json === 'object' && Array.isArray((json as { data?: unknown }).data)) {
      return (json as { data: { id: string; title?: string }[] }).data
    }
    return []
  }

  /** 加载某个空间的会话 */
  async function loadSessions(dir: string, opts?: { force?: boolean }) {
    const group = getGroup(dir)
    if (!group) return
    const gen = (loadGeneration.get(dir) ?? 0) + 1
    loadGeneration.set(dir, gen)
    const showLoading = group.sessions.length === 0
    if (showLoading) group.loading = true
    try {
      const res = await fetch(`/agentrt/session?directory=${encodeURIComponent(dir)}`)
      if (!res.ok) throw new Error(`GET /session list failed: ${res.status}`)
      if (!opts?.force && loadGeneration.get(dir) !== gen) return
      const rows = parseSessionRows(await res.json())
      const nextSessions = rows.map((r) => ({ id: r.id, title: r.title ?? '未命名会话' }))
      for (const row of nextSessions) {
        runtimeStore.registerOwner(row.id, dir)
      }
      const sameList = group.sessions.length === nextSessions.length
        && group.sessions.every((s, i) => {
          const n = nextSessions[i]
          return n && s.id === n.id && s.title === n.title
        })
      if (!sameList) {
        group.sessions = nextSessions
      }
    } catch (e) {
      console.error(`Failed to load sessions for ${dir}:`, e)
    } finally {
      if (showLoading && loadGeneration.get(dir) === gen) {
        group.loading = false
      }
    }
  }

  /** 本地立即移除会话（删除成功后乐观更新，避免并发 load 把已删项刷回来） */
  function removeSessionFromList(dir: string, sessionId: string) {
    const group = getGroup(dir)
    if (!group) return
    group.sessions = group.sessions.filter((s) => s.id !== sessionId)
  }

  /** 加载所有空间的会话 */
  async function loadAllSessions() {
    await loadSessions(defaultDir)
    for (const ws of workspaceStore.workspaces) {
      await loadSessions(ws.directory)
    }
  }

  /** 获取某个空间的 group */
  function getGroup(dir: string): WorkspaceGroup | undefined {
    if (dir === defaultDir) return defaultGroup
    return otherGroups.get(dir)
  }

  /** 获取某个空间的会话数量 */
  function getSessionCount(dir: string): number {
    const group = getGroup(dir)
    return group?.sessions.length ?? 0
  }

  /** 获取某个空间的会话列表 */
  function getSessions(dir: string): WorkspaceSessionItem[] {
    const group = getGroup(dir)
    return group?.sessions ?? []
  }

  /** 同步 workspace store 的变化到 groups map */
  function syncGroups() {
    // 移除已不存在的工作空间 group
    for (const dir of otherGroups.keys()) {
      if (!workspaceStore.workspaces.find(w => w.directory === dir)) {
        otherGroups.delete(dir)
      }
    }
    // 添加新的工作空间 group
    for (const ws of workspaceStore.workspaces) {
      if (!otherGroups.has(ws.directory)) {
        otherGroups.set(ws.directory, {
          workspace: ws,
          directory: ws.directory,
          name: ws.name,
          sessions: [],
          loading: false,
          collapsed: false,
        })
      } else {
        // 更新名称（用户可能 rename 了）
        const group = otherGroups.get(ws.directory)!
        group.workspace = ws
        group.name = ws.name
      }
    }
  }

  /** 折叠/展开某个子空间 */
  function toggleCollapsed(dir: string) {
    const group = getGroup(dir)
    if (group) group.collapsed = !group.collapsed
  }

  /** 折叠/展开"任务"组 */
  function toggleDefaultCollapsed() {
    defaultGroup.collapsed = !defaultGroup.collapsed
  }

  /** 折叠/展开"工作空间"大组 */
  function toggleWorkspaceSectionCollapsed() {
    workspaceSectionCollapsed.value = !workspaceSectionCollapsed.value
  }

  /** "工作空间"组下的子空间有序列表 */
  function workspaceSubGroups(): WorkspaceGroup[] {
    const result: WorkspaceGroup[] = []
    for (const ws of workspaceStore.workspaces) {
      const group = otherGroups.get(ws.directory)
      if (group) result.push(group)
    }
    return result
  }

  /** 总会话数（所有工作空间） */
  function totalWorkspaceSessionCount(): number {
    let count = 0
    for (const ws of workspaceStore.workspaces) {
      count += getSessionCount(ws.directory)
    }
    return count
  }

  return {
    defaultGroup,
    workspaceSectionCollapsed,
    otherGroups,
    loadSessions,
    loadAllSessions,
    removeSessionFromList,
    syncGroups,
    getGroup,
    getSessionCount,
    getSessions,
    toggleCollapsed,
    toggleDefaultCollapsed,
    toggleWorkspaceSectionCollapsed,
    workspaceSubGroups,
    totalWorkspaceSessionCount,
  }
}
