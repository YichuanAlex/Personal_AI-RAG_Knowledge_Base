/** 轮次回填依赖：滚动容器、turnStart 的读/写 */
export interface TurnBackfillDeps {
  scroller: () => HTMLDivElement | undefined
  storeTurnStart: () => number
  setStoreTurnStart: (start: number) => void
}

/** 首屏轮次回填：逐步将 turnStart 前移以加载更早的消息，保持滚动位置不跳动 */
export class TurnBackfill {
  private handle: number | undefined
  private idle = false
  /** 首屏初始展示的轮次数 */
  readonly turnInit = 20
  /** 每次回填追加的轮次数 */
  readonly turnBatch = 20

  /** 取消当前待执行的回填 */
  cancel(): void {
    const handle = this.handle
    if (handle === undefined) return
    this.handle = undefined

    if (this.idle && window.cancelIdleCallback) {
      window.cancelIdleCallback(handle)
      return
    }

    clearTimeout(handle)
  }

  /** 在空闲时或 setTimeout 调度一次回填 */
  schedule(deps: TurnBackfillDeps): void {
    if (this.handle !== undefined) return
    if (deps.storeTurnStart() <= 0) return

    if (window.requestIdleCallback) {
      this.idle = true
      this.handle = window.requestIdleCallback(() => {
        this.handle = undefined
        this.backfill(deps)
      })
      return
    }

    this.idle = false
    this.handle = window.setTimeout(() => {
      this.handle = undefined
      this.backfill(deps)
    }, 0)
  }

  /** 执行一轮回填：将 turnStart 前移 turnBatch，保持 scrollTop 视觉不变 */
  backfill(deps: TurnBackfillDeps): void {
    const start = deps.storeTurnStart()
    if (start <= 0) return

    const next = start - this.turnBatch
    const nextStart = next > 0 ? next : 0

    const el = deps.scroller()
    if (!el) {
      deps.setStoreTurnStart(nextStart)
      this.schedule(deps)
      return
    }

    const beforeTop = el.scrollTop
    const beforeHeight = el.scrollHeight

    deps.setStoreTurnStart(nextStart)

    requestAnimationFrame(() => {
      const delta = el.scrollHeight - beforeHeight
      if (!delta) return
      el.scrollTop = beforeTop + delta
    })

    this.schedule(deps)
  }
}
