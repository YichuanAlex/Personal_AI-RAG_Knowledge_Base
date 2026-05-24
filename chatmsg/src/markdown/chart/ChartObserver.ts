import type { ChartType } from "./chart-types"
import type { ChartQueueContext } from "./ChartQueue"

export interface ChartObserverContext extends ChartQueueContext {
  scheduleRenderQueue(): void
}

function createContainerObserverImpl(m: ChartObserverContext): MutationObserver {
  return new MutationObserver((_mutations, observer) => {
    const newContainers: HTMLElement[] = []
    const updatedContainers: HTMLElement[] = []
    for (const mutation of observer.takeRecords()) {
      for (const node of mutation.addedNodes) {
        if (node instanceof HTMLElement && node.classList.contains("markdown-chart-container")) {
          newContainers.push(node)
        }
      }
      if (mutation.type === "attributes" && mutation.target instanceof HTMLElement) {
        if (mutation.target.classList.contains("markdown-chart-container")) {
          if (
            mutation.attributeName === "data-chart-data" ||
            mutation.attributeName === "data-chart-incomplete" ||
            mutation.attributeName === "data-chart-empty"
          ) {
            updatedContainers.push(mutation.target)
          } else if (mutation.attributeName === "data-chart-trigger") {
            newContainers.push(mutation.target)
          }
        }
      }
      if (mutation.type === "childList") {
        for (const node of mutation.addedNodes) {
          if (node instanceof HTMLElement) {
            const containers = node.querySelectorAll?.(".markdown-chart-container")
            containers?.forEach((c) => {
              if (c instanceof HTMLElement) newContainers.push(c)
            })
          }
        }
      }
    }
    const uniqueNewContainers = Array.from(new Set(newContainers))
    const uniqueUpdatedContainers = Array.from(new Set(updatedContainers))
    for (const container of uniqueNewContainers) {
      if (!container.isConnected) continue
      const chartId = container.getAttribute("data-chart-id")
      if (!chartId || m.charts.has(chartId)) continue
      const chartType = container.getAttribute("data-chart-type")
      const chartDataAttr = container.getAttribute("data-chart-data")
      const incomplete = container.getAttribute("data-chart-incomplete") === "true"
      const hasChartElement = container.querySelector("div[style*='height: 400px']")
      const isHistoricalChart = !hasChartElement && chartDataAttr && !incomplete && chartType
      const isComplete = chartType && chartDataAttr && m.isChartDataComplete(chartDataAttr, chartType as ChartType)
      if ((isHistoricalChart || isComplete) && chartType && chartDataAttr) {
        console.log(`[Chart] MutationObserver: 检测到${isHistoricalChart ? "历史会话" : "数据完整"}图表 ${chartId}，直接渲染`)
        m.renderChart(container).catch((e) => console.error(`[Chart] MutationObserver: 图表 ${chartId} 渲染失败:`, e))
        continue
      }
      if (!isComplete && !isHistoricalChart && !m.renderQueue.includes(container)) {
        m.renderQueue.push(container)
      }
    }
    for (const container of uniqueUpdatedContainers) {
      if (!container.isConnected) continue
      const chartId = container.getAttribute("data-chart-id")
      if (!chartId || m.charts.has(chartId)) continue
      const chartType = container.getAttribute("data-chart-type")
      const chartDataAttr = container.getAttribute("data-chart-data")
      const incomplete = container.getAttribute("data-chart-incomplete") === "true"
      const hasChartElement = container.querySelector("div[style*='height: 400px']")
      const isHistoricalChart = !hasChartElement && chartDataAttr && !incomplete && chartType
      const isComplete = chartType && chartDataAttr && m.isChartDataComplete(chartDataAttr, chartType as ChartType)
      if (!isComplete && !isHistoricalChart) {
        m.ensureLoadingSpinner(container)
      } else {
        if ((isHistoricalChart || isComplete) && chartType && chartDataAttr) {
          console.log(`[Chart] MutationObserver: 检测到${isHistoricalChart ? "历史会话" : "数据完整"}图表 ${chartId}，直接渲染`)
          m.renderChart(container).catch((e) => console.error(`[Chart] MutationObserver: 图表 ${chartId} 渲染失败:`, e))
          continue
        }
      }
      if (!isComplete && !isHistoricalChart && !m.renderQueue.includes(container)) {
        m.renderQueue.push(container)
      }
    }
    if (m.renderQueue.length > 0) m.scheduleRenderQueue()
  })
}

/**
 * 图表容器观察器门面
 *
 * 负责统一创建图表容器的 MutationObserver。
 *
 * 核心功能：
 * - 监听新增/更新图表容器
 * - 判定图表是否可立即渲染
 * - 对未就绪图表入队等待
 */
export class ChartObserver {
  /**
   * 创建图表容器观察器
   *
   * @param m - 观察器上下文
   * @returns MutationObserver 实例
   */
  static createContainerObserver(m: ChartObserverContext): MutationObserver {
    return createContainerObserverImpl(m)
  }
}
