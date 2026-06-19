import type { UserMessage } from "../shared/sdk/client"
import { computed, onUnmounted, reactive, ref, watch, type ComputedRef, type Ref } from "vue"
import { DateTime, DurationUnit, Interval } from "luxon"
import { useAutoScroll } from "../shared/hooks/useAutoScroll"
import type { TurnTypes } from "./TurnTypes"
import type { ViewProps } from "./ViewProps"
import type { I18nLike } from "../shared/types/i18n"

type I18n = I18nLike

const diffInit = 20

/** 单轮会话副作用与本地 UI：复制/反馈、sticky、自动滚动、diff 分页、重试与 duration、状态防抖（Vue 版） */
export class EffectsModel {
  static create(input: {
    props: ViewProps
    i18n: I18n
    message: ComputedRef<UserMessage | undefined>
    lastAssistantMessage: ComputedRef<{ time: { completed?: number } } | undefined>
    working: TurnTypes.WorkingModelState["working"]
    retry: TurnTypes.WorkingModelState["retry"]
    rawStatus: TurnTypes.WorkingModelState["rawStatus"]
    permissionCount: ComputedRef<number>
    displayResponse: TurnTypes.WorkingModelState["displayResponse"]
  }): TurnTypes.EffectsModelState {
    const { props, i18n, message, lastAssistantMessage, working, retry, rawStatus, permissionCount, displayResponse } =
      input

    const copied = ref(false)
    const feedback = ref<"up" | "down" | null>(null)

    const handleCopy = async () => {
      const content = displayResponse.value ?? ""
      if (!content) return
      await navigator.clipboard.writeText(content)
      copied.value = true
      setTimeout(() => { copied.value = false }, 2000)
    }

    const rootRef = ref<HTMLDivElement | undefined>()
    const stickyRef = ref<HTMLDivElement | undefined>()

    const setRootRef = (el: HTMLDivElement | undefined) => { rootRef.value = el }
    const setStickyRef = (el: HTMLDivElement | undefined) => { stickyRef.value = el }

    const updateStickyHeight = (height: number) => {
      const root = rootRef.value
      if (!root) return
      root.style.setProperty("--session-turn-sticky-height", `${Math.ceil(height)}px`)
    }

    function duration() {
      const msg = message.value
      if (!msg) return ""
      try {
        const completed = lastAssistantMessage.value?.time.completed
        const from = DateTime.fromMillis(msg.time.created)
        const to = completed ? DateTime.fromMillis(completed) : DateTime.now()
        const interval = Interval.fromDateTimes(from, to)
        const unit: DurationUnit[] = interval.length("seconds") > 60 ? ["minutes", "seconds"] : ["seconds"]
        const locale = i18n.locale ?? "en"
        const human = interval.toDuration(unit).normalize().reconfigure({ locale }).toHuman({
          notation: "compact",
          unitDisplay: "narrow",
          compactDisplay: "short",
          showZeros: false,
        })
        if (!human) return ""
        return locale.startsWith("zh") ? human.replaceAll("、", "") : human
      } catch {
        return ""
      }
    }

    const autoScroll = useAutoScroll({
      working,
      onUserInteracted: props.onUserInteracted,
    })

    // stickyRef resize observer
    let resizeObserver: ResizeObserver | undefined
    watch(() => stickyRef.value, (el) => {
      if (resizeObserver) {
        resizeObserver.disconnect()
        resizeObserver = undefined
      }
      if (!el) return
      const observer = new ResizeObserver((entries) => {
        for (const entry of entries) {
          updateStickyHeight(entry.contentRect.height)
        }
      })
      observer.observe(el)
      resizeObserver = observer
    }, { immediate: true })

    const store = reactive<TurnTypes.LocalStore>({
      retrySeconds: 0,
      diffsOpen: [] as string[],
      diffLimit: diffInit,
      status: rawStatus.value,
      duration: duration(),
    })

    const setStore = <K extends keyof TurnTypes.LocalStore>(key: K, value: TurnTypes.LocalStore[K]) => {
      store[key] = value
    }

    // reset diffs on message change
    watch(() => message.value?.id, () => {
      store.diffsOpen = []
      store.diffLimit = diffInit
    })

    // retry countdown
    let retryTimer: ReturnType<typeof setInterval> | undefined
    watch(() => retry.value, (r) => {
      if (retryTimer) {
        clearInterval(retryTimer)
        retryTimer = undefined
      }
      if (!r) {
        store.retrySeconds = 0
        return
      }
      const updateSeconds = () => {
        const next = r.next
        if (next) store.retrySeconds = Math.max(0, Math.round((next - Date.now()) / 1000))
      }
      updateSeconds()
      retryTimer = setInterval(updateSeconds, 1000)
    })

    // duration update
    let durationTimer: ReturnType<typeof setInterval> | undefined
    const refreshDuration = () => { store.duration = duration() }
    watch(
      () => [working.value, message.value?.id, message.value?.time.created, lastAssistantMessage.value?.time?.completed] as const,
      ([isWorking]) => {
        if (durationTimer) {
          clearInterval(durationTimer)
          durationTimer = undefined
        }
        refreshDuration()
        if (!isWorking) return
        durationTimer = setInterval(refreshDuration, 1000)
      },
      { immediate: true },
    )

    // permissionCount → force scroll
    watch(permissionCount, (count, prev) => {
      if (!count) return
      if (prev !== undefined && count <= prev) return
      autoScroll.forceScrollToBottom()
    })

    // status debounce
    let lastStatusChange = Date.now()
    let statusTimeout: ReturnType<typeof setTimeout> | undefined

    watch(() => rawStatus.value, (newStatus) => {
      if (newStatus === store.status || !newStatus) return
      const timeSinceLastChange = Date.now() - lastStatusChange
      if (timeSinceLastChange >= 2500) {
        store.status = newStatus
        lastStatusChange = Date.now()
        if (statusTimeout) {
          clearTimeout(statusTimeout)
          statusTimeout = undefined
        }
      } else {
        if (statusTimeout) clearTimeout(statusTimeout)
        statusTimeout = setTimeout(() => {
          store.status = rawStatus.value
          lastStatusChange = Date.now()
          statusTimeout = undefined
        }, 2500 - timeSinceLastChange)
      }
    })

    onUnmounted(() => {
      if (statusTimeout) clearTimeout(statusTimeout)
      if (resizeObserver) { resizeObserver.disconnect(); resizeObserver = undefined }
      if (retryTimer) { clearInterval(retryTimer); retryTimer = undefined }
      if (durationTimer) { clearInterval(durationTimer); durationTimer = undefined }
    })

    return {
      copied,
      feedback,
      setFeedback: (v: "up" | "down" | null) => { feedback.value = v },
      handleCopy,
      rootRef,
      stickyRef,
      setRootRef,
      setStickyRef,
      store,
      setStore,
      autoScroll,
    }
  }
}

/** diff 列表「加载更多」步长 */
export const DIFF_BATCH = 20