import {
  onBeforeUnmount,
  onMounted,
  ref,
  watch,
} from "vue"
import {
  fetchDbStatus,
  patchSessionDatasource,
  type DbDatasourceItem,
} from "./DbSessionApi"

const REFRESH_INTERVAL_MS = 30_000

export interface UseSessionDatasourceOptions {
  directory: () => string
  sessionId: () => string | undefined
  onSwitchNotice?: (notice: string) => void
}

export function useSessionDatasource(options: UseSessionDatasourceOptions) {
  const configured = ref(false)
  const loading = ref(false)
  const switching = ref(false)
  const current = ref("")
  const items = ref<DbDatasourceItem[]>([])
  const triggerRef = ref<HTMLElement | null>(null)
  const dropdownOpen = ref(false)
  const dropdownStyle = ref<Record<string, string>>({})

  let pollTimer: ReturnType<typeof setInterval> | undefined

  function statusFor(name: string): string {
    const item = items.value.find((d) => d.name === name)
    return item?.status ?? "unknown"
  }

  function currentItem(): DbDatasourceItem | undefined {
    return items.value.find((d) => d.name === current.value)
  }

  async function refreshStatus(force = false) {
    const dir = options.directory()
    if (!dir) {
      configured.value = false
      items.value = []
      return
    }
    loading.value = true
    try {
      const data = await fetchDbStatus(dir, options.sessionId(), force)
      if (!data?.datasources?.length) {
        configured.value = false
        items.value = []
        current.value = ""
        return
      }
      configured.value = true
      current.value = data.current
      items.value = data.datasources
    } finally {
      loading.value = false
    }
  }

  function calcDropdownStyle(trigger: HTMLElement | null): Record<string, string> {
    if (!trigger) return { visibility: "hidden" }
    const rect = trigger.getBoundingClientRect()
    return {
      position: "fixed",
      bottom: `${globalThis.innerHeight - rect.top + 6}px`,
      left: `${Math.max(0, rect.left)}px`,
      minWidth: `${Math.max(rect.width, 220)}px`,
    }
  }

  function toggleDropdown() {
    if (!configured.value || switching.value) return
    dropdownOpen.value = !dropdownOpen.value
    if (dropdownOpen.value) {
      dropdownStyle.value = calcDropdownStyle(triggerRef.value)
    }
  }

  function closeDropdown() {
    dropdownOpen.value = false
  }

  async function selectDatasource(name: string) {
    if (name === current.value) {
      closeDropdown()
      return
    }
    const sid = options.sessionId()
    const dir = options.directory()
    if (!sid || !dir) {
      closeDropdown()
      return
    }
    switching.value = true
    try {
      const data = await patchSessionDatasource(dir, sid, name)
      if (data) {
        current.value = data.current
        items.value = data.datasources
        const notice = data.notice?.trim()
        if (notice) {
          options.onSwitchNotice?.(notice)
        }
      }
    } finally {
      switching.value = false
      closeDropdown()
    }
  }

  function onDocumentClick(e: MouseEvent) {
    const target = e.target as HTMLElement | null
    if (!target) return
    if (target.closest(".session-ds-dropdown-menu")) return
    if (target.closest(".session-meta-btn--datasource")) return
    closeDropdown()
  }

  watch(
    () => [options.directory(), options.sessionId()] as const,
    () => {
      void refreshStatus()
    },
    { immediate: true },
  )

  onMounted(() => {
    document.addEventListener("click", onDocumentClick)
    pollTimer = setInterval(() => {
      void refreshStatus()
    }, REFRESH_INTERVAL_MS)
  })

  onBeforeUnmount(() => {
    document.removeEventListener("click", onDocumentClick)
    if (pollTimer) {
      clearInterval(pollTimer)
    }
  })

  return {
    configured,
    loading,
    switching,
    current,
    items,
    triggerRef,
    dropdownOpen,
    dropdownStyle,
    statusFor,
    currentItem,
    refreshStatus,
    toggleDropdown,
    selectDatasource,
    setTriggerRef: (el: unknown) => {
      triggerRef.value = el instanceof HTMLElement ? el : null
    },
  }
}

export type SessionDatasourcePickerBindings = ReturnType<typeof useSessionDatasource>

export function datasourceStatusClass(status: string | undefined): string {
  if (status === "available") return "session-ds-dot--available"
  if (status === "unavailable") return "session-ds-dot--unavailable"
  return "session-ds-dot--unknown"
}

export function resolveDatasourceLabel(
  name: string,
  _item: DbDatasourceItem | undefined,
  emptyLabel: string,
): string {
  return name || emptyLabel
}

