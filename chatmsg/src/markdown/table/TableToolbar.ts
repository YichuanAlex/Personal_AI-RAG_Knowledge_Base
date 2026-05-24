import type { TableLabels } from "../core/markdown-types"
import { DomIcons } from "../core/DomIcons"
import { TableExport } from "./TableExport"

/**
 * Markdown 表格工具栏与全屏预览 DOM
 *
 * 创建最大化/导出按钮条，以及全屏遮罩内的克隆表格与导出行为。
 */
export class TableToolbar {
  private static normalizeText(value: string | null | undefined): string {
    return (value || "").replace(/\s+/g, " ").trim()
  }

  /**
   * 某些流式拆分场景下会出现整行左右镜像重复（如 A B A B），全屏前做一次保守去重
   */
  private static collapseMirroredColumns(table: HTMLTableElement): void {
    const rows = Array.from(table.querySelectorAll("tr"))
    if (rows.length === 0) return

    const firstCells = Array.from(rows[0].children).filter(
      (cell) => cell instanceof HTMLTableCellElement,
    ) as HTMLTableCellElement[]
    const columnCount = firstCells.length
    if (columnCount < 2 || columnCount % 2 !== 0) return
    const half = columnCount / 2

    const isMirroredRow = (row: HTMLTableRowElement): boolean => {
      const cells = Array.from(row.children).filter(
        (cell) => cell instanceof HTMLTableCellElement,
      ) as HTMLTableCellElement[]
      if (cells.length !== columnCount) return false
      for (let i = 0; i < half; i++) {
        if (TableToolbar.normalizeText(cells[i].textContent) !== TableToolbar.normalizeText(cells[i + half].textContent)) {
          return false
        }
      }
      return true
    }

    if (!rows.every((row) => isMirroredRow(row as HTMLTableRowElement))) return

    for (const row of rows) {
      const cells = Array.from(row.children).filter(
        (cell) => cell instanceof HTMLTableCellElement,
      ) as HTMLTableCellElement[]
      for (let i = cells.length - 1; i >= half; i--) {
        cells[i].remove()
      }
    }
  }

  /**
   * 全屏预览追加兜底样式，避免脱离 markdown 作用域后表格退化成纯文本
   */
  private static applyFullscreenTableStyles(table: HTMLTableElement): void {
    table.style.width = "100%"
    table.style.minWidth = "100%"
    table.style.borderCollapse = "collapse"
    table.style.tableLayout = "auto"
    table.style.backgroundColor = "#ffffff"
    table.style.color = "#111827"
    table.style.fontSize = "16px"
    table.style.lineHeight = "1.4"

    for (const headerCell of Array.from(table.querySelectorAll("th"))) {
      if (!(headerCell instanceof HTMLTableCellElement)) continue
      headerCell.style.backgroundColor = "#f3f6ff"
      headerCell.style.color = "#111827"
      headerCell.style.border = "1px solid #e5e7eb"
      headerCell.style.padding = "10px 16px"
      headerCell.style.fontWeight = "600"
      headerCell.style.textAlign = "left"
      headerCell.style.verticalAlign = "middle"
      headerCell.style.whiteSpace = "nowrap"
    }

    for (const bodyCell of Array.from(table.querySelectorAll("td"))) {
      if (!(bodyCell instanceof HTMLTableCellElement)) continue
      bodyCell.style.backgroundColor = "#ffffff"
      bodyCell.style.color = "#111827"
      bodyCell.style.border = "1px solid #eef0f3"
      bodyCell.style.padding = "10px 16px"
      bodyCell.style.fontWeight = "400"
      bodyCell.style.textAlign = "left"
      bodyCell.style.verticalAlign = "middle"
      bodyCell.style.whiteSpace = "normal"
      bodyCell.style.wordBreak = "break-word"
    }
  }

  /**
   * 构建表格上方工具栏（最大化、Excel、PDF）
   *
   * @param labels - 按钮无障碍文案
   */
  static createTableToolbar(labels: TableLabels): HTMLDivElement {
    const toolbar = document.createElement("div")
    toolbar.setAttribute("data-slot", "markdown-table-toolbar")
    toolbar.setAttribute("data-component", "markdown-table-toolbar")

    const maximizeBtn = document.createElement("button")
    maximizeBtn.type = "button"
    maximizeBtn.setAttribute("data-action", "maximize")
    maximizeBtn.setAttribute("data-component", "icon-button")
    maximizeBtn.setAttribute("data-variant", "secondary")
    maximizeBtn.setAttribute("data-size", "normal")
    maximizeBtn.setAttribute("aria-label", labels.maximize)
    maximizeBtn.setAttribute("title", labels.maximize)
    maximizeBtn.appendChild(DomIcons.createIcon(DomIcons.path("maximize"), "maximize-icon"))

    const excelBtn = document.createElement("button")
    excelBtn.type = "button"
    excelBtn.setAttribute("data-action", "export-excel")
    excelBtn.setAttribute("data-component", "icon-button")
    excelBtn.setAttribute("data-variant", "secondary")
    excelBtn.setAttribute("data-size", "normal")
    excelBtn.setAttribute("aria-label", labels.exportExcel)
    excelBtn.setAttribute("title", labels.exportExcel)
    excelBtn.appendChild(DomIcons.createIcon(DomIcons.path("excel"), "excel-icon", { viewBox: "0 0 1024 1024" }))

    const pdfBtn = document.createElement("button")
    pdfBtn.type = "button"
    pdfBtn.setAttribute("data-action", "export-pdf")
    pdfBtn.setAttribute("data-component", "icon-button")
    pdfBtn.setAttribute("data-variant", "secondary")
    pdfBtn.setAttribute("data-size", "normal")
    pdfBtn.setAttribute("aria-label", labels.exportPDF)
    pdfBtn.setAttribute("title", labels.exportPDF)
    pdfBtn.appendChild(DomIcons.createIcon(DomIcons.path("pdf"), "pdf-icon", { viewBox: "0 0 1024 1024" }))

    toolbar.appendChild(maximizeBtn)
    toolbar.appendChild(excelBtn)
    toolbar.appendChild(pdfBtn)

    return toolbar
  }

  /**
   * 全屏展示表格克隆，支持关闭与导出
   *
   * @param table - 要展示的表格（会 clone）
   * @param labels - 工具栏与关闭按钮文案
   * @returns 关闭全屏的函数
   */
  static createFullscreenOverlay(table: HTMLTableElement, labels: TableLabels): () => void {
    const existingOverlay = document.querySelector('[data-component="markdown-table-fullscreen"]')
    if (existingOverlay instanceof HTMLElement) {
      existingOverlay.remove()
    }

    const overlay = document.createElement("div")
    overlay.setAttribute("data-component", "markdown-table-fullscreen")
    overlay.style.cssText = `
    position: fixed;
    top: 0;
    left: 0;
    right: 0;
    bottom: 0;
    background: rgba(0, 0, 0, 0.8);
    z-index: 10000;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 2rem;
  `

    const container = document.createElement("div")
    container.setAttribute("data-component", "markdown-table-fullscreen-container")
    container.style.cssText = `
    background: #ffffff;
    color: #111827;
    border-radius: 8px;
    padding: 1rem;
    max-width: 95vw;
    max-height: 95vh;
    display: flex;
    flex-direction: column;
    border: 1px solid #e5e7eb;
    box-shadow: 0 4px 24px rgba(0, 0, 0, 0.3);
  `

    const header = document.createElement("div")
    header.style.cssText = `
    display: flex;
    justify-content: flex-end;
    margin-bottom: 1rem;
    gap: 0.5rem;
  `

    const closeBtn = document.createElement("button")
    closeBtn.type = "button"
    closeBtn.setAttribute("data-action", "close-fullscreen")
    closeBtn.setAttribute("data-component", "icon-button")
    closeBtn.setAttribute("data-variant", "secondary")
    closeBtn.setAttribute("data-size", "normal")
    closeBtn.setAttribute("aria-label", labels.minimize)
    closeBtn.setAttribute("title", labels.minimize)
    closeBtn.appendChild(DomIcons.createIcon(DomIcons.path("minimize"), "minimize-icon"))

    const toolbar = TableToolbar.createTableToolbar(labels)
    const maximizeBtn = toolbar.querySelector('[data-action="maximize"]')
    if (maximizeBtn) maximizeBtn.remove()
    header.appendChild(toolbar)
    header.appendChild(closeBtn)

    const scrollContainer = document.createElement("div")
    scrollContainer.setAttribute("data-slot", "markdown-table-scroll")
    scrollContainer.style.cssText = `
    overflow: auto;
    max-height: calc(95vh - 120px);
    background: #ffffff;
  `

    const clonedTable = table.cloneNode(true) as HTMLTableElement
    for (const colgroup of Array.from(clonedTable.querySelectorAll("colgroup"))) {
      colgroup.remove()
    }
    TableToolbar.collapseMirroredColumns(clonedTable)
    clonedTable.style.contain = "none"
    clonedTable.style.width = "100%"
    clonedTable.style.minWidth = "100%"
    clonedTable.style.margin = "0"
    clonedTable.style.backgroundColor = "#ffffff"
    clonedTable.style.color = "#111827"
    clonedTable.style.position = "relative"
    clonedTable.style.zIndex = "1"
    TableToolbar.applyFullscreenTableStyles(clonedTable)
    scrollContainer.appendChild(clonedTable)

    container.appendChild(header)
    container.appendChild(scrollContainer)
    overlay.appendChild(container)

    const close = () => {
      overlay.remove()
      document.body.style.overflow = ""
      document.removeEventListener("keydown", handleKeyDown)
    }

    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        close()
      }
    }

    const handleOverlayClick = (e: MouseEvent) => {
      if (e.target === overlay) {
        close()
      }
    }

    const handleToolbarClick = (e: MouseEvent) => {
      e.stopPropagation()
      const target = e.target
      if (!(target instanceof Element)) return
      const button = target.closest("button[data-action]")
      if (!(button instanceof HTMLButtonElement)) return
      const action = button.getAttribute("data-action")
      if (action === "close-fullscreen") {
        close()
        return
      }
      if (action === "maximize") {
        return
      }
      if (action === "export-excel") {
        void TableExport.exportToExcel(clonedTable, `table-${Date.now()}.xlsx`)
        return
      }
      if (action === "export-pdf") {
        void TableExport.exportToPDF(clonedTable, `table-${Date.now()}.pdf`)
        return
      }
    }

    overlay.addEventListener("click", handleOverlayClick)
    container.addEventListener("click", handleToolbarClick)
    document.addEventListener("keydown", handleKeyDown)
    document.body.style.overflow = "hidden"
    document.body.appendChild(overlay)

    return close
  }
}
