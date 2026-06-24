import { defineStore } from 'pinia'
import { ref, computed } from 'vue'

export const useWorkspaceStore = defineStore('workspace', () => {
  // 已打开的工作空间列表（本地目录路径）
  const workspaces = ref<string[]>([])

  // 当前选中的工作空间路径
  const activeWorkspace = ref('')

  // 默认工作空间 — 项目运行目录同级的 workspace 文件夹
  const defaultWorkspace = computed(() => {
    // 在 desktop 中由 main 进程提供，这里用相对路径
    // web 环境下用 'default' 作为标识，实际路径由后端解析
    return 'default'
  })

  // 初始化：默认选中默认工作空间
  function init() {
    if (!activeWorkspace.value) {
      activeWorkspace.value = defaultWorkspace.value
    }
  }

  // 添加工作空间到列表（去重）
  function addWorkspace(path: string) {
    if (!path || path === defaultWorkspace.value) return
    if (!workspaces.value.includes(path)) {
      workspaces.value.push(path)
    }
    // 保存到 localStorage
    saveToLocal()
  }

  // 切换当前工作空间
  function setActiveWorkspace(path: string) {
    activeWorkspace.value = path
    saveToLocal()
  }

  // 打开本地工作空间 — 暂用 input 手动输入路径
  // 在 desktop 环境中可通过 IPC 调用原生目录选择器
  function openLocalWorkspace(path: string) {
    if (!path) return
    addWorkspace(path)
    setActiveWorkspace(path)
  }

  // 从 localStorage 恢复
  function loadFromLocal() {
    try {
      const saved = localStorage.getItem('lx-workspaces')
      if (saved) {
        workspaces.value = JSON.parse(saved)
      }
      const savedActive = localStorage.getItem('lx-active-workspace')
      if (savedActive) {
        activeWorkspace.value = savedActive
      } else {
        activeWorkspace.value = defaultWorkspace.value
      }
    } catch {
      activeWorkspace.value = defaultWorkspace.value
    }
  }

  // 保存到 localStorage
  function saveToLocal() {
    try {
      localStorage.setItem('lx-workspaces', JSON.stringify(workspaces.value))
      localStorage.setItem('lx-active-workspace', activeWorkspace.value)
    } catch {
      // ignore
    }
  }

  // 删除工作空间
  function removeWorkspace(path: string) {
    workspaces.value = workspaces.value.filter(w => w !== path)
    if (activeWorkspace.value === path) {
      activeWorkspace.value = defaultWorkspace.value
    }
    saveToLocal()
  }

  // 初始化加载
  loadFromLocal()

  return {
    workspaces,
    activeWorkspace,
    defaultWorkspace,
    addWorkspace,
    setActiveWorkspace,
    openLocalWorkspace,
    removeWorkspace,
    init,
  }
})
