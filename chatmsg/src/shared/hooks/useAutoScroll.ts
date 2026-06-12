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
  let lastKnownScrollTop = 0
  const atBottomThreshold = 50
  const userScrollMinDelta = 3

  function scrollRef(el: HTMLDivElement | undefined) {
    scrollContainer.value = el
    lastKnownScrollTop = el?.scrollTop ?? 0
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
    const currentTop = el.scrollTop
    const delta = Math.abs(currentTop - lastKnownScrollTop)
    lastKnownScrollTop = currentTop

    const atBottom = el.scrollHeight - currentTop - el.clientHeight < atBottomThreshold
    if (atBottom) {
      isUserScrolling.value = false
      return
    }

    if (ProgrammaticScrollMark.isMarked(el, { threshold: atBottomThreshold })) {
      return
    }

    if (delta < userScrollMinDelta) {
      return
    }

    isUserScrolling.value = true
  }

  function handleInteraction() {
    input.onUserInteracted?.()
  }

  function forceScrollToBottom() {
    const el = scrollContainer.value
    if (!el) return
    // 聊天布局下 turn 容器为 overflow-visible，不应通过 pinParent 抢占会话主滚动
    if (el.scrollHeight - el.clientHeight <= 1) return
    ProgrammaticScrollMark.scrollToBottom(el)
    lastKnownScrollTop = el.scrollTop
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

