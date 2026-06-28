import type { TableLabels } from "../core/markdown-types"
import { TableSplitLayout } from "./TableSplitLayout"

type CompactInput = {
  parent: HTMLElement
  table: HTMLTableElement
  tableId: string
  labels: TableLabels
  headerRow: HTMLTableRowElement
}

/**
 * 小表轻量布局（历史 compact 模式标识，实际已统一走 TableSplitLayout）
 */
export class TableCompactLayout {
  static readonly MODE = "compact"

  /**
   * 将裸 table 包进 markdown-table 壳（统一走 full 拆分布局 + 常驻顶栏工具栏）
   */
  static mount(input: CompactInput): void {
    TableSplitLayout.mount({
      parent: input.parent,
      table: input.table,
      tableId: input.tableId,
      labels: input.labels,
      headerRow: input.headerRow,
    })
  }
}
