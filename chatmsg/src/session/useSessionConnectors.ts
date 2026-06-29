import {
  onBeforeUnmount,
  onMounted,
  ref,
} from "vue"
import {
  fetchAgentConnectors,
  patchSessionConnector,
  patchWorkspaceConnector,
  type ConnectorItem,
  type ConnectorKind,
} from "./ConnectorSessionApi"
import {
  bindPromptFooterDropdown,
  closeExclusivePromptFooterDropdown,
  openExclusivePromptFooterDropdown,
} from "../prompt/promptFooterDropdownCoordinator"
import {
  createPickerRefreshController,
  pickerIdentityKey,
  watchPickerIdentity,
} from "../prompt/promptFooterPickerRefresh"

export interface UseSessionConnectorsOptions {
  directory: () => string
  agentName: () => string | undefined
  sessionId: () => string | undefined
}

export function useSessionConnectors(options: UseSessionConnectorsOptions) {
  const refreshCtl = createPickerRefreshController()
  const toggling = ref(false)
  const items = ref<ConnectorItem[]>([])
  const triggerRef = ref<HTMLElement | null>(null)
  const dropdownOpen = ref(false)
  const dropdownStyle = ref<Record<string, string>>({})

  const hasItems = () => items.value.length > 0

  async function refreshOnce() {
    const dir = options.directory()
    const agent = options.agentName()?.trim()
    if (!dir || !agent) {
      if (items.value.length === 0) items.value = []
      return
    }
    const data = await fetchAgentConnectors(dir, agent, options.sessionId())
    // 总是用最新结果更新（含空列表），避免切换 agent 时残留旧 agent 的连接器
    items.value = data?.items ?? []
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
    if (refreshCtl.uiLocked.value || toggling.value) return
    if (dropdownOpen.value) {
      closeDropdown()
      return
    }
    openExclusivePromptFooterDropdown("connector")
    dropdownOpen.value = true
    dropdownStyle.value = calcDropdownStyle(triggerRef.value)
  }

  function closeDropdown() {
    closeExclusivePromptFooterDropdown("connector", (open) => {
      dropdownOpen.value = open
    })
  }

  async function setConnectorEnabled(kind: ConnectorKind, id: string, enabled: boolean) {
    const dir = options.directory()
    const agent = options.agentName()
    const sid = options.sessionId()
    if (!dir || !agent) return
    if (kind === "mcp" && !sid) return
    toggling.value = true
    try {
      const data =
        kind === "rest"
          ? await patchWorkspaceConnector(dir, agent, kind, id, enabled)
          : await patchSessionConnector(dir, sid!, agent, kind, id, enabled)
      if (data?.items) {
        items.value = data.items
      } else {
        const idx = items.value.findIndex((item) => item.kind === kind && item.id === id)
        if (idx >= 0) {
          items.value[idx] = { ...items.value[idx], sessionEnabled: enabled }
        }
      }
    } finally {
      toggling.value = false
    }
  }

  function onDocumentClick(e: MouseEvent) {
    const target = e.target as HTMLElement | null
    if (!target) return
    if (target.closest(".prompt-connector-picker__panel-anchor")) return
    if (target.closest(".session-meta-btn--connector")) return
    closeDropdown()
  }

  let unbindCoordinator: (() => void) | undefined
  let stopIdentityWatch: (() => void) | undefined

  stopIdentityWatch = watchPickerIdentity(
    () =>
      pickerIdentityKey(
        options.directory(),
        options.agentName()?.trim(),
        options.sessionId(),
      ),
    (immediate) => {
      closeDropdown()
      refreshCtl.scheduleRefresh(refreshOnce, immediate)
    },
  )

  onMounted(() => {
    document.addEventListener("click", onDocumentClick)
    unbindCoordinator = bindPromptFooterDropdown("connector", (open) => {
      dropdownOpen.value = open
    })
  })

  onBeforeUnmount(() => {
    stopIdentityWatch?.()
    document.removeEventListener("click", onDocumentClick)
    unbindCoordinator?.()
    refreshCtl.dispose()
  })

  return {
    loading: refreshCtl.uiLocked,
    toggling,
    items,
    hasItems,
    triggerRef,
    dropdownOpen,
    dropdownStyle,
    refresh: () => refreshCtl.scheduleRefresh(refreshOnce),
    toggleDropdown,
    closeDropdown,
    setConnectorEnabled,
    setTriggerRef: (el: unknown) => {
      triggerRef.value = el instanceof HTMLElement ? el : null
    },
  }
}
