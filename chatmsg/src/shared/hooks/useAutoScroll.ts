import { ref, watch, onUnmounted, unref, type Ref, type ComputedRef } from "vue"
import { ProgrammaticScrollMark } from "../scroll/ProgrammaticScrollMark"

/**
 * 自动滚动 composable（Vue 版）
 *
 * 当 working 为 true 时自动跟随滚动到底部；
 * 用户手动滚动时暂停跟随，直到再次滚动到底部。
 */
export function useAutoScroll(input: {
  working: ComputedRef<boolean> | Ref<boolean>
  onUserInteracted?: () => void
  overflowAnchor?: "auto" | "none"
}) {
  const scrollContainer = ref<HTMLDivElement | undefined>()
  const contentContainer = ref<HTMLDivElement | undefined>()
  const isUserScrolling = ref(false)
  let resizeObserver: ResizeObserver | undefined

  function scrollRef(el: HTMLDivElement | undefined) {
    scrollContainer.value = el
  }

  function contentRef(el: HTMLDivElement | undefined) {
    contentContainer.value = el
    if (resizeObserver) {
      resizeObserver.disconnect()
      resizeObserver = undefined
    }
    if (!el) return
    resizeObserver = new ResizeObserver(() => {
      if (!unref(input.working)) return
      scrollToBottomIfAuto()
    })
    resizeObserver.observe(el)
  }

  function handleScroll() {
    const el = scrollContainer.value
    if (!el) return
    const atBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 50
    isUserScrolling.value = !atBottom
  }

  function handleInteraction() {
    input.onUserInteracted?.()
  }

  function forceScrollToBottom() {
    const el = scrollContainer.value
    if (!el) return
    ProgrammaticScrollMark.scrollToBottom(el)
    ProgrammaticScrollMark.pinParentIfNearBottom(el, 96)
    isUserScrolling.value = false
  }

  function scrollToBottomIfAuto() {
    if (isUserScrolling.value) return
    forceScrollToBottom()
  }

  watch(input.working, (isWorking) => {
    if (!isWorking) {
      scrollToBottomIfAuto()
    }
  })

  let autoScrollTimer: ReturnType<typeof setInterval> | undefined
  watch(input.working, (isWorking) => {
    if (autoScrollTimer) clearInterval(autoScrollTimer)
    if (isWorking) {
      autoScrollTimer = setInterval(scrollToBottomIfAuto, 100)
    }
  })

  onUnmounted(() => {
    if (autoScrollTimer) clearInterval(autoScrollTimer)
    resizeObserver?.disconnect()
  })

  return {
    scrollRef,
    contentRef,
    handleScroll,
    handleInteraction,
    forceScrollToBottom,
    scrollToBottomIfAuto,
    isUserScrolling,
  }
}

