import { defineStore } from 'pinia'
import { ref } from 'vue'

export type AgentTab = 'all' | 'executors' | 'personas'

/** 侧栏 UI 态；导航由 vue-router 驱动 */
export const useShellStore = defineStore('shell', () => {
  const isLeftSidebarOpen = ref(true)
  const isRightSidebarOpen = ref(true)
  const isMoreMenuOpen = ref(false)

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
    isLeftSidebarOpen,
    isRightSidebarOpen,
    isMoreMenuOpen,
    toggleLeftSidebar,
    toggleRightSidebar,
    setMoreMenuOpen,
  }
})
