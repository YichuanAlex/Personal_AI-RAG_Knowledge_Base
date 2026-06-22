import { ref, computed, watch, type Ref, type ComputedRef } from "vue"
import {
  fetchSessionList,
  deleteSession as apiDeleteSession,
  postCreateSession,
  SessionApi,
  type SessionRow,
} from "./SessionApi"
import { formatSessionTitle } from "../prompt/skillMessageDisplay"

export interface SessionItem {
  id: string
  title: string
  created_at: number
  updated_at: number
}

type SessionTimeRow = SessionRow & {
  createdAt?: number
  updatedAt?: number
}

function rowToItem(row: SessionRow): SessionItem {
  const timeRow = row as SessionTimeRow
  return {
    id: row.id,
    title: formatSessionTitle(row.title ?? "") || "未命名会话",
    // 同时兼容 snake_case（历史）与 camelCase（Java 返回）
    created_at: row.created_at ?? timeRow.createdAt ?? 0,
    updated_at: row.updated_at ?? timeRow.updatedAt ?? 0,
  }
}

/** 侧边栏宽度（px） */
export const SIDEBAR_WIDTH = 260

export interface UseSessionListOptions {
  /** 当前工作区目录 */
  directory: () => string
  /** 当前会话 ID（用于高亮） */
  currentSessionId: () => string | undefined
  /** 是否为 agentrt 模式 */
  isAgentrtMode: () => boolean
  /** 导航回调 */
  onNavigate: (path: string) => void
  /** 新建会话成功后的回调 */
  onSessionCreated?: (id: string) => void
}

/** 侧边栏会话列表 composable 返回值类型 */
export interface UseSessionListReturn {
  sessions: Ref<SessionItem[]>
  filteredSessions: ComputedRef<SessionItem[]>
  loading: Ref<boolean>
  searchQuery: Ref<string>
  collapsed: Ref<boolean>
  deletingId: Ref<string | null>
  showDeleteConfirm: Ref<boolean>
  deleteTarget: Ref<SessionItem | null>
  loadSessions: () => Promise<void>
  createNewSession: () => Promise<void>
  navigateToSession: (session: SessionItem) => void
  requestDelete: (session: SessionItem) => void
  cancelDelete: () => void
  confirmDelete: () => Promise<void>
  renameSession: (sessionId: string, title: string) => Promise<boolean>
  toggleCollapsed: () => void
}

export function useSessionList(opts: UseSessionListOptions): UseSessionListReturn {
  const sessions = ref<SessionItem[]>([])
  const loading = ref(false)
  const searchQuery = ref("")
  const collapsed = ref(false)
  const deletingId = ref<string | null>(null)
  const showDeleteConfirm = ref(false)
  const deleteTarget = ref<SessionItem | null>(null)

  // 按标题过滤 + 时间倒序
  const filteredSessions = computed(() => {
    const q = searchQuery.value.trim().toLowerCase()
    let list = sessions.value
    if (q) {
      list = list.filter((s) => s.title.toLowerCase().includes(q))
    }
    return list.toSorted((a, b) => (b.created_at ?? 0) - (a.created_at ?? 0))
  })

  // 加载会话列表
  async function loadSessions() {
    const dir = opts.directory()
    if (!dir) return
    loading.value = true
    try {
      const rows = await fetchSessionList(dir)
      sessions.value = rows.map(rowToItem)
    } catch {
      // 静默失败 — 依赖后端就绪
    } finally {
      loading.value = false
    }
  }

  // 新建会话 → 跳转到欢迎页（无会话状态），会话在首次提交时创建
  async function createNewSession() {
    const dir = opts.directory()
    if (!dir) return
    opts.onNavigate("/session")
  }

  // 切换到指定会话（已在当前会话时不重复跳转，便于双击改标题）
  function navigateToSession(session: SessionItem) {
    const dir = opts.directory()
    if (!dir) return
    if (opts.currentSessionId() === session.id) return
    opts.onNavigate(`/session/${session.id}`)
  }

  // 重命名会话标题
  async function renameSession(sessionId: string, title: string): Promise<boolean> {
    const next = title.trim()
    if (!next) return false
    const dir = opts.directory()
    if (!dir) return false
    const item = sessions.value.find((s) => s.id === sessionId)
    if (!item || next === item.title) return true
    try {
      await SessionApi.updateSessionTitle("", sessionId, next)
      item.title = next
      return true
    } catch {
      return false
    }
  }

  // 确认删除弹窗
  function requestDelete(session: SessionItem) {
    deleteTarget.value = session
    showDeleteConfirm.value = true
  }

  function cancelDelete() {
    showDeleteConfirm.value = false
    deleteTarget.value = null
  }

  // 执行删除
  async function confirmDelete() {
    const target = deleteTarget.value
    if (!target) return
    const dir = opts.directory()
    if (!dir) return
    deletingId.value = target.id
    try {
      await apiDeleteSession(target.id, dir)
      sessions.value = sessions.value.filter((s) => s.id !== target.id)
    } catch {
      // 静默失败
    } finally {
      deletingId.value = null
      showDeleteConfirm.value = false
      deleteTarget.value = null
    }
  }

  // 折叠切换
  function toggleCollapsed() {
    collapsed.value = !collapsed.value
  }

  // 目录变化时重新加载
  watch(
    () => opts.directory(),
    () => {
      if (opts.directory()) loadSessions()
    },
    { immediate: true },
  )

  return {
    // state
    sessions,
    filteredSessions,
    loading,
    searchQuery,
    collapsed,
    deletingId,
    showDeleteConfirm,
    deleteTarget,
    // actions
    loadSessions,
    createNewSession,
    navigateToSession,
    requestDelete,
    cancelDelete,
    confirmDelete,
    renameSession,
    toggleCollapsed,
  }
}
