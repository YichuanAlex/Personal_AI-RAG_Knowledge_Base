import type { ChartInstance, ChartRenderMode, ChartType } from "./chart-types"
import { ChartQueueRun } from "./ChartQueueRun"

export interface ChartQueueContext {
  charts: Map<string, ChartInstance>
  renderQueue: HTMLElement[]
  isRendering: boolean
  renderQueueScheduled: boolean
  chartRenderMode: ChartRenderMode
  renderChart(container: HTMLElement): Promise<void>
  createLoadingSpinner(): HTMLElement
  ensureLoadingSpinner(container: HTMLElement): void
  releaseLoadingSpinner(container: HTMLElement): void
  createChartError(message: string): HTMLElement
  isChartDataComplete(chartData: string, chartType: ChartType): boolean
  decodeChartData(chartData: string): string
  shouldSkipContainerForRender(container: HTMLElement, chartId: string): boolean
  paint(): Promise<void>
}

async function processChartContainersImpl(m: ChartQueueContext, root: HTMLDivElement): Promise<void> {
  const directRenderCharts: HTMLElement[] = []
  const chartContainers = Array.from(root.querySelectorAll(".markdown-chart-container"))
  // console.log(`[Chart] 找到 ${chartContainers.length} 个图表容器`)
  const sortedContainers = chartContainers.sort((a, b) => {
    const position = a.compareDocumentPosition(b)
    if (position & Node.DOCUMENT_POSITION_FOLLOWING) return -1
    if (position & Node.DOCUMENT_POSITION_PRECEDING) return 1
    return 0
  })
  for (const container of sortedContainers) {
    if (!(container instanceof HTMLElement)) continue
    let chartId = container.getAttribute("data-chart-id")
    if (!chartId) {
      chartId = `chart-${Math.random().toString(36).substr(2, 9)}`
      container.setAttribute("data-chart-id", chartId)
    }
    if (!container.isConnected) {
      console.log(`[Chart] 容器 ${chartId} 未连接到 DOM，跳过`)
      continue
    }
    const existingChartDiv = container.querySelector("div[style*='height: 400px']")
    const chartType = container.getAttribute("data-chart-type")
    const chartDataAttr = container.getAttribute("data-chart-data")
    const incomplete = container.getAttribute("data-chart-incomplete") === "true"
    // 已有图表元素但无实例：可能是 Chart 重建（如 Markdown 重渲染）。若数据完整则保留图表，避免会话结束后重复渲染
    if (existingChartDiv && !m.charts.has(chartId)) {
      if (chartType && chartDataAttr && !incomplete && m.isChartDataComplete(chartDataAttr, chartType as ChartType)) {
        console.log(`[Chart] 容器 ${chartId} 已有渲染图表且数据完整，跳过（避免重复渲染）`)
        continue
      }
      console.log(`[Chart] 容器 ${chartId} 有图表元素但无实例，移除旧元素`)
      existingChartDiv.remove()
    }
    const existingError = container.querySelector('[data-chart-error="true"]')
    if (existingError && !m.charts.has(chartId)) {
      console.log(`[Chart] 容器 ${chartId} 有错误元素，移除`)
      existingError.remove()
    }
    if (m.charts.has(chartId)) {
      const existing = m.charts.get(chartId)
      const hasChartElement = container.querySelector("div[style*='height: 400px']")
      // 已有渲染图表：会话结束后无需检查数据变化或重新生成，MutationObserver 会处理真实数据变更
      if (existing && hasChartElement) {
        console.log(`[Chart] 容器 ${chartId} 已渲染，跳过`)
        continue
      }
      // 仅当 DOM 中已无图表元素时再 dispose（例如被移除了）
      if (existing && !hasChartElement) {
        console.log(`[Chart] 容器 ${chartId} 有实例但无图表元素，清理旧实例`)
        if (existing.chart) existing.chart.dispose()
        if (existing.resizeObserver) existing.resizeObserver.disconnect()
        m.charts.delete(chartId)
      }
    }
    const isEmpty = container.getAttribute("data-chart-empty") === "true"
    let isComplete = false
    if (!incomplete && chartType && chartDataAttr) {
      try {
        isComplete = m.isChartDataComplete(chartDataAttr, chartType as ChartType)
        if (!isComplete) {
          console.log(`[Chart] 容器 ${chartId} 数据不完整:`, { chartType, dataLength: chartDataAttr.length, isEmpty, incomplete, decoded: m.decodeChartData(chartDataAttr).substring(0, 100) })
        }
      } catch (e) {
        console.error(`[Chart] 容器 ${chartId} 数据检查失败:`, e)
      }
    }
    const hasChartElement = container.querySelector("div[style*='height: 400px']")
    const isHistoricalChart = !hasChartElement && chartDataAttr && !incomplete && chartType
    if (isHistoricalChart) {
      if (m.chartRenderMode === "immediate") {
        console.log(`[Chart] 历史会话图表 ${chartId}，直接渲染（不走直接队列）`)
        if (m.shouldSkipContainerForRender(container, chartId)) continue
        try {
          await m.renderChart(container)
        } catch (e) {
          console.error(`[Chart] 图表 ${chartId} 渲染失败:`, e)
          container.appendChild(m.createChartError(e instanceof Error ? e.message : String(e)))
        }
      } else {
        console.log(`[Chart] 历史会话图表 ${chartId}，加入直接渲染列表`)
        directRenderCharts.push(container)
      }
      continue
    }
    if (!isComplete && !isHistoricalChart) {
      if (isEmpty || incomplete || !chartDataAttr || (chartType && chartDataAttr && !m.isChartDataComplete(chartDataAttr, chartType as ChartType))) {
        m.ensureLoadingSpinner(container)
      }
      if (!m.renderQueue.includes(container)) {
        m.renderQueue.push(container)
        console.log(`[Chart] 容器 ${chartId} 数据不完整，加入队列等待，队列长度: ${m.renderQueue.length}`)
      }
    } else {
      if (m.chartRenderMode === "immediate") {
        console.log(`[Chart] 数据完整的图表 ${chartId}，直接渲染（不走直接队列）`)
        if (m.shouldSkipContainerForRender(container, chartId)) continue
        try {
          await m.renderChart(container)
        } catch (e) {
          console.error(`[Chart] 图表 ${chartId} 渲染失败:`, e)
          container.appendChild(m.createChartError(e instanceof Error ? e.message : String(e)))
        }
      } else {
        console.log(`[Chart] 数据完整的图表 ${chartId}，加入直接渲染列表`)
        directRenderCharts.push(container)
      }
    }
  }
  if (m.chartRenderMode === "directQueue" && directRenderCharts.length > 0) {
    console.log(`[Chart] 开始批量渲染 ${directRenderCharts.length} 个图表（历史会话和数据完整的）`)
    for (let i = 0; i < directRenderCharts.length; i++) {
      const container = directRenderCharts[i]
      if (!container?.isConnected) continue
      const chartId = container.getAttribute("data-chart-id")
      if (!chartId) continue
      if (m.charts.has(chartId)) {
        const hasChartElement = container.querySelector("div[style*='height: 400px']")
        if (hasChartElement) {
          console.log(`[Chart] 容器 ${chartId} 已渲染，跳过`)
          continue
        }
        const existing = m.charts.get(chartId)
        if (existing) {
          console.log(`[Chart] 容器 ${chartId} 有实例但无图表元素，清理旧实例`)
          if (existing.chart) existing.chart.dispose()
          if (existing.resizeObserver) existing.resizeObserver.disconnect()
          m.charts.delete(chartId)
        }
      }
      try {
        console.log(`[Chart] 渲染图表 ${i + 1}/${directRenderCharts.length}: ${chartId}`)
        await m.renderChart(container)
        console.log(`[Chart] 图表 ${chartId} 渲染成功`)
        if (i < directRenderCharts.length - 1) await new Promise((r) => setTimeout(r, 100))
      } catch (e) {
        console.error(`[Chart] 图表 ${chartId} 渲染失败:`, e)
        container.appendChild(m.createChartError(e instanceof Error ? e.message : String(e)))
      }
    }
    // console.log(`[Chart] 批量渲染完成`)
  }
  // console.log(`[Chart] 开始处理渲染队列，队列长度: ${m.renderQueue.length}`)
  if (m.renderQueue.length > 0) await ChartQueueRun.processRenderQueue(m)
}

function scheduleRenderQueueImpl(m: ChartQueueContext): void {
  if (m.isRendering || m.renderQueueScheduled) return
  if (m.renderQueue.length === 0) return
  m.renderQueueScheduled = true
  requestAnimationFrame(() => {
    void ChartQueueRun.processRenderQueue(m)
  })
}

/**
 * 图表容器扫描与渲染队列调度门面
 */
export class ChartQueue {
  static processChartContainers(m: ChartQueueContext, root: HTMLDivElement): Promise<void> {
    return processChartContainersImpl(m, root)
  }

  static scheduleRenderQueue(m: ChartQueueContext): void {
    scheduleRenderQueueImpl(m)
  }
}
