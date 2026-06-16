import { TABLE_STREAM_FORCE_FOLLOW } from "../core/markdown-types"
import { ProgrammaticScrollMark } from "../../shared/scroll/ProgrammaticScrollMark"

const TABLE_PROGRAMMATIC_SCROLL_WINDOW_MS = 800
const OUTER_PIN_BOTTOM_THRESHOLD = 80

export type TableScrollState = {
  lastRowCount: number
  lastColCount: number
  lastScrollHeight: number
  userScrolled: boolean
}

export function tableStreamContentChanged(
  state: TableScrollState,
  currentRowCount: number,
  currentScrollHeight: number,
): boolean {
  return (
    currentRowCount > state.lastRowCount
    || currentScrollHeight > state.lastScrollHeight + 1
  )
}

export function tableStreamShouldFollow(
  state: TableScrollState,
  scrollContainerNearBottom: boolean,
  forceFollow = TABLE_STREAM_FORCE_FOLLOW,
): boolean {
  return forceFollow || !state.userScrolled || scrollContainerNearBottom
}

/**
 * 流式 Markdown 下表格 MutationObserver 与纵向自动跟随
 *
 * 为新插入 table 包临时横向滚动壳；在 body 增行或高度增长时视情况滚到底部。
 */
export class TableStream {
  private static distanceFromBottom(el: HTMLElement): number {
    return el.scrollHeight - el.clientHeight - el.scrollTop
  }

  private static isNearBottom(el: HTMLElement, threshold = 50): boolean {
    return TableStream.distanceFromBottom(el) < threshold
  }

  /** 表格内滚到底时，若主会话区已在底部附近则同步贴底 */
  private static pinOuterScrollIfFollowing(scrollContainer: HTMLElement): void {
    ProgrammaticScrollMark.pinParentIfNearBottom(scrollContainer, OUTER_PIN_BOTTOM_THRESHOLD)
  }

  private static scrollFollowingContainer(scrollContainer: HTMLElement): void {
    const run = () => {
      const canScrollInner = scrollContainer.scrollHeight > scrollContainer.clientHeight + 1
      if (canScrollInner) {
        ProgrammaticScrollMark.scrollToBottom(scrollContainer)
      }
      TableStream.pinOuterScrollIfFollowing(scrollContainer)
    }
    requestAnimationFrame(() => {
      run()
      requestAnimationFrame(run)
    })
  }

  /**
   * 行数或内容高度变化时更新滚动位置与用户是否手动离开底部
   */
  static checkAndAutoScroll(
    scrollContainer: HTMLElement,
    table: HTMLTableElement,
    tableScrollState: Map<HTMLElement, TableScrollState>,
    registerCleanup: (fn: () => void) => void,
  ): void {
    const rows = table.querySelectorAll("tr")
    const currentRowCount = rows.length
    const currentScrollHeight = scrollContainer.scrollHeight

    const prevState = tableScrollState.get(scrollContainer)
    const state: TableScrollState = prevState ?? {
      lastRowCount: 0,
      lastColCount: 0,
      lastScrollHeight: 0,
      userScrolled: false,
    }

    const contentChanged = tableStreamContentChanged(state, currentRowCount, currentScrollHeight)
    const shouldFollow = tableStreamShouldFollow(state, TableStream.isNearBottom(scrollContainer))

    if (contentChanged && shouldFollow) {
      TableStream.scrollFollowingContainer(scrollContainer)
    }

    tableScrollState.set(scrollContainer, {
      lastRowCount: currentRowCount,
      lastColCount: state.lastColCount,
      lastScrollHeight: currentScrollHeight,
      userScrolled: state.userScrolled,
    })

    if (!prevState && !scrollContainer.hasAttribute("data-scroll-handler-attached")) {
      const handleScroll = () => {
        const currentState = tableScrollState.get(scrollContainer)
        if (!currentState) return

        if (
          ProgrammaticScrollMark.isMarked(scrollContainer, {
            windowMs: TABLE_PROGRAMMATIC_SCROLL_WINDOW_MS,
            threshold: 50,
          })
        ) {
          currentState.userScrolled = false
          TableStream.pinOuterScrollIfFollowing(scrollContainer)
          return
        }

        if (!TableStream.isNearBottom(scrollContainer)) {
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

  private static scheduleCheck(
    scrollContainer: HTMLElement,
    tableScrollState: Map<HTMLElement, TableScrollState>,
    registerCleanup: (fn: () => void) => void,
  ): void {
    const table = scrollContainer.querySelector("table")
    if (!(table instanceof HTMLTableElement)) return
    requestAnimationFrame(() => {
      TableStream.checkAndAutoScroll(scrollContainer, table, tableScrollState, registerCleanup)
    })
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
      const scrollContainers = new Set<HTMLElement>()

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
              tempContainer.style.maxWidth = "100%"
              parent.replaceChild(tempContainer, node)
              tempContainer.appendChild(node)
            }
          }
        }

        const target = mutation.target
        if (target instanceof HTMLElement) {
          const scrollContainer = target.closest(
            '[data-slot="markdown-table-body"], [data-slot="markdown-table-scroll"], [data-slot="markdown-table-scroll-temp"]',
          )
          if (scrollContainer instanceof HTMLElement) {
            scrollContainers.add(scrollContainer)
          }
        }
      }

      for (const scrollContainer of scrollContainers) {
        TableStream.scheduleCheck(scrollContainer, tableScrollState, registerCleanup)
      }
    })

    observer.observe(container, {
      childList: true,
      subtree: true,
      characterData: true,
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
    requestAnimationFrame(() => {
      for (const scrollContainer of scrollContainers) {
        if (scrollContainer instanceof HTMLElement) {
          TableStream.scheduleCheck(scrollContainer, tableScrollState, registerCleanup)
        }
      }
    })
  }
}
