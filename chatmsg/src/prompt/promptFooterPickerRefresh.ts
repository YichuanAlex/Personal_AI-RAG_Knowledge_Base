import { ref, watch, type Ref, type WatchStopHandle } from "vue"

export type PickerRefreshController = {
  initialLoading: Ref<boolean>
  /** 仅首屏无数据或用户 toggling 时锁定按钮，后台 refresh 不闪 opacity */
  uiLocked: Ref<boolean>
  scheduleRefresh: (run: () => Promise<void>, immediate?: boolean) => void
  dispose: () => void
}

/** 底部技能/连接器/数据源 picker：防抖 + 静默后台刷新 */
export function createPickerRefreshController(debounceMs = 240): PickerRefreshController {
  const initialLoading = ref(true)
  const uiLocked = ref(false)
  let timer: ReturnType<typeof setTimeout> | undefined

  async function execute(run: () => Promise<void>) {
    const blocking = initialLoading.value
    if (blocking) uiLocked.value = true
    try {
      await run()
    } finally {
      if (blocking) {
        uiLocked.value = false
        initialLoading.value = false
      }
    }
  }

  function scheduleRefresh(run: () => Promise<void>, immediate = false) {
    clearTimeout(timer)
    if (immediate && initialLoading.value) {
      void execute(run)
      return
    }
    timer = setTimeout(() => {
      void execute(run)
    }, debounceMs)
  }

  function dispose() {
    clearTimeout(timer)
    timer = undefined
  }

  return { initialLoading, uiLocked, scheduleRefresh, dispose }
}

/** 仅在 directory / agent / session 身份实际变化时触发 refresh，避免流式回复期间重复拉取 */
export function watchPickerIdentity(
  getKey: () => string,
  onChange: (immediate: boolean) => void,
): WatchStopHandle {
  let prev: string | undefined
  return watch(
    getKey,
    (key) => {
      const immediate = prev === undefined
      if (!immediate && key === prev) return
      prev = key
      onChange(immediate)
    },
    { immediate: true },
  )
}

export function pickerIdentityKey(
  directory: string,
  agentName: string | undefined,
  sessionId: string | undefined,
): string {
  return `${directory}\0${agentName ?? ""}\0${sessionId ?? ""}`
}

export function datasourcePickerIdentityKey(
  directory: string,
  sessionId: string | undefined,
): string {
  return `${directory}\0${sessionId ?? ""}`
}
