import morphdom from "morphdom"
import { MARKDOWN_GENERATED_TABLE_CLASS } from "../core/markdown-types"
import { TableIdentity } from "./TableIdentity"

/**
 * morphdom 之前对临时 HTML 的表格预处理
 *
 * 流式更新时 marked 只产出裸 `<table>`，而 live DOM 可能已是 TableSplitLayout 包装器。
 * morphdom 无法按节点类型匹配二者，且包装器受保护不会被丢弃，导致每次增量都重复挂载表头。
 * 此处将 temp 中裸表同步进已有包装器并从 temp 移除，避免重复 split。
 */
export class PreMorphTables {
  private static readonly skipTableAncestors =
    ".markdown-a2ui-container, .markdown-a2ui-form-container, .markdown-chart-container"

  private static isGeneratedTable(table: HTMLTableElement): boolean {
    if (table.closest(PreMorphTables.skipTableAncestors)) return false
    return true
  }

  private static getSyncableNodesInDocOrder(root: HTMLElement): HTMLElement[] {
    return PreMorphTables.getLogicalTableNodesInDocOrder(root).filter(
      (node) =>
        node.getAttribute("data-component") === "markdown-table"
        || node.getAttribute("data-slot") === "markdown-table-scroll-temp",
    )
  }

  private static getTempTablesInDocOrder(temp: HTMLElement): HTMLTableElement[] {
    const tables = Array.from(temp.querySelectorAll("table")).filter(
      (table): table is HTMLTableElement =>
        table instanceof HTMLTableElement && PreMorphTables.isGeneratedTable(table),
    )
    return tables.sort((a, b) => {
      const position = a.compareDocumentPosition(b)
      if (position & Node.DOCUMENT_POSITION_FOLLOWING) return -1
      if (position & Node.DOCUMENT_POSITION_PRECEDING) return 1
      return 0
    })
  }

  /**
   * 将 source 行内容同步进 split / compact / temp 包装器内的目标表
   */
  static syncSourceIntoWrapper(wrapper: HTMLElement, source: HTMLTableElement): void {
    const headerSlot = wrapper.querySelector('[data-slot="markdown-table-header"]')
    const bodySlot = wrapper.querySelector('[data-slot="markdown-table-body"]')

    if (headerSlot instanceof HTMLElement && bodySlot instanceof HTMLElement) {
      const headerTable = headerSlot.querySelector("table")
      const bodyTable = bodySlot.querySelector("table")
      if (!(headerTable instanceof HTMLTableElement) || !(bodyTable instanceof HTMLTableElement)) return

      const sourceHeaderRow =
        (source.querySelector("thead tr") as HTMLTableRowElement | null)
        || (source.querySelector("tr:first-child") as HTMLTableRowElement | null)
      if (sourceHeaderRow) {
        const targetHeaderRow =
          (headerTable.querySelector("thead tr") as HTMLTableRowElement | null)
          || (headerTable.querySelector("tr:first-child") as HTMLTableRowElement | null)
        if (targetHeaderRow) {
          morphdom(targetHeaderRow, sourceHeaderRow)
        }
      }

      const sourceRows = Array.from(source.querySelectorAll("tr"))
      const headerIndex = sourceHeaderRow ? sourceRows.indexOf(sourceHeaderRow) : -1
      const bodyRows = sourceRows.filter((_, index) => index !== headerIndex)

      let tbody = bodyTable.querySelector("tbody")
      if (!tbody) {
        tbody = document.createElement("tbody")
        bodyTable.appendChild(tbody)
      }

      const tempTbody = document.createElement("tbody")
      for (const row of bodyRows) {
        tempTbody.appendChild(row.cloneNode(true))
      }
      morphdom(tbody, tempTbody)
      return
    }

    const scrollSlot = wrapper.querySelector(
      '[data-slot="markdown-table-scroll"], [data-slot="markdown-table-scroll-temp"]',
    )
    const targetTable = scrollSlot?.querySelector("table") ?? wrapper.querySelector("table")
    if (targetTable instanceof HTMLTableElement) {
      morphdom(targetTable, source)
    }
  }

  /**
   * morph 前：为 temp 与 container 打稳定 id，并将 temp 裸表同步进已有包装器
   *
   * @returns temp 中原始裸表数量（用于 morph 后清理多余 stale 包装器）
   */
  static prepareTemp(container: HTMLElement, temp: HTMLElement, renderKey: string): number {
    for (const table of temp.querySelectorAll("table")) {
      if (table instanceof HTMLTableElement) {
        table.classList.add(MARKDOWN_GENERATED_TABLE_CLASS)
      }
    }

    TableIdentity.stampStableTableIds(container, renderKey)
    TableIdentity.stampStableTableIds(temp, renderKey)

    const tempTables = PreMorphTables.getTempTablesInDocOrder(temp)
    const incomingCount = tempTables.length
    if (incomingCount === 0) return 0

    const existingNodes = PreMorphTables.getSyncableNodesInDocOrder(container)
    const pairCount = Math.min(existingNodes.length, tempTables.length)

    for (let i = 0; i < pairCount; i++) {
      const table = tempTables[i]
      const existing = existingNodes[i]
      const tableId = table.getAttribute("data-table-id") || `${renderKey}-table-${i}`

      PreMorphTables.syncSourceIntoWrapper(existing, table)

      const placeholder = document.createElement("span")
      placeholder.setAttribute("data-table-synced", tableId)
      placeholder.hidden = true
      table.parentElement?.replaceChild(placeholder, table)
    }

    return incomingCount
  }

  private static getLogicalTableNodesInDocOrder(root: HTMLElement): HTMLElement[] {
    const nodes = TableIdentity.getLogicalTableNodes(root)
    return nodes.sort((a, b) => {
      const position = a.compareDocumentPosition(b)
      if (position & Node.DOCUMENT_POSITION_FOLLOWING) return -1
      if (position & Node.DOCUMENT_POSITION_PRECEDING) return 1
      return 0
    })
  }

  /**
   * morph 后：同一文档位置只保留与 incoming 数量一致的逻辑表，移除流式遗留的 stale 包装器
   */
  static pruneExcessLogicalTables(container: HTMLElement, keepCount: number): void {
    if (keepCount <= 0) return
    const nodes = PreMorphTables.getLogicalTableNodesInDocOrder(container)
    if (nodes.length <= keepCount) return

    const excess = nodes.length - keepCount
    for (let i = 0; i < excess; i++) {
      TableIdentity.removeLogicalTableNode(nodes[i])
    }
  }
}
