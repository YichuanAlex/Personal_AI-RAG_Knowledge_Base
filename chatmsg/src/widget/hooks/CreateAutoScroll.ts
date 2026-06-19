import { onScopeDispose, ref, watch } from "vue"
import { ProgrammaticScrollMark } from "../../shared/scroll/ProgrammaticScrollMark"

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
    let resizeObserver: ResizeObserver | undefined
    let mutationObserver: MutationObserver | undefined
    let wheelCleanup: (() => void) | undefined

    const userScrolled = ref(false)
    const threshold = options.bottomThreshold ?? 10
    const overflowAnchor = options.overflowAnchor ?? "dynamic"
    let lastKnownScrollTop = 0
    let lastLayoutScrollHeight = 0
    let lastLayoutClientHeight = 0
    let lastFollowScrollHeight = 0
    const userScrollMinDelta = 3

    const active = () => options.working() || settling

    const distanceFromBottom = (el: HTMLElement) => el.scrollHeight - el.clientHeight - el.scrollTop

    const canScroll = (el: HTMLElement) => el.scrollHeight - el.clientHeight > 1

    /** 事件目标到主滚动区之间，是否存在仍可向上滚动的 overflow 容器 */
    const overflowScrollCanMoveUp = (target: Element | undefined, root: HTMLElement) => {
      let node = target instanceof HTMLElement ? target : null
      while (node && node !== root) {
        if (node.scrollHeight > node.clientHeight + 1) {
          const oy = getComputedStyle(node).overflowY
          if (oy === "auto" || oy === "scroll" || oy === "overlay") {
            if (node.scrollTop > 0) return true
          }
        }
        node = node.parentElement
      }
      return false
    }

    const scrollToBottomNow = () => {
      const el = scroll
      if (!el) return
      const scrollHeight = el.scrollHeight
      if (
        scrollHeight <= lastFollowScrollHeight
        && ProgrammaticScrollMark.isAtBottom(el, threshold)
      ) {
        return
      }
      ProgrammaticScrollMark.scrollToBottom(el, 2)
      lastFollowScrollHeight = scrollHeight
      lastKnownScrollTop = el.scrollTop
      lastLayoutScrollHeight = scrollHeight
      lastLayoutClientHeight = el.clientHeight
    }

    const followIfNeeded = () => {
      if (userScrolled.value) return
      if (!active()) return
      scrollToBottomNow()
    }

    const scrollToBottom = (force: boolean) => {
      if (!force && !active()) return
      const el = scroll
      if (!el) return
      if (!force && userScrolled.value) return
      if (force && userScrolled.value) userScrolled.value = false
      scrollToBottomNow()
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

    /** 嵌套 [data-scrollable] 是否仍能在滚轮方向上消费手势（避免过程视口/表格内滚动误暂停主区贴底） */
    const nestedScrollConsumesWheel = (target: Element | undefined, root: HTMLElement, deltaY: number) => {
      const nested = target?.closest("[data-scrollable]")
      if (!nested || nested === root || !(nested instanceof HTMLElement)) return false
      const max = nested.scrollHeight - nested.clientHeight
      if (max <= 1) return false
      if (deltaY < 0) return nested.scrollTop > 0
      return max - nested.scrollTop > 1
    }

    const handleWheel = (e: WheelEvent) => {
      const el = scroll
      const target = e.target instanceof Element ? e.target : undefined
      if (el && nestedScrollConsumesWheel(target, el, e.deltaY)) return
      if (e.deltaY >= 0) return
      if (el && overflowScrollCanMoveUp(target, el)) return
      stop()
    }

    const handleScroll = () => {
      const el = scroll
      if (!el) return
      const currentTop = el.scrollTop
      const delta = currentTop - lastKnownScrollTop
      const scrollHeight = el.scrollHeight
      const clientHeight = el.clientHeight
      const layoutOnly =
        scrollHeight === lastLayoutScrollHeight && clientHeight !== lastLayoutClientHeight
      lastKnownScrollTop = currentTop
      lastLayoutScrollHeight = scrollHeight
      lastLayoutClientHeight = clientHeight
      if (!canScroll(el)) {
        if (userScrolled.value) userScrolled.value = false
        return
      }
      if (ProgrammaticScrollMark.isMarked(el, { threshold })) {
        return
      }
      // 待办 dock / 输入区高度变化会改变 clientHeight，不应误判为「回到底部」或触发 pause
      if (layoutOnly) {
        return
      }
      const atBottom = distanceFromBottom(el) < threshold
      if (atBottom) {
        if (userScrolled.value && delta > userScrollMinDelta) {
          userScrolled.value = false
        }
        return
      }
      if (delta < -userScrollMinDelta) {
        stop()
        return
      }
      if (delta > userScrollMinDelta) {
        return
      }
      if (Math.abs(delta) >= userScrollMinDelta) {
        stop()
      }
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
      // dynamic：贴底跟随时交给浏览器锚定；用户上滚后关闭，避免上方插入内容时跳动
      el.style.overflowAnchor = userScrolled.value ? "none" : "auto"
    }

    let contentScrollRaf: number | undefined

    const setupContentObservers = () => {
      resizeObserver?.disconnect()
      mutationObserver?.disconnect()
      if (contentScrollRaf !== undefined) {
        cancelAnimationFrame(contentScrollRaf)
        contentScrollRaf = undefined
      }
      if (!content) return
      const onContentChange = () => {
        const el = scroll
        if (el && !canScroll(el)) {
          if (userScrolled.value) userScrolled.value = false
          lastFollowScrollHeight = 0
          return
        }
        if (!active()) return
        if (userScrolled.value) return
        if (el && ProgrammaticScrollMark.isAtBottom(el, threshold)) {
          lastFollowScrollHeight = el.scrollHeight
          return
        }
        scrollToBottomNow()
      }
      const scheduleContentScroll = () => {
        if (contentScrollRaf !== undefined) return
        contentScrollRaf = requestAnimationFrame(() => {
          contentScrollRaf = undefined
          onContentChange()
        })
      }
      resizeObserver = new ResizeObserver(scheduleContentScroll)
      resizeObserver.observe(content)
      if (typeof MutationObserver !== "undefined") {
        mutationObserver = new MutationObserver(scheduleContentScroll)
        mutationObserver.observe(content, { childList: true, subtree: true, characterData: true })
      }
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
    watch(userScrolled, (scrolled) => {
      const el = scroll
      if (!el) return
      if (scrolled) lastFollowScrollHeight = 0
      updateOverflowAnchor(el)
    })

    onScopeDispose(() => {
      if (settleTimer) clearTimeout(settleTimer)
      if (contentScrollRaf !== undefined) cancelAnimationFrame(contentScrollRaf)
      resizeObserver?.disconnect()
      mutationObserver?.disconnect()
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
        lastKnownScrollTop = el.scrollTop
        lastLayoutScrollHeight = el.scrollHeight
        lastLayoutClientHeight = el.clientHeight
        updateOverflowAnchor(el)
        el.addEventListener("wheel", handleWheel, { passive: true })
        wheelCleanup = () => el.removeEventListener("wheel", handleWheel)
      },
      contentRef(el: HTMLDivElement | undefined) {
        content = el
        setupContentObservers()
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
      followIfNeeded,
      userScrolled: () => userScrolled.value,
    }
  },
}
