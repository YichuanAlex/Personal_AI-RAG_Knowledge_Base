/** 滚动控制器依赖：scroller 容器、autoScroll、visibleUserMessages、store 的 messageId/turnStart 及回填调度 */
export interface ScrollControllerDeps {
  scroller: () => HTMLDivElement | undefined
  autoScroll: {
    forceScrollToBottom: () => void
    pause: () => void
    handleScroll: () => void
    handleInteraction: () => void
    userScrolled: () => boolean
  }
  visibleUserMessages: () => Array<{ id: string }>
  setStoreMessageId: (id: string | undefined) => void
  storeMessageId: () => string | undefined
  storeTurnStart: () => number
  setStoreTurnStart: (start: number) => void
  scheduleTurnBackfill: () => void
}

/** 负责消息滚动、hash 与 messageId 同步、scrollSpy 的活跃消息 id */
export class ScrollController {
  /** 返回消息对应的 dom id（如 message-xxx） */
  anchor(id: string): string {
    return `message-${id}`
  }

  /** 清除地址栏 hash 中的 message 部分 */
  clearMessageHash(): void {
    if (!window.location.hash) return
    window.history.replaceState(null, "", window.location.href.replace(/#.*$/, ""))
  }

  /** 恢复到底部滚动并清空 messageId 与 hash */
  resumeScroll(deps: ScrollControllerDeps): void {
    deps.setStoreMessageId(undefined)
    deps.autoScroll.forceScrollToBottom()
    this.clearMessageHash()
  }

  /** 将地址栏 hash 设为指定消息 id */
  updateHash(id: string): void {
    window.history.replaceState(null, "", `#${this.anchor(id)}`)
  }

  /** 将滚动容器滚动到使目标元素可见 */
  scrollToElement(deps: ScrollControllerDeps, el: HTMLElement, behavior: ScrollBehavior): boolean {
    const root = deps.scroller()
    if (!root) return false

    const a = el.getBoundingClientRect()
    const b = root.getBoundingClientRect()
    const top = a.top - b.top + root.scrollTop
    root.scrollTo({ top, behavior })
    return true
  }

  /** 滚动到指定消息并更新 store、hash；若在 turnStart 之前则先回填再滚 */
  scrollToMessage(deps: ScrollControllerDeps, message: { id: string }, behavior: ScrollBehavior = "smooth"): void {
    deps.setStoreMessageId(message.id)

    const msgs = deps.visibleUserMessages()
    const index = msgs.findIndex((m) => m.id === message.id)
    if (index !== -1 && index < deps.storeTurnStart()) {
      deps.setStoreTurnStart(index)
      deps.scheduleTurnBackfill()

      requestAnimationFrame(() => {
        const el = document.getElementById(this.anchor(message.id))
        if (!el) {
          requestAnimationFrame(() => {
            const next = document.getElementById(this.anchor(message.id))
            if (!next) return
            this.scrollToElement(deps, next, behavior)
          })
          return
        }
        this.scrollToElement(deps, el, behavior)
      })

      this.updateHash(message.id)
      return
    }

    const el = document.getElementById(this.anchor(message.id))
    if (!el) {
      this.updateHash(message.id)
      requestAnimationFrame(() => {
        const next = document.getElementById(this.anchor(message.id))
        if (!next) return
        if (!this.scrollToElement(deps, next, behavior)) return
      })
      return
    }
    if (this.scrollToElement(deps, el, behavior)) {
      this.updateHash(message.id)
      return
    }

    requestAnimationFrame(() => {
      const next = document.getElementById(this.anchor(message.id))
      if (!next) return
      if (!this.scrollToElement(deps, next, behavior)) return
    })
    this.updateHash(message.id)
  }

  /** 根据当前 hash 滚动到对应消息或元素，无则滚到底部 */
  applyHash(deps: ScrollControllerDeps, behavior: ScrollBehavior): void {
    const hash = window.location.hash.slice(1)
    if (!hash) {
      deps.autoScroll.forceScrollToBottom()
      return
    }

    const match = hash.match(/^message-(.+)$/)
    if (match) {
      deps.autoScroll.pause()
      const msg = deps.visibleUserMessages().find((m) => m.id === match[1])
      if (msg) {
        this.scrollToMessage(deps, msg, behavior)
        return
      }
      return
    }

    const target = document.getElementById(hash)
    if (target) {
      deps.autoScroll.pause()
      this.scrollToElement(deps, target, behavior)
      return
    }

    deps.autoScroll.forceScrollToBottom()
  }

  /** 从节点向上查找带 data-message-id 的最近祖先（含 ShadowRoot 内） */
  closestMessage(node: Element | null): HTMLElement | null {
    if (!node) return null
    const match = node.closest?.("[data-message-id]") as HTMLElement | null
    if (match) return match
    const root = node.getRootNode?.()
    if (root instanceof ShadowRoot) return this.closestMessage(root.host as Element)
    return null
  }

  /** 根据容器视口中心/顶部区域或 scrollTop+100 处的元素得到当前“活跃”消息 id（用于 scrollSpy） */
  getActiveMessageId(container: HTMLDivElement): string | undefined {
    const rect = container.getBoundingClientRect()
    if (!rect.width || !rect.height) return

    const x = Math.min(window.innerWidth - 1, Math.max(0, rect.left + rect.width / 2))
    const y = Math.min(window.innerHeight - 1, Math.max(0, rect.top + 100))

    const hit = document.elementFromPoint(x, y)
    const host = this.closestMessage(hit)
    const id = host?.dataset.messageId
    if (id) return id

    const cutoff = container.scrollTop + 100
    const nodes = container.querySelectorAll<HTMLElement>("[data-message-id]")
    let last: string | undefined

    for (const node of nodes) {
      const next = node.dataset.messageId
      if (!next) continue
      if (node.offsetTop > cutoff) break
      last = next
    }

    return last
  }
}
