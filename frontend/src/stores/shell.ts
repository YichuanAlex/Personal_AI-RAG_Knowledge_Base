import { defineStore } from 'pinia'
import { ref } from 'vue'

export type Section = 'tasks' | 'agents' | 'skills' | 'automation' | 'more'
export type MoreSubPage = 'files' | 'connections' | 'dataSources' | 'memories'
export type AgentTab = 'all' | 'executors' | 'personas'

export const useShellStore = defineStore('shell', () => {
  // 导航状态
  const section = ref<Section>('tasks')
  const moreSubPage = ref<MoreSubPage>('files')
  const activeSessionId = ref<string | undefined>(undefined)

  // 侧边栏状态 — desktop 可通过暴露的 API 控制
  const isLeftSidebarOpen = ref(true)
  const isRightSidebarOpen = ref(false)
  const isMoreMenuOpen = ref(false)

  // Section 切换
  function setSection(s: Section) {
    section.value = s
    // 切换到非 tasks 时关闭右侧边栏
    if (s !== 'tasks') {
      isRightSidebarOpen.value = false
    }
  }

  // 点击"新建任务" — 回到欢迎页（无活跃会话）
  function setNewTask() {
    section.value = 'tasks'
    activeSessionId.value = undefined
  }

  // More 子页面切换
  function setMoreSubPage(sub: MoreSubPage) {
    moreSubPage.value = sub
  }

  // 会话切换
  function setActiveSessionId(id: string) {
    activeSessionId.value = id
    section.value = 'tasks'
  }

  // 侧边栏折叠 — desktop 可调用
  function toggleLeftSidebar() {
    isLeftSidebarOpen.value = !isLeftSidebarOpen.value
  }

  function toggleRightSidebar() {
    isRightSidebarOpen.value = !isRightSidebarOpen.value
  }

  function setMoreMenuOpen(open: boolean) {
    isMoreMenuOpen.value = open
  }

  return {
    section, moreSubPage, activeSessionId,
    isLeftSidebarOpen, isRightSidebarOpen, isMoreMenuOpen,
    setSection, setMoreSubPage, setNewTask, setActiveSessionId,
    toggleLeftSidebar, toggleRightSidebar, setMoreMenuOpen,
  }
})
