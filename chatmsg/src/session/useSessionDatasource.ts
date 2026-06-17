import {
  onBeforeUnmount,
  onMounted,
  ref,
} from "vue"
import {
  fetchDatasourceList,
  patchWorkspaceDatasource,
  type DatasourceItem,
} from "./DbSessionApi"
import {
  bindPromptFooterDropdown,
  closeExclusivePromptFooterDropdown,
  openExclusivePromptFooterDropdown,
} from "../prompt/promptFooterDropdownCoordinator"
import {
  createPickerRefreshController,
  datasourcePickerIdentityKey,
  watchPickerIdentity,
} from "../prompt/promptFooterPickerRefresh"

const REFRESH_INTERVAL_MS = 30_000

export interface UseSessionDatasourceOptions {
  directory: () => string
  sessionId: () => string | undefined
  onSwitchNotice?: (notice: string) => void
}

export function useSessionDatasource(options: UseSessionDatasourceOptions) {
  const refreshCtl = createPickerRefreshController()
  const configured = ref(false)
  const toggling = ref(false)
  const activeId = ref("")
  const items = ref<DatasourceItem[]>([])
  const triggerRef = ref<HTMLElement | null>(null)
  const dropdownOpen = ref(false)
  const dropdownStyle = ref<Record<string, string>>({})

  let pollTimer: ReturnType<typeof setInterval> | undefined

  function currentItem(): DatasourceItem | undefined {
    if (!activeId.value) return undefined
    return items.value.find((d) => d.id === activeId.value)
  }

  async function refreshOnce() {
    const dir = options.directory()
    if (!dir) {
      if (!configured.value) {
        items.value = []
        activeId.value = ""
      }
      return
    }
    const data = await fetchDatasourceList(dir, options.sessionId())
    if (!data?.items?.length) {
      // 后台 refresh 失败/空响应：保留已展示的数据源条，避免 v-if 卸载闪烁
      if (!configured.value) {
        items.value = []
        activeId.value = ""
      }
      return
    }
    configured.value = true
    activeId.value = data.activeDatasourceId ?? data.current ?? ""
    items.value = data.items
    const notice = data.notice?.trim()
    if (notice) {
      options.onSwitchNotice?.(notice)
    }
  }

  function calcDropdownStyle(trigger: HTMLElement | null): Record<string, string> {
    if (!trigger) return { visibility: "hidden" }
    const rect = trigger.getBoundingClientRect()
    return {
      position: "fixed",
      bottom: `${globalThis.innerHeight - rect.top + 6}px`,
      left: `${Math.max(0, rect.left)}px`,
      minWidth: `${Math.max(rect.width, 300)}px`,
    }
  }

  function toggleDropdown() {
    if (!configured.value || toggling.value || refreshCtl.uiLocked.value) return
    if (dropdownOpen.value) {
      closeDropdown()
      return
    }
    openExclusivePromptFooterDropdown("datasource")
    dropdownOpen.value = true
    dropdownStyle.value = calcDropdownStyle(triggerRef.value)
  }

  function closeDropdown() {
    closeExclusivePromptFooterDropdown("datasource", (open) => {
      dropdownOpen.value = open
    })
  }

  async function setDatasourceEnabled(id: string, enabled: boolean) {
    const dir = options.directory()
    if (!dir) return
    toggling.value = true
    try {
      const data = await patchWorkspaceDatasource(dir, id, enabled)
      if (data?.items) {
        items.value = data.items
        activeId.value = data.activeDatasourceId ?? data.current ?? ""
      } else if (!enabled) {
        const idx = items.value.findIndex((item) => item.id === id)
        if (idx >= 0) {
          items.value[idx] = { ...items.value[idx], sessionEnabled: false }
        }
        if (activeId.value === id) {
          activeId.value = ""
        }
      }
    } finally {
      toggling.value = false
    }
  }

  function onDocumentClick(e: MouseEvent) {
    const target = e.target as HTMLElement | null
    if (!target) return
    if (target.closest(".prompt-datasource-picker__panel-anchor")) return
    if (target.closest(".session-meta-btn--datasource")) return
    closeDropdown()
  }

  let unbindCoordinator: (() => void) | undefined
  let stopIdentityWatch: (() => void) | undefined

  stopIdentityWatch = watchPickerIdentity(
    () => datasourcePickerIdentityKey(options.directory(), options.sessionId()),
    (immediate) => {
      closeDropdown()
      refreshCtl.scheduleRefresh(refreshOnce, immediate)
    },
  )

  onMounted(() => {
    document.addEventListener("click", onDocumentClick)
    unbindCoordinator = bindPromptFooterDropdown("datasource", (open) => {
      dropdownOpen.value = open
    })
    pollTimer = setInterval(() => {
      refreshCtl.scheduleRefresh(refreshOnce)
    }, REFRESH_INTERVAL_MS)
  })

  onBeforeUnmount(() => {
    stopIdentityWatch?.()
    document.removeEventListener("click", onDocumentClick)
    unbindCoordinator?.()
    if (pollTimer) {
      clearInterval(pollTimer)
    }
    refreshCtl.dispose()
  })

  return {
    configured,
    loading: refreshCtl.uiLocked,
    toggling,
    activeId,
    current: activeId,
    items,
    triggerRef,
    dropdownOpen,
    dropdownStyle,
    currentItem,
    refresh: () => refreshCtl.scheduleRefresh(refreshOnce),
    toggleDropdown,
    closeDropdown,
    setDatasourceEnabled,
    setTriggerRef: (el: unknown) => {
      triggerRef.value = el instanceof HTMLElement ? el : null
    },
  }
}

export type SessionDatasourcePickerBindings = ReturnType<typeof useSessionDatasource>
