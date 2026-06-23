import morphdom from "morphdom"
import { PreMorphTables } from "../table/PreMorphTables"

/**
 * Markdown 根节点与增量 HTML 之间的 morphdom 协调
 *
 * 同步图表容器 id、保护表格包装器/代码块/图表 DOM，减少流式更新闪烁与图表重建。
 */
export class Morphdom {
  /**
   * 为成对 `.markdown-chart-container` 写入相同 id，便于 morph 匹配
   */
  static syncChartContainerIds(container: HTMLElement, temp: HTMLElement): void {
    const fromChartContainers = container.querySelectorAll(".markdown-chart-container")
    const toChartContainers = temp.querySelectorAll(".markdown-chart-container")
    const chartCount = Math.min(fromChartContainers.length, toChartContainers.length)
    for (let i = 0; i < chartCount; i++) {
      const fromId = fromChartContainers[i].getAttribute("data-chart-id")
      const toId = toChartContainers[i].getAttribute("data-chart-id")
      if (fromId) {
        fromChartContainers[i].setAttribute("id", fromId)
        toChartContainers[i].setAttribute("id", fromId)
      } else if (toId) {
        toChartContainers[i].setAttribute("id", toId)
      }
    }
  }

  /**
   * 为成对 `.markdown-a2ui-container` 写入相同 id，便于 morph 匹配
   */
  static syncA2uiContainerIds(container: HTMLElement, temp: HTMLElement): void {
    const fromA2uiContainers = container.querySelectorAll(".markdown-a2ui-container")
    const toA2uiContainers = temp.querySelectorAll(".markdown-a2ui-container")
    const count = Math.min(fromA2uiContainers.length, toA2uiContainers.length)
    for (let i = 0; i < count; i++) {
      const fromId = fromA2uiContainers[i].getAttribute("data-a2ui-id")
      const toId = toA2uiContainers[i].getAttribute("data-a2ui-id")
      if (fromId) {
        fromA2uiContainers[i].setAttribute("id", fromId)
        toA2uiContainers[i].setAttribute("id", fromId)
      } else if (toId) {
        toA2uiContainers[i].setAttribute("id", toId)
      }
    }
  }

  private static syncA2uiContainerAttrs(fromEl: Element, toEl: Element): void {
    const attrs = ["data-a2ui-data", "data-a2ui-id", "data-a2ui-incomplete", "data-a2ui-empty", "data-a2ui-surface-id"] as const
    for (const attr of attrs) {
      const fromVal = fromEl.getAttribute(attr)
      const toVal = toEl.getAttribute(attr)
      if (attr === "data-a2ui-data") {
        if (fromVal !== toVal) fromEl.setAttribute(attr, toVal || "")
        continue
      }
      if (attr === "data-a2ui-id") {
        // id 一旦确定就不再更新 — 保持稳定以便 morphdom 匹配
        continue
      }
      if (attr === "data-a2ui-surface-id") {
        // 模板 surfaceId 一旦由 expandFormContainer 写入即固定，避免 morphdom 抖动
        continue
      }
      if (toVal === null) {
        if (fromVal !== null) fromEl.removeAttribute(attr)
        continue
      }
      if (fromVal !== toVal) fromEl.setAttribute(attr, toVal)
    }
  }

  private static syncChartContainerAttrs(fromEl: Element, toEl: Element): void {
    const attrs = [
      "data-chart-data",
      "data-chart-empty",
      "data-chart-incomplete",
      "data-chart-type",
      "data-chart-id",
    ] as const
    for (const attr of attrs) {
      const fromVal = fromEl.getAttribute(attr)
      const toVal = toEl.getAttribute(attr)
      if (attr === "data-chart-data") {
        if (fromVal !== toVal) fromEl.setAttribute(attr, toVal || "")
        continue
      }
      if (attr === "data-chart-id") {
        if (!fromVal && toVal) {
          fromEl.setAttribute(attr, toVal)
        }
        continue
      }
      if (toVal === null) {
        if (fromVal !== null) fromEl.removeAttribute(attr)
        continue
      }
      if (fromVal !== toVal) fromEl.setAttribute(attr, toVal)
    }
  }

  /**
   * 将 `content` 解析为临时 div 后对 `container` 做 childrenOnly morph
   */
  static apply(container: HTMLDivElement, content: string | HTMLElement): void {
    let temp: HTMLElement
    if (typeof content === "string") {
      temp = document.createElement("div")
      temp.innerHTML = content
    } else {
      temp = content
    }

    Morphdom.syncChartContainerIds(container, temp)
    Morphdom.syncA2uiContainerIds(container, temp)

    morphdom(container, temp, {
      childrenOnly: true,
      onBeforeElUpdated: (fromEl, toEl) => {
        if (fromEl.isEqualNode(toEl)) return false
        if (fromEl.getAttribute?.("data-chart-loading") === "true") return false

        if (
          toEl instanceof HTMLElement
          && toEl.hasAttribute("data-table-synced")
          && (
            fromEl.getAttribute("data-component") === "markdown-table"
            || fromEl.getAttribute("data-slot") === "markdown-table-scroll-temp"
          )
        ) {
          return false
        }

        if (fromEl.getAttribute("data-component") === "markdown-table") {
          const toTable =
            toEl instanceof HTMLTableElement
              ? toEl
              : (toEl.querySelector("table") as HTMLTableElement | null)
          if (toTable instanceof HTMLTableElement) {
            PreMorphTables.syncSourceIntoWrapper(fromEl, toTable)
            return false
          }
        }

        if (fromEl.getAttribute("data-slot") === "markdown-table-scroll-temp") {
          const fromTable = fromEl.querySelector("table")
          const toTable = toEl.querySelector("table")
          if (fromTable && toTable) {
            morphdom(fromTable, toTable)
            return false
          }
        }

        if (fromEl.getAttribute("data-component") === "markdown-code") {
          const fromPre = fromEl.querySelector("pre")
          const toPre = toEl.querySelector("pre")
          if (fromPre && toPre && !fromPre.isEqualNode(toPre)) {
            morphdom(fromPre, toPre)
          }
          return false
        }
        if (fromEl.classList.contains("markdown-chart-container")) {
          Morphdom.syncChartContainerAttrs(fromEl, toEl)
          return false
        }
        if (fromEl.classList.contains("markdown-a2ui-container")) {
          Morphdom.syncA2uiContainerAttrs(fromEl, toEl)
          return false
        }
        return true
      },
      onBeforeNodeDiscarded: (node) => {
        if (node instanceof Element) {
          if (node.getAttribute("data-component") === "markdown-table") return false
          if (node.getAttribute("data-slot") === "markdown-table-scroll-temp") return false
          if (node.classList.contains("markdown-chart-container")) return false
          if (node.classList.contains("markdown-a2ui-container")) {
            // 保护已渲染的容器（有 Vue app 挂载），允许丢弃 incomplete/empty 的
            const isRendered = node.getAttribute("data-a2ui-rendered") === "true"
            return !isRendered
          }
          if (
            node.getAttribute("data-chart-loading") === "true" &&
            node.parentElement?.classList.contains("markdown-chart-container")
          ) {
            return false
          }
          if (node instanceof HTMLElement) {
            const style = node.style.cssText || ""
            const isChartDiv =
              (style.includes("height: 400px") || style.includes("height:400px")) &&
              node.parentElement?.classList.contains("markdown-chart-container")
            if (isChartDiv) {
              console.log(`[Markdown] 保护图表元素不被清理:`, node)
              return false
            }
          }
        }
        return true
      },
    })
  }
}
