type ScrollMark = {
  top: number
  scrollHeight: number
  time: number
}

const marks = new WeakMap<HTMLElement, ScrollMark>()

const canScroll = (el: HTMLElement) => el.scrollHeight - el.clientHeight > 1

export const maxScrollTop = (el: HTMLElement): number =>
  Math.max(0, el.scrollHeight - el.clientHeight)

const distanceFromBottom = (el: HTMLElement) => maxScrollTop(el) - el.scrollTop

/**
 * 标记「程序化滚动」，避免后续 scroll 事件被误判为用户手动滚动。
 */
export const ProgrammaticScrollMark = {
  maxScrollTop,

  isAtBottom(el: HTMLElement, threshold = 2): boolean {
    if (!canScroll(el)) return true
    return distanceFromBottom(el) <= threshold
  },

  mark(el: HTMLElement): void {
    marks.set(el, {
      top: maxScrollTop(el),
      scrollHeight: el.scrollHeight,
      time: Date.now(),
    })
  },

  isMarked(el: HTMLElement, options?: { windowMs?: number; threshold?: number }): boolean {
    const mark = marks.get(el)
    if (!mark) return false
    const windowMs = options?.windowMs ?? 500
    const threshold = options?.threshold ?? 10
    if (Date.now() - mark.time > windowMs) {
      marks.delete(el)
      return false
    }
    if (Math.abs(el.scrollTop - mark.top) < 2) return true
    if (el.scrollHeight > mark.scrollHeight && el.scrollTop >= mark.top - threshold) return true
    return false
  },

  /** 已在底部时不重复赋值 scrollTop，避免流式期间多余 scroll 事件引发抖动 */
  scrollToBottom(el: HTMLElement, threshold = 2): void {
    const max = maxScrollTop(el)
    ProgrammaticScrollMark.mark(el)
    if (Math.abs(el.scrollTop - max) <= threshold) return
    el.scrollTop = max
  },

  /** 沿祖先链同步贴底：每个已在底部附近的可滚动容器都滚到底 */
  pinParentIfNearBottom(el: HTMLElement, bottomThreshold = 50): void {
    let node = el.parentElement
    while (node) {
      if (node instanceof HTMLElement && canScroll(node) && distanceFromBottom(node) <= bottomThreshold) {
        ProgrammaticScrollMark.scrollToBottom(node)
      }
      node = node.parentElement
    }
  },
}
