import type { ChartData, ChartInstance, ChartType } from "./chart-types"
import { ChartRenderSteps } from "./ChartRenderSteps"

export interface ChartRenderContext {
  charts: Map<string, ChartInstance>
  observers: Map<string, MutationObserver>
  timeoutTimers: Map<string, ReturnType<typeof setTimeout>>
  loadEChartsModule(): Promise<any>
  parseChartData(chartData: string): { data: ChartData | null; decoded: string; partial: boolean }
  decodeChartData(chartData: string): string
  isChartDataComplete(chartData: string, chartType: ChartType): boolean
  createLoadingSpinner(): HTMLElement
  ensureLoadingSpinner(container: HTMLElement): void
  releaseLoadingSpinner(container: HTMLElement): void
  createChartError(message: string): HTMLElement
  waitSpinnerMinDuration(container: HTMLElement): Promise<void>
  chartOption(chartType: ChartType, data: ChartData, isDark: boolean, textColor: string, gridColor: string, colorPalette: string[], defaultColor: string): any
  finished(chart: any): Promise<void>
  paint(): Promise<void>
  renderChart(container: HTMLElement): Promise<void>
}

async function renderChartImpl(m: ChartRenderContext, container: HTMLElement): Promise<void> {
  const chartType = container.getAttribute("data-chart-type") as ChartType | null
  const chartDataAttr = container.getAttribute("data-chart-data")
  const chartId = container.getAttribute("data-chart-id")
  if (!chartType || !chartId) {
    console.log(`[Chart] renderChart: 缺少必要属性，chartType: ${chartType}, chartId: ${chartId}`)
    return
  }
  console.log(`[Chart] renderChart: 开始渲染图表 ${chartId}, 类型: ${chartType}, 数据长度: ${chartDataAttr?.length || 0}`)
  const existing = m.charts.get(chartId)
  if (await ChartRenderSteps.tryIncrementalUpdate(m, container, chartId, chartType, chartDataAttr, existing)) return
  const incomplete = container.getAttribute("data-chart-incomplete") === "true"
  const hasChartElement = container.querySelector("div[style*='height: 400px']")
  const isHistoricalChart = !hasChartElement && chartDataAttr && !incomplete && chartType
  const isDataComplete = chartDataAttr && m.isChartDataComplete(chartDataAttr, chartType)
  if (!isHistoricalChart && (!chartDataAttr || !isDataComplete)) {
    ChartRenderSteps.setupIncompleteSpinnerAndObserver(m, container, chartId, chartType)
    return
  }
  await ChartRenderSteps.prepareForFullRender(m, container, chartId)
  try {
    const { option, build } = ChartRenderSteps.parseDataAndBuildOption(m, chartId, chartType, chartDataAttr!)
    const existingNow = m.charts.get(chartId)
    if (existingNow) {
      m.releaseLoadingSpinner(container)
      await ChartRenderSteps.applyOptionToExisting(m, existingNow, option, chartId, chartDataAttr!)
      return
    }
    await ChartRenderSteps.mountNewChart(m, container, chartId, chartDataAttr!, option, build)
  } catch (error) {
    ChartRenderSteps.handleRenderChartError(m, container, chartId, error)
  }
}

/**
 * 图表渲染门面
 *
 * 负责统一暴露图表容器渲染入口。
 *
 * 核心功能：
 * - 调度增量更新与全量渲染
 * - 处理不完整数据等待与错误回退
 */
export class ChartRender {
  /**
   * 渲染单个图表容器
   *
   * @param m - 渲染上下文
   * @param container - 图表容器
   * @returns 渲染任务 Promise
   */
  static renderChart(m: ChartRenderContext, container: HTMLElement): Promise<void> {
    // 统一从门面入口触发，方便后续在此层增加性能埋点
    return renderChartImpl(m, container)
  }
}
