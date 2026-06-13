import { TABLE_STREAM_FORCE_FOLLOW } from "../core/markdown-types"

const TABLE_AUTO_SCROLL_WINDOW_MS = 400

export type TableScrollState = {
  lastRowCount: number
  lastColCount: number
  userScrolled: boolean
}

type TableAutoMark = {
  top: number
  scrollHeight: number
  time: number
}

/**
 * 流式 Markdown 下表格 MutationObserver 与纵向自动跟随
 *
 * 为新插入 table 包临时横向滚动壳；在 body 增行时视情况滚到底部。
 */
export class TableStream {
  private static autoMarks = new WeakMap<HTMLElement, TableAutoMark>()

  private static markAutoScroll(scrollContainer: HTMLElement): void {
    TableStream.autoMarks.set(scrollContainer, {
      top: scrollContainer.scrollTop,
      scrollHeight: scrollContainer.scrollHeight,
      time: Date.now(),
    })
  }

  private static isAutoScroll(scrollContainer: HTMLElement): boolean {
    const mark = TableStream.autoMarks.get(scrollContainer)
    if (!mark) return false
    if (Date.now() - mark.time > TABLE_AUTO_SCROLL_WINDOW_MS) {
      TableStream.autoMarks.delete(scrollContainer)
      return false
    }
    if (Math.abs(scrollContainer.scrollTop - mark.top) < 2) return true
    if (
      scrollContainer.scrollHeight > mark.scrollHeight
      && scrollContainer.scrollTop >= mark.top - 50
    ) {
      return true
    }
    return false
  }

  /** 表格内滚到底时，若主会话区已在底部附近则同步贴底 */
  private static pinOuterScrollIfFollowing(scrollContainer: HTMLElement): void {
    const outer = scrollContainer.closest("[data-session-content-area]")
    if (!(outer instanceof HTMLElement)) return
    const distance = outer.scrollHeight - outer.clientHeight - outer.scrollTop
    if (distance > 50) return
    outer.dispatchEvent(new CustomEvent("mdt-auto-scroll-mark"))
    outer.scrollTop = outer.scrollHeight
  }

  /**
   * 单行数变化时更新滚动位置与用户是否手动离开底部
   */
  static checkAndAutoScroll(
    scrollContainer: HTMLElement,
    table: HTMLTableElement,
    tableScrollState: Map<HTMLElement, TableScrollState>,
    registerCleanup: (fn: () => void) => void,
  ): void {
    const rows = table.querySelectorAll("tr")
    const currentRowCount = rows.length

    const prevState = tableScrollState.get(scrollContainer)
    const state = prevState || { lastRowCount: 0, lastColCount: 0, userScrolled: false }

    const hasNewRows = currentRowCount > state.lastRowCount

    const isNearBottom = scrollContainer.scrollHeight - scrollContainer.scrollTop - scrollContainer.clientHeight < 50

    if (hasNewRows && (TABLE_STREAM_FORCE_FOLLOW || !state.userScrolled || isNearBottom)) {
      requestAnimationFrame(() => {
        TableStream.markAutoScroll(scrollContainer)
        scrollContainer.scrollTop = scrollContainer.scrollHeight
        TableStream.pinOuterScrollIfFollowing(scrollContainer)
      })
    }

    tableScrollState.set(scrollContainer, {
      lastRowCount: currentRowCount,
      lastColCount: state.lastColCount,
      userScrolled: state.userScrolled,
    })

    if (!prevState && !scrollContainer.hasAttribute("data-scroll-handler-attached")) {
      const handleScroll = () => {
        const currentState = tableScrollState.get(scrollContainer)
        if (!currentState) return

        if (TableStream.isAutoScroll(scrollContainer)) {
          currentState.userScrolled = false
          TableStream.pinOuterScrollIfFollowing(scrollContainer)
          return
        }

        const nowNearBottom =
          scrollContainer.scrollHeight - scrollContainer.scrollTop - scrollContainer.clientHeight < 50

        if (!nowNearBottom) {
          currentState.userScrolled = true
        } else {
          currentState.userScrolled = false
        }
      }

      scrollContainer.addEventListener("scroll", handleScroll, { passive: true })
      scrollContainer.setAttribute("data-scroll-handler-attached", "true")

      registerCleanup(() => {
        scrollContainer.removeEventListener("scroll", handleScroll)
        scrollContainer.removeAttribute("data-scroll-handler-attached")
        tableScrollState.delete(scrollContainer)
      })
    }
  }

  /**
   * @param registerCleanup - Solid `onCleanup`
   */
  static attach(
    container: HTMLElement,
    tableScrollState: Map<HTMLElement, TableScrollState>,
    registerCleanup: (fn: () => void) => void,
  ): MutationObserver {
    const observer = new MutationObserver((mutations) => {
      for (const mutation of mutations) {
        for (const node of mutation.addedNodes) {
          if (node instanceof HTMLTableElement) {
            const parent = node.parentElement
            if (
              parent &&
              parent.getAttribute("data-slot") !== "markdown-table-scroll-temp" &&
              parent.getAttribute("data-component") !== "markdown-table" &&
              parent.getAttribute("data-slot") !== "markdown-table-scroll"
            ) {
              node.style.margin = "0"
              const tempContainer = document.createElement("div")
              tempContainer.setAttribute("data-slot", "markdown-table-scroll-temp")
              tempContainer.setAttribute("data-scrollable", "")
              tempContainer.style.overflowX = "auto"
              tempContainer.style.overflowY = "auto"
              tempContainer.style.maxWidth = "100%"
              parent.replaceChild(tempContainer, node)
              tempContainer.appendChild(node)
            }
          }
        }

        if (mutation.type === "childList" && mutation.target instanceof HTMLElement) {
          const scrollContainer = mutation.target.closest(
            '[data-slot="markdown-table-body"], [data-slot="markdown-table-scroll"], [data-slot="markdown-table-scroll-temp"]',
          )
          if (scrollContainer instanceof HTMLElement) {
            const table = scrollContainer.querySelector("table")
            if (table instanceof HTMLTableElement) {
              requestAnimationFrame(() => {
                TableStream.checkAndAutoScroll(scrollContainer, table, tableScrollState, registerCleanup)
              })
            }
          }
        }
      }
    })

    observer.observe(container, {
      childList: true,
      subtree: true,
    })

    return observer
  }

  /**
   * morph 后对全部表格滚动容器跑一次跟随逻辑
   */
  static followAllTableScrollContainers(
    container: HTMLElement,
    tableScrollState: Map<HTMLElement, TableScrollState>,
    registerCleanup: (fn: () => void) => void,
  ): void {
    const scrollContainers = container.querySelectorAll(
      '[data-slot="markdown-table-body"], [data-slot="markdown-table-scroll"], [data-slot="markdown-table-scroll-temp"]',
    )
    for (const scrollContainer of scrollContainers) {
      if (scrollContainer instanceof HTMLElement) {
        const table = scrollContainer.querySelector("table")
        if (table instanceof HTMLTableElement) {
          TableStream.checkAndAutoScroll(scrollContainer, table, tableScrollState, registerCleanup)
        }
      }
    }
  }
}
