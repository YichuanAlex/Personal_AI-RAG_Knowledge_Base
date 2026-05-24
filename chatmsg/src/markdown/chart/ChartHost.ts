import { Chart } from "./Chart"

/**
 * 每个 Markdown 根容器复用单个 Chart 实例
 *
 * 缓存 Chart、委托 setup 与 teardown。
 */
export class ChartHost {
  private static readonly chartCache = new WeakMap<HTMLDivElement, Chart>()

  /**
   * 获取或创建与根容器绑定的 Chart
   */
  static getOrCreate(root: HTMLDivElement): Chart {
    let m = ChartHost.chartCache.get(root)
    if (!m) {
      m = new Chart()
      ChartHost.chartCache.set(root, m)
    }
    return m
  }

  /**
   * 在容器上启用图表观察与渲染管线
   */
  static setupCharts(chart: Chart, root: HTMLDivElement): Promise<() => void> {
    return chart.setup(root)
  }
}
