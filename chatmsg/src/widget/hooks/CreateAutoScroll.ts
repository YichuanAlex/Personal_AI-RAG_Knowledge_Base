import { onScopeDispose, ref, watch } from "vue"

export interface AutoScrollOptions {
  working: () => boolean
  onUserInteracted?: () => void
  overflowAnchor?: "none" | "auto" | "dynamic"
  bottomThreshold?: number
}

/**
 * 列表/流式内容底部跟随滚动
 *
 * 在「工作中」自动贴底，用户上滚后暂停；提供 scrollRef、contentRef 与事件处理入口。
 */
export const CreateAutoScroll = {
  /**
   * 创建自动滚动控制器（须在 Vue effectScope 上下文中调用）
   *
   * @param options.working - 为 true 时尝试保持贴底（如流式生成中）
   * @param options.onUserInteracted - 用户主动离开底部时回调
   */
  create(options: AutoScrollOptions) {
    let scroll: HTMLDivElement | undefined
    let content: HTMLDivElement | undefined
    let settling = false
    let settleTimer: ReturnType<typeof setTimeout> | undefined
    let autoTimer: ReturnType<typeof setTimeout> | undefined
    let resizeObserver: ResizeObserver | undefined
    let wheelCleanup: (() => void) | undefined
    let auto: { top: number; time: number } | undefined

    const userScrolled = ref(false)
    const threshold = options.bottomThreshold ?? 10
    const overflowAnchor = options.overflowAnchor ?? "dynamic"

    const active = () => options.working() || settling

    const distanceFromBottom = (el: HTMLElement) => el.scrollHeight - el.clientHeight - el.scrollTop

    const canScroll = (el: HTMLElement) => el.scrollHeight - el.clientHeight > 1

    // Browsers can dispatch scroll events asynchronously. If new content arrives
    // between us calling `scrollTo()` and the subsequent `scroll` event firing,
    // the handler can see a non-zero `distanceFromBottom` and incorrectly assume
    // the user scrolled.
    const markAuto = (el: HTMLElement) => {
      auto = {
        top: Math.max(0, el.scrollHeight - el.clientHeight),
        time: Date.now(),
      }
      if (autoTimer) clearTimeout(autoTimer)
      autoTimer = setTimeout(() => {
        auto = undefined
        autoTimer = undefined
      }, 250)
    }

    const isAuto = (el: HTMLElement) => {
      const a = auto
      if (!a) return false
      if (Date.now() - a.time > 250) {
        auto = undefined
        return false
      }
      return Math.abs(el.scrollTop - a.top) < 2
    }

    const scrollToBottomNow = (behavior: ScrollBehavior) => {
      const el = scroll
      if (!el) return
      markAuto(el)
      if (behavior === "smooth") {
        el.scrollTo({ top: el.scrollHeight, behavior })
        return
      }
      // `scrollTop` assignment bypasses any CSS `scroll-behavior: smooth`.
      el.scrollTop = el.scrollHeight
    }

    const scrollToBottom = (force: boolean) => {
      if (!force && !active()) return
      const el = scroll
      if (!el) return
      if (!force && userScrolled.value) return
      if (force && userScrolled.value) userScrolled.value = false
      const distance = distanceFromBottom(el)
      if (distance < 2) return
      // For auto-following content we prefer immediate updates to avoid
      // visible "catch up" animations while content is still settling.
      scrollToBottomNow("auto")
    }

    const stop = () => {
      const el = scroll
      if (!el) return
      if (!canScroll(el)) {
        if (userScrolled.value) userScrolled.value = false
        return
      }
      if (userScrolled.value) return
      userScrolled.value = true
      options.onUserInteracted?.()
    }

    const handleWheel = (e: WheelEvent) => {
      if (e.deltaY >= 0) return
      // If the user is scrolling within a nested scrollable region (tool output,
      // code block, etc), don't treat it as leaving the "follow bottom" mode.
      // Those regions opt in via `data-scrollable`.
      const el = scroll
      const target = e.target instanceof Element ? e.target : undefined
      const nested = target?.closest("[data-scrollable]")
      if (el && nested && nested !== el) return
      stop()
    }

    const handleScroll = () => {
      const el = scroll
      if (!el) return
      if (!canScroll(el)) {
        if (userScrolled.value) userScrolled.value = false
        return
      }
      if (distanceFromBottom(el) < threshold) {
        if (userScrolled.value) userScrolled.value = false
        return
      }
      // Ignore scroll events triggered by our own scrollToBottom calls.
      if (!userScrolled.value && isAuto(el)) {
        scrollToBottom(false)
        return
      }
      stop()
    }

    const handleInteraction = () => {
      if (!active()) return
      const el = scroll
      // 与 handleScroll 一致：已在底部时的点击/轻触不应视为「离开贴底」，否则会错误点亮「回到底部」按钮。
      if (el && canScroll(el) && distanceFromBottom(el) < threshold) {
        if (userScrolled.value) userScrolled.value = false
        return
      }
      stop()
    }

    const updateOverflowAnchor = (el: HTMLElement) => {
      if (overflowAnchor === "none") {
        el.style.overflowAnchor = "none"
        return
      }
      if (overflowAnchor === "auto") {
        el.style.overflowAnchor = "auto"
        return
      }
      // "dynamic" mode
      el.style.overflowAnchor = userScrolled.value ? "auto" : "none"
    }

    const setupResizeObserver = () => {
      if (resizeObserver) resizeObserver.disconnect()
      if (!content) return
      resizeObserver = new ResizeObserver(() => {
        const el = scroll
        if (el && !canScroll(el)) {
          if (userScrolled.value) userScrolled.value = false
          return
        }
        if (!active()) return
        if (userScrolled.value) return
        // ResizeObserver fires after layout, before paint.
        // Keep the bottom locked in the same frame to avoid visible
        // "jump up then catch up" artifacts while streaming content.
        scrollToBottom(false)
      })
      resizeObserver.observe(content)
    }

    // Watch working() to manage settling period
    watch(options.working, (working) => {
      settling = false
      if (settleTimer) clearTimeout(settleTimer)
      settleTimer = undefined
      if (working) {
        if (!userScrolled.value) scrollToBottom(true)
        return
      }
      settling = true
      settleTimer = setTimeout(() => {
        settling = false
      }, 300)
    })

    // Watch userScrolled to update overflow-anchor on scrollRef
    watch(userScrolled, () => {
      const el = scroll
      if (!el) return
      updateOverflowAnchor(el)
    })

    onScopeDispose(() => {
      if (settleTimer) clearTimeout(settleTimer)
      if (autoTimer) clearTimeout(autoTimer)
      if (resizeObserver) resizeObserver.disconnect()
      if (wheelCleanup) wheelCleanup()
    })

    return {
      scrollRef(el: HTMLDivElement | undefined) {
        if (wheelCleanup) {
          wheelCleanup()
          wheelCleanup = undefined
        }
        scroll = el
        if (!el) return
        updateOverflowAnchor(el)
        el.addEventListener("wheel", handleWheel, { passive: true })
        wheelCleanup = () => el.removeEventListener("wheel", handleWheel)
      },
      contentRef(el: HTMLDivElement | undefined) {
        content = el
        setupResizeObserver()
      },
      handleScroll,
      handleInteraction,
      pause: stop,
      resume() {
        if (userScrolled.value) userScrolled.value = false
        scrollToBottom(true)
      },
      scrollToBottom: () => scrollToBottom(false),
      forceScrollToBottom: () => scrollToBottom(true),
      userScrolled: () => userScrolled.value,
    }
  },
}