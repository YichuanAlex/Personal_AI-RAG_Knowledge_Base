import { Encode } from "../../shared/agutils/Encode"
import { ENABLE_TABLE_DEDUPE, TABLE_SIGNATURE_SAMPLE_ROWS } from "../core/markdown-types"
import { TableMerge } from "./TableMerge"

/**
 * Markdown 表格逻辑节点与签名
 *
 * 计算结构签名、为流式表格打稳定 id、同 id+签名去重。
 */
export class TableIdentity {
  static readonly COMPACT_MAX_ROWS = 10
  static readonly COMPACT_MAX_COLS = 4

  /**
   * 行数 / 列数摘要
   */
  static getTableDimensions(table: HTMLTableElement): { rowCount: number; colCount: number } {
    const rows = table.querySelectorAll("tr")
    const headerRow = table.querySelector("thead tr") || table.querySelector("tr:first-child")
    const colCount = headerRow ? headerRow.querySelectorAll("th, td").length : 0
    return { rowCount: rows.length, colCount }
  }

  /**
   * 是否适合 compact 布局（小表不走表头/表体拆分）
   */
  static isCompactTable(table: HTMLTableElement): boolean {
    const { rowCount, colCount } = TableIdentity.getTableDimensions(table)
    return (
      rowCount >= 1
      && colCount >= 1
      && rowCount <= TableIdentity.COMPACT_MAX_ROWS
      && colCount <= TableIdentity.COMPACT_MAX_COLS
    )
  }

  /**
   * 是否已有可识别的表头行（含 th 或 thead tr）
   */
  static hasTableHeader(table: HTMLTableElement): boolean {
    const headerRow = table.querySelector("thead tr, tr:first-child th")
    if (!headerRow) return false

    const headerCells = headerRow.querySelectorAll("th, td")
    return headerCells.length > 0
  }

  /**
   * 行数/列数摘要，用于稳定性观察（非内容指纹）
   */
  static getTableSignature(table: HTMLTableElement): string {
    const rows = table.querySelectorAll("tr")
    const rowCount = rows.length
    if (rowCount === 0) return ""

    const firstRow = rows[0]
    const headerColCount = firstRow.querySelectorAll("th, td").length

    const colCounts: number[] = []
    for (let i = 0; i < Math.min(3, rowCount); i++) {
      const colCount = rows[i].querySelectorAll("th, td").length
      colCounts.push(colCount)
    }

    return `${rowCount}-${headerColCount}-${colCounts.join(",")}`
  }

  /**
   * 有表头且至少一行数据（用于「表格闭合」判断）
   */
  static isTableClosed(table: HTMLTableElement): boolean {
    if (!TableIdentity.hasTableHeader(table)) return false
    const rows = table.querySelectorAll("tr")
    return rows.length >= 2
  }

  /**
   * 列出根下所有「逻辑表格」节点：包装器、裸临时滚动、裸 table
   */
  static getLogicalTableNodes(root: HTMLElement): HTMLElement[] {
    const result: HTMLElement[] = []
    const wrappers = Array.from(root.querySelectorAll('[data-component="markdown-table"]'))
    for (const w of wrappers) {
      if (w instanceof HTMLElement) result.push(w)
    }

    const tempScrolls = Array.from(root.querySelectorAll('[data-slot="markdown-table-scroll-temp"]'))
    for (const t of tempScrolls) {
      if (!(t instanceof HTMLElement)) continue
      if (t.closest('[data-component="markdown-table"]')) continue
      result.push(t)
    }

    const bareTables = Array.from(root.querySelectorAll("table"))
    for (const table of bareTables) {
      if (!(table instanceof HTMLTableElement)) continue
      if (table.closest('[data-component="markdown-table"]')) continue
      if (table.closest('[data-slot="markdown-table-scroll-temp"]')) continue
      result.push(table)
    }
    return result
  }

  /**
   * 从逻辑节点解析出单个 HTMLTableElement
   */
  static getCompleteTableFromNode(node: HTMLElement): HTMLTableElement | null {
    if (node.matches('[data-component="markdown-table"]')) {
      return TableMerge.getCompleteTable(node)
    }
    if (node.matches('[data-slot="markdown-table-scroll-temp"]')) {
      const t = node.querySelector("table")
      return t instanceof HTMLTableElement ? t : null
    }
    if (node instanceof HTMLTableElement) return node
    return null
  }

  /**
   * 内容级签名（采样前若干行文本），用于去重
   */
  static getTableFullSignature(table: HTMLTableElement): string {
    const rows = Array.from(table.querySelectorAll("tr"))
    const rowCount = rows.length
    if (rowCount === 0) return ""
    const headerRow = table.querySelector("thead tr") || rows[0]
    const headerCols = headerRow ? headerRow.querySelectorAll("th,td").length : 0

    const sampled = rows.slice(0, TABLE_SIGNATURE_SAMPLE_ROWS).map((row) => {
      const cells = Array.from(row.querySelectorAll("th,td")).map((c) => c.textContent?.trim() || "")
      return cells.join("|")
    })
    const base = `${rowCount}::${headerCols}::${sampled.join("||")}`
    return Encode.checksum(base) ?? base
  }

  /**
   * 为每个逻辑表格节点分配稳定 `data-table-id`（与 renderKey 组合）
   */
  static stampStableTableIds(root: HTMLElement, renderKey: string): void {
    const logicalNodes = TableIdentity.getLogicalTableNodes(root)
    for (let i = 0; i < logicalNodes.length; i++) {
      const node = logicalNodes[i]
      const existing = node.getAttribute("data-table-id")
      const id = existing || `${renderKey}-table-${i}`
      node.setAttribute("data-table-id", id)
      const table = TableIdentity.getCompleteTableFromNode(node)
      if (table) table.setAttribute("data-table-id", id)
      const nested = Array.from(node.querySelectorAll("table"))
      for (const item of nested) {
        if (item instanceof HTMLTableElement) item.setAttribute("data-table-id", id)
      }
    }
  }

  static removeLogicalTableNode(node: HTMLElement): void {
    if (node.parentElement) {
      node.parentElement.removeChild(node)
    }
  }

  private static getLogicalTableRowCount(node: HTMLElement): number {
    const table = TableIdentity.getCompleteTableFromNode(node)
    if (!table) return 0
    return table.querySelectorAll("tr").length
  }

  /**
   * 相同 tableId 只保留行数最多（内容最新）的逻辑节点；同 id+签名重复则只保留最后一个
   */
  static dedupeLogicalTables(root: HTMLElement): void {
    if (!ENABLE_TABLE_DEDUPE) return
    const logicalNodes = TableIdentity.getLogicalTableNodes(root)
    if (logicalNodes.length <= 1) return

    const byTableId = new Map<string, HTMLElement>()
    for (const node of logicalNodes) {
      const table = TableIdentity.getCompleteTableFromNode(node)
      if (!table) continue
      const tableId = node.getAttribute("data-table-id") || table.getAttribute("data-table-id") || ""
      if (!tableId) continue

      const prev = byTableId.get(tableId)
      if (!prev) {
        byTableId.set(tableId, node)
        continue
      }

      const prevRows = TableIdentity.getLogicalTableRowCount(prev)
      const nextRows = TableIdentity.getLogicalTableRowCount(node)
      if (nextRows >= prevRows) {
        TableIdentity.removeLogicalTableNode(prev)
        byTableId.set(tableId, node)
      } else {
        TableIdentity.removeLogicalTableNode(node)
      }
    }

    const remaining = Array.from(byTableId.values())
    if (remaining.length <= 1) return

    const seen = new Map<string, HTMLElement>()
    for (const node of remaining) {
      const table = TableIdentity.getCompleteTableFromNode(node)
      if (!table) continue
      const tableId = node.getAttribute("data-table-id") || table.getAttribute("data-table-id") || ""
      if (!tableId) continue
      const signature = TableIdentity.getTableFullSignature(table)
      if (!signature) continue

      const key = `${tableId}::${signature}`
      const prev = seen.get(key)
      if (prev && prev !== node) {
        TableIdentity.removeLogicalTableNode(prev)
      }
      seen.set(key, node)
    }
  }
}
