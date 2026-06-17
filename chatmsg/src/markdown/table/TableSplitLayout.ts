import { MARKDOWN_GENERATED_TABLE_CLASS, type TableLabels } from "../core/markdown-types"
import { TableColumnSync } from "./TableColumnSync"
import { TableToolbar } from "./TableToolbar"

type SplitInput = {
  parent: HTMLElement
  table: HTMLTableElement
  tableId: string
  labels: TableLabels
  headerRow: HTMLTableRowElement
}

/**
 * 将单表拆成固定表头 + 可滚动表体，并挂载工具栏与列宽同步
 */
export class TableSplitLayout {
  /**
   * 用克隆表头行与 tbody 行构建双表布局，替换原 table 节点
   */
  static mount(input: SplitInput): void {
    const { parent, table, tableId, labels, headerRow } = input

    const headerTable = document.createElement("table")
    headerTable.classList.add(MARKDOWN_GENERATED_TABLE_CLASS)
    if (tableId) headerTable.setAttribute("data-table-id", tableId)
    headerTable.style.margin = "0"
    headerTable.style.width = "max-content"
    headerTable.style.minWidth = "max-content"
    headerTable.style.borderCollapse = "collapse"
    headerTable.style.border = "0"
    headerTable.style.background = "var(--surface-base)"
    headerTable.style.tableLayout = "auto"

    const clonedHeaderRow = headerRow.cloneNode(true) as HTMLTableRowElement
    if (table.querySelector("thead")) {
      const thead = document.createElement("thead")
      thead.appendChild(clonedHeaderRow)
      headerTable.appendChild(thead)
    } else {
      headerTable.appendChild(clonedHeaderRow)
    }

    const bodyTable = table.cloneNode(false) as HTMLTableElement
    bodyTable.classList.add(MARKDOWN_GENERATED_TABLE_CLASS)
    if (tableId) bodyTable.setAttribute("data-table-id", tableId)
    bodyTable.style.margin = "0"
    bodyTable.style.width = "max-content"
    bodyTable.style.minWidth = "max-content"
    bodyTable.style.borderCollapse = "collapse"
    bodyTable.style.border = "0"
    bodyTable.style.borderTop = "none"
    bodyTable.style.background = "var(--surface-base)"
    bodyTable.style.tableLayout = "auto"

    const tbody = document.createElement("tbody")
    const allRows = Array.from(table.querySelectorAll("tr"))
    const headerRowIndex = allRows.indexOf(headerRow)
    for (let i = 0; i < allRows.length; i++) {
      if (i !== headerRowIndex) {
        tbody.appendChild(allRows[i].cloneNode(true))
      }
    }
    bodyTable.appendChild(tbody)

    const wrapper = document.createElement("div")
    wrapper.setAttribute("data-component", "markdown-table")
    wrapper.setAttribute("data-table-mode", "full")
    if (tableId) wrapper.setAttribute("data-table-id", tableId)
    wrapper.style.margin = "0.75rem auto"
    wrapper.style.width = "100%"
    wrapper.style.maxWidth = "100%"
    wrapper.style.boxSizing = "border-box"

    const toolbar = TableToolbar.createTableToolbar(labels)

    const headerContainer = document.createElement("div")
    headerContainer.setAttribute("data-slot", "markdown-table-header")
    if (tableId) headerContainer.setAttribute("data-table-id", tableId)
    headerContainer.style.margin = "0"
    headerContainer.style.padding = "0"
    headerContainer.style.width = "100%"
    headerContainer.style.boxSizing = "border-box"
    headerContainer.style.display = "block"
    headerContainer.style.visibility = "visible"
    headerContainer.style.opacity = "1"
    headerContainer.appendChild(headerTable)

    const scrollContainer = document.createElement("div")
    scrollContainer.setAttribute("data-slot", "markdown-table-body")
    scrollContainer.setAttribute("data-scrollable", "")
    if (tableId) scrollContainer.setAttribute("data-table-id", tableId)
    scrollContainer.style.margin = "0"
    scrollContainer.style.padding = "0"
    scrollContainer.style.width = "100%"
    scrollContainer.style.boxSizing = "border-box"
    scrollContainer.style.display = "block"
    scrollContainer.style.visibility = "visible"
    scrollContainer.style.opacity = "1"
    scrollContainer.appendChild(bodyTable)

    parent.replaceChild(wrapper, table)
    wrapper.appendChild(toolbar)
    wrapper.appendChild(headerContainer)
    wrapper.appendChild(scrollContainer)

    const syncScroll = () => {
      headerContainer.scrollLeft = scrollContainer.scrollLeft
    }
    scrollContainer.addEventListener("scroll", syncScroll, { passive: true })
    headerContainer.addEventListener(
      "scroll",
      () => {
        scrollContainer.scrollLeft = headerContainer.scrollLeft
      },
      { passive: true },
    )

    requestAnimationFrame(() => {
      TableColumnSync.syncColumnWidths(headerTable, bodyTable, scrollContainer)

      const tbody = bodyTable.querySelector("tbody")
      if (!tbody) return

      let syncScheduled = false
      const observer = new MutationObserver(() => {
        if (syncScheduled) return
        syncScheduled = true
        requestAnimationFrame(() => {
          syncScheduled = false
          TableColumnSync.syncColumnWidths(headerTable, bodyTable, scrollContainer)
        })
      })
      // 只观察 tbody 行变化；若观察 table 根节点，colgroup 写入会再次触发 observer 导致死循环卡死
      observer.observe(tbody, { childList: true, subtree: true, characterData: true })
      setTimeout(() => observer.disconnect(), 60000)
    })

    bodyTable.removeAttribute("data-table-incomplete")
    bodyTable.removeAttribute("data-table-stabilizing")
  }
}
