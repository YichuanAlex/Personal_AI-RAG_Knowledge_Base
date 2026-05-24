import { type Chart, type ChartType } from "./Chart"

/**
 * morphdom 之后与 Chart 实例相关的 DOM 同步
 *
 * 补 loading、转换误识别代码块、触发 setup/process 管线。
 */
export class PostMorphCharts {
  /**
   * 为未完成数据的图表容器挂上 loading（两轮以覆盖 convert 前后）
   */
  static ensureChartSpinners(container: HTMLElement, chart: Chart): void {
    const markedChartContainers = container.querySelectorAll(".markdown-chart-container")
    for (const containerEl of markedChartContainers) {
      if (containerEl instanceof HTMLElement) {
        const chartType = containerEl.getAttribute("data-chart-type")
        const chartDataAttr = containerEl.getAttribute("data-chart-data")
        const isEmpty = containerEl.getAttribute("data-chart-empty") === "true"
        const isIncomplete = containerEl.getAttribute("data-chart-incomplete") === "true"

        if (
          isEmpty ||
          isIncomplete ||
          (chartType && (!chartDataAttr || !chart.isChartDataComplete(chartDataAttr, chartType as ChartType)))
        ) {
          chart.ensureLoadingSpinner(containerEl)
        }
      }
    }

    chart.convertChartCodeBlocks(container)

    const allChartContainersAfterConvert = container.querySelectorAll(".markdown-chart-container")
    for (const containerEl of allChartContainersAfterConvert) {
      if (containerEl instanceof HTMLElement) {
        const chartType = containerEl.getAttribute("data-chart-type")
        const chartDataAttr = containerEl.getAttribute("data-chart-data")
        const isEmpty = containerEl.getAttribute("data-chart-empty") === "true"

        if (
          isEmpty ||
          (chartType && (!chartDataAttr || !chart.isChartDataComplete(chartDataAttr, chartType as ChartType)))
        ) {
          chart.ensureLoadingSpinner(containerEl)
        }
      }
    }
  }

  /**
   * 异步：必要时重新 chart.setup，并 processContainers
   */
  static runChartPipeline(input: {
    container: HTMLDivElement
    chart: Chart
    sink: { lastRoot: HTMLDivElement | null; cleanup?: () => void }
    setupCharts: (chart: Chart, root: HTMLDivElement) => Promise<() => void>
  }): void {
    const { container, chart, sink, setupCharts } = input
    void (async () => {
      if (container !== sink.lastRoot) {
        sink.cleanup?.()
        sink.cleanup = await setupCharts(chart, container)
        sink.lastRoot = container
      }
      await chart.processContainers(container)
    })()
  }
}
