import type { ChartType } from "./chart-types"
import type { ChartQueueContext } from "./ChartQueue"

async function processRenderQueueImpl(m: ChartQueueContext): Promise<void> {
  if (m.isRendering) return
  if (m.renderQueue.length === 0) return
  m.isRendering = true
  try {
    const historicalCharts: HTMLElement[] = []
    const currentQueue = [...m.renderQueue]
    m.renderQueue.length = 0
    for (const container of currentQueue) {
      if (!container?.isConnected) continue
      const chartDataAttr = container.getAttribute("data-chart-data")
      const incomplete = container.getAttribute("data-chart-incomplete") === "true"
      const hasChartElement = container.querySelector("div[style*='height: 400px']")
      const isHistoricalChart = !hasChartElement && chartDataAttr && !incomplete && container.getAttribute("data-chart-type")
      if (isHistoricalChart) historicalCharts.push(container)
      else m.renderQueue.push(container)
    }
    m.renderQueue = [...historicalCharts, ...m.renderQueue]
    while (m.renderQueue.length > 0) {
      const readyCharts: HTMLElement[] = []
      const remainingQueue: HTMLElement[] = []
      for (const container of m.renderQueue) {
        if (!container?.isConnected) continue
        const chartId = container.getAttribute("data-chart-id")
        if (!chartId) continue
        if (m.charts.has(chartId)) {
          const hasChartElement = container.querySelector("div[style*='height: 400px']")
          if (hasChartElement) continue
          const existing = m.charts.get(chartId)
          if (existing) {
            console.log(`[Chart] 容器 ${chartId} 有实例但无图表元素，清理旧实例`)
            if (existing.chart) existing.chart.dispose()
            if (existing.resizeObserver) existing.resizeObserver.disconnect()
            m.charts.delete(chartId)
          }
        }
        const chartType = container.getAttribute("data-chart-type")
        const chartDataAttr = container.getAttribute("data-chart-data")
        const incomplete = container.getAttribute("data-chart-incomplete") === "true"
        const hasChartElement = container.querySelector("div[style*='height: 400px']")
        const isHistoricalChart = !hasChartElement && chartDataAttr && !incomplete && chartType
        const isReady = isHistoricalChart ? !!(chartDataAttr && chartType) : !!(chartDataAttr && chartType && m.isChartDataComplete(chartDataAttr, chartType as ChartType))
        if (isReady) readyCharts.push(container)
        else remainingQueue.push(container)
      }
      m.renderQueue = remainingQueue
      if (readyCharts.length === 0) {
        console.log(`[Chart] 队列中暂无就绪的图表，等待数据更新，队列长度: ${m.renderQueue.length}`)
        break
      }
      console.log(`[Chart] 本轮找到 ${readyCharts.length} 个就绪的图表，开始顺序渲染`)
      for (let i = 0; i < readyCharts.length; i++) {
        const container = readyCharts[i]
        const chartId = container.getAttribute("data-chart-id")
        if (!chartId) continue
        const chartDataAttr = container.getAttribute("data-chart-data")
        const incomplete = container.getAttribute("data-chart-incomplete") === "true"
        const hasChartElement = container.querySelector("div[style*='height: 400px']")
        const isHistoricalChart = !hasChartElement && chartDataAttr && !incomplete && container.getAttribute("data-chart-type")
        try {
          console.log(`[Chart] 渲染图表 ${i + 1}/${readyCharts.length}: ${chartId}`)
          await m.renderChart(container)
          console.log(`[Chart] 图表 ${chartId} 渲染完成`)
          const chartDiv = container.querySelector("div[style*='height: 400px']")
          if (!chartDiv) console.error(`[Chart] 警告：图表 ${chartId} 渲染后DOM中找不到图表元素！`)
          else console.log(`[Chart] 图表 ${chartId} DOM验证：存在=${!!chartDiv}, 可见=${chartDiv.getBoundingClientRect().width > 0 && chartDiv.getBoundingClientRect().height > 0}`)
        } catch (renderError) {
          console.error(`[Chart] 队列渲染失败: ${chartId}`, { error: renderError })
          m.releaseLoadingSpinner(container)
          container.appendChild(m.createChartError(renderError instanceof Error ? renderError.message : String(renderError)))
        }
        await m.paint()
        if (i < readyCharts.length - 1) await new Promise((r) => setTimeout(r, isHistoricalChart ? 50 : 200))
      }
      console.log(`[Chart] 本轮渲染完成，队列剩余: ${m.renderQueue.length}`)
    }
  } finally {
    m.isRendering = false
    m.renderQueueScheduled = false
  }
}

/**
 * 图表渲染队列执行器
 *
 * 负责按顺序消费渲染队列并执行实际渲染。
 *
 * 核心功能：
 * - 队列就绪项筛选
 * - 顺序渲染与节流
 * - 渲染失败兜底展示
 */
export class ChartQueueRun {
  /**
   * 处理渲染队列
   *
   * @param m - 队列上下文
   * @returns 处理任务 Promise
   */
  static processRenderQueue(m: ChartQueueContext): Promise<void> {
    // 统一通过门面调度队列执行，后续可在该层接入性能指标
    return processRenderQueueImpl(m)
  }
}
