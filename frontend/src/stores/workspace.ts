import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

export interface WorkspaceInfo {
  id: string
  name: string
  directory: string
  userId?: string
  created_at?: string
  updated_at?: string
}

const DEFAULT_WORKSPACE_LS_KEY = 'lx-default-workspace'

function loadDefaultWorkspaceOverride(): string | null {
  try {
    const v = localStorage.getItem(DEFAULT_WORKSPACE_LS_KEY)
    return v && v.trim() ? v.trim() : null
  } catch {
    return null
  }
}

function persistDefaultWorkspaceOverride(path: string) {
  try {
    if (path) localStorage.setItem(DEFAULT_WORKSPACE_LS_KEY, path)
    else localStorage.removeItem(DEFAULT_WORKSPACE_LS_KEY)
  } catch { /* ignore */ }
}

export const useWorkspaceStore = defineStore('workspace', () => {
  // 从后端加载的工作空间列表
  const workspaces = ref<WorkspaceInfo[]>([])

  // 默认工作空间覆盖值（来自系统设置），未设置时回退到 VITE 环境变量
  const defaultWorkspaceOverride = ref<string | null>(loadDefaultWorkspaceOverride())

  // 默认工作空间的 directory 标识：优先用户设置，其次 VITE 环境参数
  const defaultWorkspace = computed(
    () => defaultWorkspaceOverride.value || import.meta.env.VITE_DEFAULT_WORKSPACE || 'default',
  )

  // 当前选中的工作空间路径（directory）
  const activeWorkspace = ref(import.meta.env.VITE_DEFAULT_WORKSPACE || 'default')

  // 加载状态
  const loading = ref(false)

  /** 设置默认工作空间并持久化 */
  function setDefaultWorkspace(path: string) {
    const trimmed = path?.trim() || ''
    defaultWorkspaceOverride.value = trimmed || null
    persistDefaultWorkspaceOverride(trimmed)
  }

  // ===== 后端 API 调用 =====

  async function loadWorkspaces() {
    loading.value = true
    try {
      const res = await fetch('/api/workspace/list', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({}),
      })
      if (!res.ok) throw new Error(`GET workspace/list failed: ${res.status}`)
      const json = await res.json()
      // ApiResponse: { success, message, data }
      if (json.success && Array.isArray(json.data)) {
        workspaces.value = json.data as WorkspaceInfo[]
      } else {
        workspaces.value = []
      }
    } catch (e) {
      console.error('Failed to load workspaces:', e)
      workspaces.value = []
    } finally {
      loading.value = false
    }
  }

  async function addWorkspace(path: string, name?: string) {
    if (!path || path === defaultWorkspace.value) return
    const displayName = name || path.split('/').pop() || path
    try {
      const res = await fetch('/api/workspace/create', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ name: displayName, directory: path }),
      })
      if (!res.ok) throw new Error(`POST workspace/create failed: ${res.status}`)
      const json = await res.json()
      if (json.success && json.data) {
        // 添加到本地列表并去重
        const ws = json.data as WorkspaceInfo
        if (!workspaces.value.find(w => w.id === ws.id)) {
          workspaces.value.push(ws)
        }
      }
    } catch (e) {
      console.error('Failed to create workspace:', e)
    }
  }

  async function removeWorkspace(id: string) {
    try {
      const res = await fetch('/api/workspace/delete', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id }),
      })
      if (!res.ok) throw new Error(`POST workspace/delete failed: ${res.status}`)
      workspaces.value = workspaces.value.filter(w => w.id !== id)
      if (activeWorkspace.value === workspaces.value.find(w => w.id === id)?.directory) {
        activeWorkspace.value = defaultWorkspace.value
      }
    } catch (e) {
      console.error('Failed to delete workspace:', e)
    }
  }

  async function renameWorkspace(id: string, name: string) {
    try {
      const res = await fetch('/api/workspace/update', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ id, name }),
      })
      if (!res.ok) throw new Error(`POST workspace/update failed: ${res.status}`)
      const json = await res.json()
      if (json.success && json.data) {
        const ws = json.data as WorkspaceInfo
        const idx = workspaces.value.findIndex(w => w.id === id)
        if (idx >= 0) workspaces.value[idx] = ws
      }
    } catch (e) {
      console.error('Failed to rename workspace:', e)
    }
  }

  function setActiveWorkspace(path: string) {
    activeWorkspace.value = path
    // 活跃空间是前端偏好，存 localStorage
    try {
      localStorage.setItem('lx-active-workspace', path)
    } catch { /* ignore */ }
  }

  function openLocalWorkspace(path: string, name?: string) {
    if (!path) return
    // 只切换活跃空间，不立即创建 — 等到首个会话创建后才持久化
    setActiveWorkspace(path)
  }

  // 初始化
  async function init() {
    // 恢复上次活跃空间（前端偏好）
    try {
      const savedActive = localStorage.getItem('lx-active-workspace')
      if (savedActive) {
        activeWorkspace.value = savedActive
      }
    } catch { /* ignore */ }

    // 从后端加载工作空间列表
    await loadWorkspaces()
  }

  // 立即执行初始化
  init()

  return {
    workspaces,
    activeWorkspace,
    defaultWorkspace,
    loading,
    loadWorkspaces,
    addWorkspace,
    removeWorkspace,
    renameWorkspace,
    setActiveWorkspace,
    setDefaultWorkspace,
    openLocalWorkspace,
    init,
  }
})
