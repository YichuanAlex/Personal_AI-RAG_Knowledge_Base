import type { TableLabels } from "../core/markdown-types"
import { TableExport } from "./TableExport"
import { TableCompactLayout } from "./TableCompactLayout"
import { TableIdentity } from "./TableIdentity"
import { TableMerge } from "./TableMerge"
import { TableSplitLayout } from "./TableSplitLayout"
import { TableToolbar } from "./TableToolbar"

/**
 * Markdown 表格包装与工具栏点击
 *
 * 为裸 table 加临时滚动或完整 markdown-table 壳，并绑定最大化/导出。
 */
export class TableSetup {
  /**
   * 将遗留 compact 包装器升级为 full 拆分布局（morphdom 会永久保留旧 wrapper，需主动迁移）
   */
  static upgradeLegacyCompactWrappers(root: HTMLDivElement, labels: TableLabels): void {
    const legacy = Array.from(
      root.querySelectorAll('[data-component="markdown-table"][data-table-mode="compact"]'),
    )
    for (const wrapper of legacy) {
      if (!(wrapper instanceof HTMLElement)) continue
      const table =
        wrapper.querySelector('[data-slot="markdown-table-scroll"] table')
        ?? wrapper.querySelector("table")
      if (!(table instanceof HTMLTableElement)) continue
      const tableId = wrapper.getAttribute("data-table-id") || table.getAttribute("data-table-id") || ""
      let remountParent = TableSetup.unwrapForRemount(table, wrapper)
      if (!remountParent) {
        const parent = wrapper.parentElement
        if (!parent) continue
        parent.replaceChild(table, wrapper)
        remountParent = parent
      }
      TableSetup.ensureWrapperOnParent(table, remountParent, tableId, labels)
    }
  }

  /**
   * compact 表在流式增行后超出阈值时，拆壳并重新挂载为 full
   */
  private static unwrapForRemount(table: HTMLTableElement, wrapper: HTMLElement): HTMLElement | null {
    const scrollContainer = wrapper.querySelector('[data-slot="markdown-table-scroll"]')
    if (scrollContainer && table.parentElement === scrollContainer) {
      scrollContainer.removeChild(table)
    } else if (table.parentElement === wrapper) {
      wrapper.removeChild(table)
    } else {
      return null
    }

    const parent = wrapper.parentElement
    if (!parent) return null
    parent.replaceChild(table, wrapper)
    return parent
  }

  /**
   * 扫描根内所有 table，按需包装并注册点击委托
   *
   * @param root - Markdown 根
   * @param labels - 工具栏文案
   * @param tableSignatures - 可选：流式签名表（由调用方维护）
   * @returns 卸载函数
   */
  static setupTables(
    root: HTMLDivElement,
    labels: TableLabels,
    tableSignatures?: Map<HTMLTableElement, { signature: string; stableCount: number; lastUpdate: number }>,
  ): () => void {
    void tableSignatures

    TableSetup.upgradeLegacyCompactWrappers(root, labels)

    const ensureWrapper = (table: HTMLTableElement) => {
      const parent = table.parentElement
      if (!parent) return
      const tableId = table.getAttribute("data-table-id") || parent.getAttribute("data-table-id") || ""
      if (tableId) table.setAttribute("data-table-id", tableId)

      const wrapperAncestor = table.closest('[data-component="markdown-table"]')
      if (wrapperAncestor instanceof HTMLElement) {
        const mode = wrapperAncestor.getAttribute("data-table-mode")
        // 历史上小表走 compact 浮层；已包装的 compact 也统一升级为 full + 常驻顶栏
        if (mode === TableCompactLayout.MODE) {
          const remountParent = TableSetup.unwrapForRemount(table, wrapperAncestor)
          if (remountParent) {
            TableSetup.ensureWrapperOnParent(table, remountParent, tableId, labels)
          }
        }
        return
      }

      if (parent.getAttribute("data-slot") === "markdown-table-scroll") return
      if (parent.getAttribute("data-slot") === "markdown-table-header") return
      if (parent.getAttribute("data-slot") === "markdown-table-body") return

      if (parent.getAttribute("data-slot") === "markdown-table-scroll-temp") {
        const grandParent = parent.parentElement
        if (!grandParent) return
        grandParent.replaceChild(table, parent)
        TableSetup.ensureWrapperOnParent(table, grandParent, tableId, labels)
        return
      }

      TableSetup.ensureWrapperOnParent(table, parent, tableId, labels)
    }

    const handleClick = async (event: MouseEvent) => {
      const target = event.target
      if (!(target instanceof Element)) return
      const button = target.closest("button[data-action]")
      if (!(button instanceof HTMLButtonElement)) return
      const action = button.getAttribute("data-action")
      const tableWrapper = button.closest('[data-component="markdown-table"]')
      if (!tableWrapper) return

      const tbl = TableMerge.getCompleteTable(tableWrapper)
      if (!tbl) return

      if (action === "maximize") {
        TableToolbar.createFullscreenOverlay(tbl, labels)
        return
      }
      if (action === "export-excel") {
        void TableExport.exportToExcel(tbl, `table-${Date.now()}.xlsx`)
        return
      }
      if (action === "export-pdf") {
        void TableExport.exportToPDF(tbl, `table-${Date.now()}.pdf`)
        return
      }
    }

    const tables = Array.from(root.querySelectorAll("table"))
    for (const table of tables) {
      if (table instanceof HTMLTableElement) {
        ensureWrapper(table)
      }
    }

    root.addEventListener("click", handleClick)

    return () => {
      root.removeEventListener("click", handleClick)
    }
  }

  private static ensureWrapperOnParent(
    table: HTMLTableElement,
    parent: HTMLElement,
    tableId: string,
    labels: TableLabels,
  ): void {
    const hasHeader = TableIdentity.hasTableHeader(table)
    if (!hasHeader) {
      table.setAttribute("data-table-incomplete", "true")
      table.style.margin = "0"
      const tempScrollContainer = document.createElement("div")
      tempScrollContainer.setAttribute("data-slot", "markdown-table-scroll-temp")
      if (tableId) tempScrollContainer.setAttribute("data-table-id", tableId)
      tempScrollContainer.style.overflowX = "auto"
      tempScrollContainer.style.overflowY = "auto"
      tempScrollContainer.style.maxWidth = "100%"
      tempScrollContainer.style.margin = "0"
      tempScrollContainer.style.padding = "0"
      parent.replaceChild(tempScrollContainer, table)
      tempScrollContainer.appendChild(table)
      return
    }

    table.style.margin = "0"

    const headerRow = table.querySelector("thead tr") || table.querySelector("tr:first-child")
    if (!headerRow) {
      const wrapper = document.createElement("div")
      wrapper.setAttribute("data-component", "markdown-table")
      wrapper.setAttribute("data-table-mode", "full")
      if (tableId) wrapper.setAttribute("data-table-id", tableId)
      wrapper.style.margin = "0"
      wrapper.style.width = "100%"
      wrapper.style.maxWidth = "100%"
      wrapper.style.boxSizing = "border-box"

      const toolbar = TableToolbar.createTableToolbar(labels)
      const scrollContainer = document.createElement("div")
      scrollContainer.setAttribute("data-slot", "markdown-table-scroll")
      if (tableId) scrollContainer.setAttribute("data-table-id", tableId)
      scrollContainer.style.margin = "0"
      scrollContainer.style.padding = "0"
      scrollContainer.style.width = "100%"
      scrollContainer.style.boxSizing = "border-box"

      parent.replaceChild(wrapper, table)
      wrapper.appendChild(toolbar)
      wrapper.appendChild(scrollContainer)
      scrollContainer.appendChild(table)

      table.removeAttribute("data-table-incomplete")
      table.removeAttribute("data-table-stabilizing")
      return
    }

    TableSplitLayout.mount({
      parent,
      table,
      tableId,
      labels,
      headerRow: headerRow as HTMLTableRowElement,
    })
  }
}
