import { MARKDOWN_GENERATED_TABLE_CLASS, type CopyLabels, type TableLabels } from "../core/markdown-types"
import { CodeCopyDom } from "../core/CodeCopyDom"
import { TableIdentity } from "./TableIdentity"
import { TableSetup } from "./TableSetup"

/**
 * morph 后表格去重、临时包裹、闭合检测与防抖增强
 */
export class PostMorphTables {
  /** 不标记：组件内嵌 table，避免套用正文表格样式 */
  private static readonly skipTableClassAncestors =
    ".markdown-a2ui-container, .markdown-a2ui-form-container, .markdown-chart-container"

  /**
   * 为 markdown 管道产生的 table 打上专用类（与 A2UI/图表等内嵌 table 区分）
   */
  static stampGeneratedTableClass(container: Element): void {
    const sel = PostMorphTables.skipTableClassAncestors
    for (const el of container.querySelectorAll("table")) {
      if (!(el instanceof HTMLTableElement)) continue
      if (el.closest(sel)) continue
      el.classList.add(MARKDOWN_GENERATED_TABLE_CLASS)
    }
  }

  /**
   * 空表清理 + 逻辑表去重
   */
  static pruneEmptyAndDedupe(container: HTMLElement): void {
    const allTables = Array.from(container.querySelectorAll("table"))
    if (allTables.length <= 1) return

    const isEmptyTable = (table: HTMLTableElement): boolean => {
      const rows = table.querySelectorAll("tr")
      if (rows.length === 0) return true
      for (const row of rows) {
        const cells = row.querySelectorAll("th, td")
        const hasContent = Array.from(cells).some((cell) => {
          const text = cell.textContent?.trim() || ""
          return text.length > 0
        })
        if (hasContent) return false
      }
      return true
    }

    const removeTable = (table: HTMLTableElement) => {
      const wrapper = table.closest(
        '[data-component="markdown-table"], [data-slot="markdown-table-scroll-temp"], [data-slot="markdown-table-scroll"]',
      )
      if (wrapper && wrapper.parentElement) {
        wrapper.parentElement.removeChild(wrapper)
      } else if (table.parentElement) {
        table.parentElement.removeChild(table)
      }
    }

    const emptyTables = allTables.filter((table) => isEmptyTable(table))
    if (emptyTables.length > 0) {
      const sortedEmptyTables = emptyTables.sort((a, b) => {
        const position = a.compareDocumentPosition(b)
        if (position & Node.DOCUMENT_POSITION_FOLLOWING) return -1
        if (position & Node.DOCUMENT_POSITION_PRECEDING) return 1
        return 0
      })

      if (emptyTables.length === allTables.length) {
        for (let i = 0; i < sortedEmptyTables.length - 1; i++) {
          removeTable(sortedEmptyTables[i])
        }
      } else {
        for (const emptyTable of emptyTables) {
          removeTable(emptyTable)
        }
      }
    }

    TableIdentity.dedupeLogicalTables(container)
  }

  /**
   * 仍为裸 table 的节点包一层临时横向滚动
   */
  static wrapUnwrappedTables(container: HTMLElement): void {
    const unwrappedTables = container.querySelectorAll("table")
    for (const table of unwrappedTables) {
      if (table instanceof HTMLTableElement) {
        const parent = table.parentElement
        if (
          parent &&
          parent.getAttribute("data-slot") !== "markdown-table-scroll-temp" &&
          parent.getAttribute("data-component") !== "markdown-table" &&
          parent.getAttribute("data-slot") !== "markdown-table-scroll"
        ) {
          table.style.margin = "0"
          const tempContainer = document.createElement("div")
          tempContainer.setAttribute("data-slot", "markdown-table-scroll-temp")
          tempContainer.style.overflowX = "auto"
          tempContainer.style.overflowY = "auto"
          tempContainer.style.maxWidth = "100%"
          parent.replaceChild(tempContainer, table)
          tempContainer.appendChild(table)
        }
      }
    }
  }

  /**
   * 若存在「已闭合」表格则立即 setupTables
   */
  static setupIfClosedTable(
    container: HTMLDivElement,
    renderKey: string,
    tableLabels: TableLabels,
    tableSignatures: Map<HTMLTableElement, { signature: string; stableCount: number; lastUpdate: number }>,
    tableCleanup: { current: (() => void) | undefined },
  ): void {
    const hasClosedTable = Array.from(container.querySelectorAll("table")).some(
      (table) => table instanceof HTMLTableElement && TableIdentity.isTableClosed(table),
    )
    if (hasClosedTable) {
      if (tableCleanup.current) tableCleanup.current()
      tableCleanup.current = TableSetup.setupTables(container, tableLabels, tableSignatures)
      TableIdentity.stampStableTableIds(container, renderKey)
      TableIdentity.dedupeLogicalTables(container)
    }
  }

  /**
   * 150ms 防抖：复制按钮、表格工具栏、签名表清理、不完整表升级
   */
  static runDebouncedTableEnhance(input: {
    container: HTMLDivElement
    renderKey: string
    tableLabels: TableLabels
    copyLabels: CopyLabels
    tableSignatures: Map<HTMLTableElement, { signature: string; stableCount: number; lastUpdate: number }>
    copyCleanup: { current: (() => void) | undefined }
    tableCleanup: { current: (() => void) | undefined }
  }): void {
    const {
      container,
      renderKey,
      tableLabels,
      copyLabels,
      tableSignatures,
      copyCleanup,
      tableCleanup,
    } = input

    PostMorphTables.stampGeneratedTableClass(container)

    if (copyCleanup.current) copyCleanup.current()
    copyCleanup.current = CodeCopyDom.setupCodeCopy(container, copyLabels)
    if (tableCleanup.current) tableCleanup.current()
    tableCleanup.current = TableSetup.setupTables(container, tableLabels, tableSignatures)
    TableIdentity.stampStableTableIds(container, renderKey)
    TableIdentity.dedupeLogicalTables(container)

    const currentTables = new Set(Array.from(container.querySelectorAll("table")))
    for (const [table] of tableSignatures) {
      if (!currentTables.has(table)) {
        tableSignatures.delete(table)
      }
    }

    const incompleteTables = container.querySelectorAll('table[data-table-incomplete="true"]')
    let needsUpdate = false
    for (const table of incompleteTables) {
      if (table instanceof HTMLTableElement && TableIdentity.hasTableHeader(table)) {
        const parent = table.parentElement
        if (!parent) continue

        if (parent.getAttribute("data-slot") === "markdown-table-scroll-temp") {
          const grandParent = parent.parentElement
          if (grandParent) {
            grandParent.replaceChild(table, parent)
            needsUpdate = true
          }
        }
      }
    }

    if (needsUpdate) {
      if (tableCleanup.current) tableCleanup.current()
      tableCleanup.current = TableSetup.setupTables(container, tableLabels, tableSignatures)
      TableIdentity.stampStableTableIds(container, renderKey)
      TableIdentity.dedupeLogicalTables(container)
    }
  }
}
