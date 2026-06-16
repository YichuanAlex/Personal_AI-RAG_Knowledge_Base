import {
  onBeforeUnmount,
  onMounted,
  ref,
} from "vue"
import {
  fetchAgentSkills,
  type AgentSkillItem,
} from "./SkillSessionApi"
import {
  bindPromptFooterDropdown,
  closeExclusivePromptFooterDropdown,
  openExclusivePromptFooterDropdown,
} from "../prompt/promptFooterDropdownCoordinator"
import { createPickerRefreshController, pickerIdentityKey, watchPickerIdentity } from "../prompt/promptFooterPickerRefresh"

export interface UseSessionSkillsOptions {
  directory: () => string
  agentName: () => string | undefined
  sessionId: () => string | undefined
}

export function useSessionSkills(options: UseSessionSkillsOptions) {
  const refreshCtl = createPickerRefreshController()
  const items = ref<AgentSkillItem[]>([])
  const triggerRef = ref<HTMLElement | null>(null)
  const dropdownOpen = ref(false)
  const dropdownStyle = ref<Record<string, string>>({})

  const hasItems = () => items.value.length > 0

  async function refreshOnce() {
    const dir = options.directory()
    const agent = options.agentName()
    if (!dir || !agent) {
      if (items.value.length === 0) items.value = []
      return
    }
    const data = await fetchAgentSkills(dir, agent, options.sessionId())
    if (data) items.value = data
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
    if (refreshCtl.uiLocked.value) return
    if (dropdownOpen.value) {
      closeDropdown()
      return
    }
    openExclusivePromptFooterDropdown("skill")
    dropdownOpen.value = true
    dropdownStyle.value = calcDropdownStyle(triggerRef.value)
  }

  function closeDropdown() {
    closeExclusivePromptFooterDropdown("skill", (open) => {
      dropdownOpen.value = open
    })
  }

  function onDocumentClick(e: MouseEvent) {
    const target = e.target as HTMLElement | null
    if (!target) return
    if (target.closest(".prompt-skill-picker__panel-anchor")) return
    if (target.closest(".session-meta-btn--skill")) return
    closeDropdown()
  }

  let unbindCoordinator: (() => void) | undefined
  let stopIdentityWatch: (() => void) | undefined

  stopIdentityWatch = watchPickerIdentity(
    () =>
      pickerIdentityKey(
        options.directory(),
        options.agentName(),
        options.sessionId(),
      ),
    (immediate) => {
      closeDropdown()
      refreshCtl.scheduleRefresh(refreshOnce, immediate)
    },
  )

  onMounted(() => {
    document.addEventListener("click", onDocumentClick)
    unbindCoordinator = bindPromptFooterDropdown("skill", (open) => {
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
    items,
    hasItems,
    triggerRef,
    dropdownOpen,
    dropdownStyle,
    refresh: () => refreshCtl.scheduleRefresh(refreshOnce),
    toggleDropdown,
    closeDropdown,
    setTriggerRef: (el: unknown) => {
      triggerRef.value = el instanceof HTMLElement ? el : null
    },
  }
}

export function resolveSkillPickerLabel(
  count: number,
  emptyLabel: string,
  countLabel: (n: number) => string,
): string {
  if (count <= 0) return emptyLabel
  return countLabel(count)
}
