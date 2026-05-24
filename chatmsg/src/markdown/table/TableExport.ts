// @ts-nocheck
/**
 * Markdown 表格导出（Excel / PDF）
 *
 * 将 DOM 表格转为二维文本数组，并调用 xlsx / jspdf 输出文件。
 */
export class TableExport {
  /**
   * 将表格单元格文本导出为二维数组（按 tr / th,td 顺序）
   *
   * @param table - 源表格
   */
  static tableToArray(table: HTMLTableElement): string[][] {
    const rows: string[][] = []
    const trs = table.querySelectorAll("tr")
    for (const tr of trs) {
      const row: string[] = []
      const cells = tr.querySelectorAll("th, td")
      for (const cell of cells) {
        row.push(cell.textContent?.trim() || "")
      }
      rows.push(row)
    }
    return rows
  }

  /**
   * 导出为 .xlsx
   *
   * @param table - 源表格
   * @param filename - 文件名，默认 table.xlsx
   */
  static async exportToExcel(table: HTMLTableElement, filename: string = "table.xlsx"): Promise<void> {
    const XLSX = await import("xlsx")
    const data = TableExport.tableToArray(table)
    const ws = XLSX.utils.aoa_to_sheet(data)
    const wb = XLSX.utils.book_new()
    XLSX.utils.book_append_sheet(wb, ws, "Sheet1")
    XLSX.writeFile(wb, filename)
  }

  /**
   * 导出为 PDF（含中文时尝试注册中文字体）
   *
   * @param table - 源表格
   * @param filename - 文件名，默认 table.pdf
   */
  static async exportToPDF(table: HTMLTableElement, filename: string = "table.pdf"): Promise<void> {
    const jsPDF = (await import("jspdf")).default
    const autoTable = (await import("jspdf-autotable")).default
    const { registerChineseFont, CHINESE_FONT_NAME } = await import("../../widget/pdf-chinese-font/pdf-chinese-font")

    const doc = new jsPDF()
    const data = TableExport.tableToArray(table)
    const headers = data[0] || []
    const rows = data.slice(1)

    const hasChinese = (text: string) => /[\u4e00-\u9fa5]/.test(text)
    const allText = [...headers, ...rows.flat()].join("")
    const needsChineseFont = hasChinese(allText)

    let useChineseFont = false
    if (needsChineseFont) {
      useChineseFont = await registerChineseFont(doc)
      if (!useChineseFont) {
        console.warn("Chinese font not available, PDF may show garbled text for Chinese characters")
      }
    }

    autoTable(doc, {
      head: [headers],
      body: rows,
      styles: {
        fontSize: 8,
        font: useChineseFont ? CHINESE_FONT_NAME : "helvetica",
      },
      headStyles: {
        fillColor: [66, 66, 66],
        font: useChineseFont ? CHINESE_FONT_NAME : "helvetica",
        fontStyle: "bold",
      },
      alternateRowStyles: {
        fillColor: [245, 245, 245],
      },
      margin: { top: 10 },
    })

    doc.save(filename)
  }
}
