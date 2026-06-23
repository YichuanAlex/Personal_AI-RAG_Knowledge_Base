import type { TableLabels } from "../core/markdown-types"
import { DomIcons } from "../core/DomIcons"
import { TableExport } from "./TableExport"

type TableToolbarAction = "maximize" | "minimize" | "export-excel" | "export-pdf"
type TableToolbarLayout = "inline" | "overlay"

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
    table.style.lineHeight = "1.35"

    const cellPaddingY = "7px"
    const cellPaddingX = "11px"

    for (const headerCell of Array.from(table.querySelectorAll("th"))) {
      if (!(headerCell instanceof HTMLTableCellElement)) continue
      headerCell.style.backgroundColor = "#f3f6ff"
      headerCell.style.color = "#111827"
      headerCell.style.border = "1px solid #e5e7eb"
      headerCell.style.padding = `${cellPaddingY} ${cellPaddingX}`
      headerCell.style.fontWeight = "600"
      headerCell.style.textAlign = "left"
      headerCell.style.verticalAlign = "middle"
      headerCell.style.whiteSpace = "nowrap"
      headerCell.style.lineHeight = "1.35"
    }

    for (const bodyCell of Array.from(table.querySelectorAll("td"))) {
      if (!(bodyCell instanceof HTMLTableCellElement)) continue
      bodyCell.style.backgroundColor = "#ffffff"
      bodyCell.style.color = "#111827"
      bodyCell.style.border = "1px solid #eef0f3"
      bodyCell.style.padding = `${cellPaddingY} ${cellPaddingX}`
      bodyCell.style.fontWeight = "400"
      bodyCell.style.textAlign = "left"
      bodyCell.style.verticalAlign = "middle"
      bodyCell.style.whiteSpace = "normal"
      bodyCell.style.wordBreak = "break-word"
      bodyCell.style.lineHeight = "1.35"
    }
  }

  private static actionMeta(
    action: TableToolbarAction,
    labels: TableLabels,
  ): { label: string; iconName: "maximize" | "minimize" | "excel" | "pdf"; iconSlot: string; viewBox?: string } {
    switch (action) {
      case "maximize":
        return { label: labels.maximize, iconName: "maximize", iconSlot: "maximize-icon" }
      case "minimize":
        return { label: labels.minimize, iconName: "minimize", iconSlot: "minimize-icon" }
      case "export-excel":
        return {
          label: labels.exportExcel,
          iconName: "excel",
          iconSlot: "excel-icon",
          viewBox: "0 0 1024 1024",
        }
      case "export-pdf":
        return {
          label: labels.exportPDF,
          iconName: "pdf",
          iconSlot: "pdf-icon",
          viewBox: "0 0 1024 1024",
        }
    }
  }

  private static createActionButton(action: TableToolbarAction, labels: TableLabels): HTMLButtonElement {
    const meta = TableToolbar.actionMeta(action, labels)
    const button = document.createElement("button")
    button.type = "button"
    button.setAttribute("data-action", action)
    button.setAttribute("data-component", "icon-button")
    button.setAttribute("data-variant", "secondary")
    button.setAttribute("data-size", "normal")
    button.setAttribute("aria-label", meta.label)
    button.setAttribute("title", meta.label)
    button.appendChild(
      DomIcons.createIcon(DomIcons.path(meta.iconName), meta.iconSlot, {
        viewBox: meta.viewBox,
      }),
    )
    return button
  }

  /**
   * 统一操作组：compact 浮层 / full 内联 / 全屏顶栏共用同一 DOM 与样式
   */
  static createActionGroup(labels: TableLabels, actions: TableToolbarAction[]): HTMLDivElement {
    const group = document.createElement("div")
    group.setAttribute("data-slot", "markdown-table-action-group")

    for (let i = 0; i < actions.length; i++) {
      const action = actions[i]
      if (i > 0) {
        const divider = document.createElement("span")
        divider.setAttribute("data-slot", "markdown-table-action-divider")
        divider.setAttribute("aria-hidden", "true")
        group.appendChild(divider)
      }
      group.appendChild(TableToolbar.createActionButton(action, labels))
    }

    return group
  }

  /** @deprecated 保留以兼容旧引用，内部转 action group */
  static createExportButtons(labels: TableLabels): DocumentFragment {
    const fragment = document.createDocumentFragment()
    const group = TableToolbar.createActionGroup(labels, ["export-excel", "export-pdf"])
    while (group.firstChild) {
      fragment.appendChild(group.firstChild)
    }
    return fragment
  }

  /**
   * 构建表格工具栏（最大化 + 导出）
   */
  static createTableToolbar(labels: TableLabels, layout: TableToolbarLayout = "inline"): HTMLDivElement {
    const toolbar = document.createElement("div")
    toolbar.setAttribute("data-slot", "markdown-table-toolbar")
    toolbar.setAttribute("data-component", "markdown-table-toolbar")
    if (layout === "overlay") {
      toolbar.setAttribute("data-toolbar-layout", "overlay")
    }
    toolbar.appendChild(TableToolbar.createActionGroup(labels, ["maximize", "export-excel", "export-pdf"]))
    return toolbar
  }

  private static createFullscreenHeader(labels: TableLabels): HTMLDivElement {
    const header = document.createElement("div")
    header.setAttribute("data-slot", "markdown-table-fullscreen-header")
    header.appendChild(
      TableToolbar.createActionGroup(labels, ["minimize", "export-excel", "export-pdf"]),
    )
    return header
  }

  /**
   * 全屏展示表格克隆，支持关闭与导出
   */
  static createFullscreenOverlay(table: HTMLTableElement, labels: TableLabels): () => void {
    const existingOverlay = document.querySelector('[data-component="markdown-table-fullscreen"]')
    if (existingOverlay instanceof HTMLElement) {
      existingOverlay.remove()
    }

    const overlay = document.createElement("div")
    overlay.setAttribute("data-component", "markdown-table-fullscreen")

    const container = document.createElement("div")
    container.setAttribute("data-component", "markdown-table-fullscreen-container")

    const header = TableToolbar.createFullscreenHeader(labels)

    const scrollContainer = document.createElement("div")
    scrollContainer.setAttribute("data-slot", "markdown-table-fullscreen-scroll")

    const clonedTable = table.cloneNode(true) as HTMLTableElement
    clonedTable.classList.add("markdown-table-fullscreen-preview")
    for (const colgroup of Array.from(clonedTable.querySelectorAll("colgroup"))) {
      colgroup.remove()
    }
    TableToolbar.collapseMirroredColumns(clonedTable)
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
      if (action === "minimize") {
        close()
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
