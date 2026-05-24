import { Chart } from "./Chart"

const chart = new Chart()

/**
 * Markdown 图表 marked 扩展（单例 Chart 上的 marked 插件）
 */
export class ChartExtension {
  /**
   * @returns 供 `marked.use(...)` 注册的扩展
   */
  static get() {
    return chart.getMarkedExtension()
  }
}
