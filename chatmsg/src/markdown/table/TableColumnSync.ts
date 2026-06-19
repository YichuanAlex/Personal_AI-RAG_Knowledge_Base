/**
 * Markdown 拆分表头/表体后的列宽测量与同步
 *
 * 通过 canvas 测量文本首选宽度，写 colgroup，并使 header/body 总宽一致。
 */
export class TableColumnSync {
  private static syncing = false

  /**
   * 按像素宽度写入 colgroup
   */
  static applyColgroup(target: HTMLTableElement, widths: number[]): void {
    const existing = target.querySelector(":scope > colgroup")
    if (existing) existing.remove()
    const colgroup = document.createElement("colgroup")
    for (const width of widths) {
      const col = document.createElement("col")
      col.style.width = `${width}px`
      col.style.minWidth = `${width}px`
      colgroup.appendChild(col)
    }
    target.insertBefore(colgroup, target.firstChild)
  }

  /**
   * 单元格可见文本（归一化 nbsp）
   */
  static getCellText(cell: HTMLElement): string {
    return (cell.textContent || "").replace(/\u00a0/g, " ").trim()
  }

  /**
   * 单格首选宽度：优先 canvas 量字宽，避免被拉伸布局污染
   */
  static measureCellPreferredWidth(cell: HTMLElement, ctx: CanvasRenderingContext2D | null): number {
    const style = window.getComputedStyle(cell)
    const paddingX = (parseFloat(style.paddingLeft) || 0) + (parseFloat(style.paddingRight) || 0)
    const borderX = (parseFloat(style.borderLeftWidth) || 0) + (parseFloat(style.borderRightWidth) || 0)
    const text = TableColumnSync.getCellText(cell)
    if (!text) return Math.ceil(paddingX + borderX + 8)

    if (ctx) {
      const font =
        style.font && style.font !== "" ? style.font : `${style.fontWeight} ${style.fontSize} ${style.fontFamily}`
      ctx.font = font
      const lines = text.split(/\r?\n/).map((line) => line.trim())
      let maxLineWidth = 0
      for (const line of lines) {
        const width = Math.ceil(ctx.measureText(line || " ").width)
        if (width > maxLineWidth) maxLineWidth = width
      }
      return Math.ceil(maxLineWidth + paddingX + borderX + 20)
    }

    return Math.ceil(cell.scrollWidth + borderX)
  }

  /**
   * 根据表头与 tbody 采样行计算列宽并应用到两表
   */
  static syncColumnWidths(
    headerTable: HTMLTableElement,
    bodyTable: HTMLTableElement,
    scrollContainer: HTMLElement,
  ): void {
    if (TableColumnSync.syncing) return
    TableColumnSync.syncing = true
    try {
      TableColumnSync.syncColumnWidthsInner(headerTable, bodyTable, scrollContainer)
    } finally {
      TableColumnSync.syncing = false
    }
  }

  private static syncColumnWidthsInner(
    headerTable: HTMLTableElement,
    bodyTable: HTMLTableElement,
    scrollContainer: HTMLElement,
  ): void {
    const headerCells = Array.from(headerTable.querySelectorAll("tr:first-child th, tr:first-child td")) as HTMLElement[]
    if (headerCells.length === 0) return

    const bodyRows = Array.from(bodyTable.querySelectorAll("tbody tr"))
    const sampleRows = bodyRows.slice(0, 50)
    const measureCanvas = document.createElement("canvas")
    const measureCtx = measureCanvas.getContext("2d")
    const widths = new Array<number>(headerCells.length).fill(0)
    const hasContent = new Array<boolean>(headerCells.length).fill(false)

    const accumulateCell = (cell: HTMLElement, index: number) => {
      const text = TableColumnSync.getCellText(cell)
      if (text.length > 0) hasContent[index] = true
      const preferredWidth = TableColumnSync.measureCellPreferredWidth(cell, measureCtx)
      if (preferredWidth > widths[index]) widths[index] = preferredWidth
    }

    for (let i = 0; i < headerCells.length; i++) {
      accumulateCell(headerCells[i], i)
    }

    for (const row of sampleRows) {
      const rowCells = Array.from(row.querySelectorAll("th, td")) as HTMLElement[]
      const maxLength = Math.min(rowCells.length, widths.length)
      for (let i = 0; i < maxLength; i++) {
        accumulateCell(rowCells[i], i)
      }
    }

    for (let i = 0; i < widths.length; i++) {
      if (!hasContent[i]) {
        widths[i] = 24
        continue
      }
      widths[i] = Math.min(560, Math.max(72, widths[i]))
    }

    TableColumnSync.applyColgroup(headerTable, widths)
    TableColumnSync.applyColgroup(bodyTable, widths)

    const totalWidth = widths.reduce((sum, current) => sum + current, 0)
    const bodyViewportWidth = scrollContainer.clientWidth
    const finalWidth = Math.max(totalWidth, bodyViewportWidth)
    const finalWidthPx = `${finalWidth}px`
    headerTable.style.width = finalWidthPx
    headerTable.style.minWidth = finalWidthPx
    bodyTable.style.width = finalWidthPx
    bodyTable.style.minWidth = finalWidthPx
  }
}
