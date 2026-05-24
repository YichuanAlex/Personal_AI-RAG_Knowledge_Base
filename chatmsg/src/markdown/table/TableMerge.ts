/**
 * 将拆分后的表头/表体 DOM 合并为导出/操作用的逻辑整表
 */
export class TableMerge {
  /**
   * 从包装器取「逻辑完整」表格（合并 headerContainer + bodyContainer 或单表）
   *
   * @param tableWrapper - `data-component=markdown-table` 等祖先
   */
  static getCompleteTable(tableWrapper: Element): HTMLTableElement | null {
    const headerContainer = tableWrapper.querySelector('[data-slot="markdown-table-header"]')
    const bodyContainer = tableWrapper.querySelector('[data-slot="markdown-table-body"]')

    if (headerContainer && bodyContainer) {
      const headerTable = headerContainer.querySelector("table")
      const bodyTable = bodyContainer.querySelector("table")

      if (headerTable && bodyTable) {
        const completeTable = headerTable.cloneNode(false) as HTMLTableElement

        const existingThead = headerTable.querySelector("thead")
        if (existingThead) {
          const thead = existingThead.cloneNode(true) as HTMLTableSectionElement
          completeTable.appendChild(thead)
        } else {
          const headerRows = Array.from(headerTable.querySelectorAll("tr"))
          if (headerRows.length > 0) {
            const thead = document.createElement("thead")
            headerRows.forEach((row) => {
              thead.appendChild(row.cloneNode(true))
            })
            completeTable.appendChild(thead)
          }
        }

        const existingTbody = bodyTable.querySelector("tbody")
        if (existingTbody) {
          const tbody = existingTbody.cloneNode(true) as HTMLTableSectionElement
          completeTable.appendChild(tbody)
        } else {
          const bodyRows = Array.from(bodyTable.querySelectorAll("tr"))
          if (bodyRows.length > 0) {
            const tbody = document.createElement("tbody")
            bodyRows.forEach((row) => {
              tbody.appendChild(row.cloneNode(true))
            })
            completeTable.appendChild(tbody)
          }
        }

        return completeTable
      }
    }

    const table = tableWrapper.querySelector("table")
    return table instanceof HTMLTableElement ? table : null
  }
}
