import { ref, watch, onUnmounted, type Ref, type ComputedRef } from "vue"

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
  let scrollSpyTimer: number | undefined

  function scrollRef(el: HTMLDivElement | undefined) {
    scrollContainer.value = el
  }

  function contentRef(el: HTMLDivElement | undefined) {
    contentContainer.value = el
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
    el.scrollTop = el.scrollHeight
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

  // working 时定时滚动到底部
  let autoScrollTimer: number | undefined
  watch(input.working, (isWorking) => {
    if (autoScrollTimer) clearInterval(autoScrollTimer)
    if (isWorking) {
      autoScrollTimer = setInterval(scrollToBottomIfAuto, 100) as unknown as number
    }
  })

  onUnmounted(() => {
    if (autoScrollTimer) clearInterval(autoScrollTimer)
    if (scrollSpyTimer) clearTimeout(scrollSpyTimer)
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