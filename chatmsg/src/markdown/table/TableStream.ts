import { TABLE_STREAM_FORCE_FOLLOW } from "../core/markdown-types"
import { ProgrammaticScrollMark } from "../../shared/scroll/ProgrammaticScrollMark"

const TABLE_PROGRAMMATIC_SCROLL_WINDOW_MS = 800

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

/** 主会话滚动容器是否已离开底部（可单独测距，不依赖 DOM 树） */
export function isMainSessionFarFromBottom(
  main: Pick<HTMLElement, "scrollHeight" | "clientHeight" | "scrollTop">,
  threshold = 80,
): boolean {
  if (main.scrollHeight - main.clientHeight <= 1) return false
  return main.scrollHeight - main.clientHeight - main.scrollTop > threshold
}

/** 主会话区已离开底部（用户上滚看历史）时不应再驱动表格内贴底，避免表格在视口内上下抖 */
export function isSessionScrolledAwayFromBottom(
  scrollContainer: HTMLElement,
  threshold = 80,
): boolean {
  const main = scrollContainer.closest("[data-session-content-area]")
  if (!(main instanceof HTMLElement)) return false
  return isMainSessionFarFromBottom(main, threshold)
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

  /** 仅滚动表格自身容器；外层会话/过程视口由各自的 auto-scroll 负责，避免多级贴底互相拉扯闪烁 */
  private static scrollFollowingContainer(scrollContainer: HTMLElement): void {
    requestAnimationFrame(() => {
      const canScrollInner = scrollContainer.scrollHeight > scrollContainer.clientHeight + 1
      if (canScrollInner) {
        ProgrammaticScrollMark.scrollToBottom(scrollContainer)
      }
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
    const slot = scrollContainer.getAttribute("data-slot")
    // 流式临时表格纵向增高由主会话贴底负责，勿在表内重复滚动
    const mainHandlesGrowth = slot === "markdown-table-scroll-temp"
    const shouldFollow =
      !mainHandlesGrowth
      && tableStreamShouldFollow(state, TableStream.isNearBottom(scrollContainer))
      && !isSessionScrolledAwayFromBottom(scrollContainer)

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
    if (scrollContainer.closest('[data-table-mode="compact"]')) return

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
            if (scrollContainer.closest('[data-table-mode="compact"]')) continue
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
          if (scrollContainer.closest('[data-table-mode="compact"]')) continue
          TableStream.scheduleCheck(scrollContainer, tableScrollState, registerCleanup)
        }
      }
    })
  }
}
