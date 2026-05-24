/** 滚动手势：在嵌套可滚动区域触底/触顶时将手势标记到主滚动容器，用于区分“用户滚动” */
export class ScrollGestureHandler {
  private touchGesture: number | undefined

  /** 滚轮：若事件发生在子 [data-scrollable] 且已触顶/触底，则 markGesture(root) */
  handleWheel(e: WheelEvent & { currentTarget: HTMLDivElement }, markGesture: (target: EventTarget) => void): void {
    const root = e.currentTarget
    const target = e.target instanceof Element ? e.target : undefined
    const nested = target?.closest("[data-scrollable]")
    if (!nested || nested === root) { markGesture(root); return }
    if (!(nested instanceof HTMLElement)) { markGesture(root); return }
    const max = nested.scrollHeight - nested.clientHeight
    if (max <= 1) { markGesture(root); return }
    const delta = e.deltaMode === 1 ? e.deltaY * 40 : e.deltaMode === 2 ? e.deltaY * root.clientHeight : e.deltaY
    if (!delta) return
    if (delta < 0) { if (nested.scrollTop + delta <= 0) markGesture(root); return }
    const remaining = max - nested.scrollTop
    if (delta > remaining) markGesture(root)
  }

  /** 记录触摸起始 Y 用于 handleTouchMove 计算 delta */
  handleTouchStart(e: TouchEvent): void {
    this.touchGesture = e.touches[0]?.clientY
  }

  /** 触摸移动：子 [data-scrollable] 触顶/触底时 markGesture(root) */
  handleTouchMove(e: TouchEvent & { currentTarget: HTMLDivElement }, markGesture: (target: EventTarget) => void): void {
    const next = e.touches[0]?.clientY
    const prev = this.touchGesture
    this.touchGesture = next
    if (next === undefined || prev === undefined) return
    const delta = prev - next
    if (!delta) return
    const root = e.currentTarget
    const target = e.target instanceof Element ? e.target : undefined
    const nested = target?.closest("[data-scrollable]")
    if (!nested || nested === root) { markGesture(root); return }
    if (!(nested instanceof HTMLElement)) { markGesture(root); return }
    const max = nested.scrollHeight - nested.clientHeight
    if (max <= 1) { markGesture(root); return }
    if (delta < 0) { if (nested.scrollTop + delta <= 0) markGesture(root); return }
    const remaining = max - nested.scrollTop
    if (delta > remaining) markGesture(root)
  }

  /** 触摸结束清空 touchGesture */
  handleTouchEnd(): void {
    this.touchGesture = undefined
  }
}
