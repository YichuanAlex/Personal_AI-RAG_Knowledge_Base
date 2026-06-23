import type { TableLabels } from "../core/markdown-types"
import { TableToolbar } from "./TableToolbar"

type CompactInput = {
  parent: HTMLElement
  table: HTMLTableElement
  tableId: string
  labels: TableLabels
  headerRow: HTMLTableRowElement
}

/**
 * 小表轻量布局：单表 + hover 显示完整工具栏，无表头/表体拆分
 */
export class TableCompactLayout {
  static readonly MODE = "compact"

  private static detectFilenameColumn(headerRow: HTMLTableRowElement): number | null {
    const cells = Array.from(headerRow.querySelectorAll("th, td"))
    for (let i = 0; i < cells.length; i++) {
      const text = (cells[i].textContent || "").trim().toLowerCase()
      if (/文件名|file\s*name|^name$|filepath|文件路径|路径/.test(text)) {
        return i
      }
    }
    return null
  }

  /**
   * 将裸 table 包进 compact markdown-table 壳（toolbar + 单表 scroll 区）
   */
  static mount(input: CompactInput): void {
    const { parent, table, tableId, labels, headerRow } = input

    const wrapper = document.createElement("div")
    wrapper.setAttribute("data-component", "markdown-table")
    wrapper.setAttribute("data-table-mode", TableCompactLayout.MODE)
    if (tableId) wrapper.setAttribute("data-table-id", tableId)

    const filenameCol = TableCompactLayout.detectFilenameColumn(headerRow)
    if (filenameCol !== null) {
      wrapper.setAttribute("data-filename-col", String(filenameCol))
    }

    wrapper.style.margin = "0.75rem auto"
    wrapper.style.width = "100%"
    wrapper.style.maxWidth = "100%"
    wrapper.style.boxSizing = "border-box"

    const toolbar = TableToolbar.createTableToolbar(labels, "overlay")

    const scrollContainer = document.createElement("div")
    scrollContainer.setAttribute("data-slot", "markdown-table-scroll")
    if (tableId) scrollContainer.setAttribute("data-table-id", tableId)
    scrollContainer.style.margin = "0"
    scrollContainer.style.padding = "0"
    scrollContainer.style.width = "100%"
    scrollContainer.style.boxSizing = "border-box"

    table.style.margin = "0"

    if (filenameCol !== null) {
      for (const row of table.querySelectorAll("tr")) {
        const cells = row.querySelectorAll("th, td")
        const cell = cells.item(filenameCol)
        if (cell) cell.classList.add("markdown-table-filename-cell")
      }
    }

    parent.replaceChild(wrapper, table)
    scrollContainer.appendChild(table)
    scrollContainer.appendChild(toolbar)
    wrapper.appendChild(scrollContainer)

    table.removeAttribute("data-table-incomplete")
    table.removeAttribute("data-table-stabilizing")
  }
}
