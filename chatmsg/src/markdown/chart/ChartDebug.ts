import type { ChartInstance } from "./chart-types"

export interface ChartDebugContext {
  charts: Map<string, ChartInstance>
  renderQueue: HTMLElement[]
  isRendering: boolean
  renderQueueScheduled: boolean
  renderChart(container: HTMLElement): Promise<void>
  releaseLoadingSpinner(container: HTMLElement): void
  createChartError(message: string): HTMLElement
  decodeChartData(chartData: string): string
}

async function emergencyFixImpl(m: ChartDebugContext): Promise<void> {
  console.log("=== 紧急修复：强制渲染所有历史会话图表 ===")
  const containers = Array.from(document.querySelectorAll(".markdown-chart-container"))
  console.log(`找到 ${containers.length} 个图表容器`)
  const historicalCharts: HTMLElement[] = []
  for (const container of containers) {
    if (!(container instanceof HTMLElement)) continue
    const chartId = container.getAttribute("data-chart-id") || `chart-${Math.random().toString(36).substr(2, 9)}`
    if (!container.getAttribute("data-chart-id")) container.setAttribute("data-chart-id", chartId)
    if (!container.isConnected) continue
    if (m.charts.has(chartId)) {
      if (container.querySelector("div[style*='height: 400px']")) continue
    }
    const chartDataAttr = container.getAttribute("data-chart-data")
    const hasChartElement = container.querySelector("div[style*='height: 400px']")
    if (!hasChartElement && chartDataAttr && chartDataAttr.length > 50 && container.getAttribute("data-chart-type")) {
      historicalCharts.push(container)
    }
  }
  console.log(`需要渲染的历史会话图表: ${historicalCharts.length} 个`)
  if (historicalCharts.length === 0) {
    console.log("没有需要渲染的图表")
    return
  }
  m.renderQueue.length = 0
  m.isRendering = false
  m.renderQueueScheduled = false
  for (let i = 0; i < historicalCharts.length; i++) {
    const container = historicalCharts[i]
    const chartId = container.getAttribute("data-chart-id")
    try {
      console.log(`[紧急修复] 渲染图表 ${i + 1}/${historicalCharts.length}: ${chartId}`)
      m.releaseLoadingSpinner(container)
      const error = container.querySelector('[data-chart-error="true"]')
      if (error) error.remove()
      const oldChart = container.querySelector("div[style*='height: 400px']")
      if (oldChart) oldChart.remove()
      await m.renderChart(container)
      console.log(`[紧急修复] ✓ 图表 ${chartId} 渲染成功`)
      const chartDiv = container.querySelector("div[style*='height: 400px']")
      if (chartDiv) {
        const rect = chartDiv.getBoundingClientRect()
        console.log(`[紧急修复] ✓ 图表 ${chartId} DOM验证成功，大小: ${rect.width}x${rect.height}`)
      } else {
        console.error(`[紧急修复] ✗ 图表 ${chartId} DOM验证失败！`)
      }
      if (i < historicalCharts.length - 1) await new Promise((r) => setTimeout(r, 150))
    } catch (e) {
      console.error(`[紧急修复] ✗ 图表 ${chartId} 渲染失败:`, e)
    }
  }
  console.log("=== 紧急修复完成 ===")
}

async function testRenderFirstImpl(m: { renderChart(container: HTMLElement): Promise<void> }): Promise<void> {
  console.log("=== 最简单测试：直接渲染第一个图表 ===")
  const containers = Array.from(document.querySelectorAll(".markdown-chart-container"))
  console.log(`找到 ${containers.length} 个图表容器`)
  if (containers.length === 0) {
    console.error("❌ 没有找到任何图表容器！")
    return
  }
  const firstContainer = containers[0] as HTMLElement
  if (!firstContainer) {
    console.error("❌ 第一个容器不是 HTMLElement")
    return
  }
  const chartId = firstContainer.getAttribute("data-chart-id") || "test-chart"
  const chartType = firstContainer.getAttribute("data-chart-type")
  const chartData = firstContainer.getAttribute("data-chart-data") || ""
  console.log("容器信息:", { id: chartId, type: chartType, dataLength: chartData.length, hasChartElement: !!firstContainer.querySelector("div[style*='height: 400px']") })
  if (!chartType) {
    console.error("❌ 缺少 chart-type")
    return
  }
  if (!chartData || chartData.length < 10) {
    console.error("❌ 数据太短或为空")
    return
  }
  console.log("开始渲染...")
  try {
    await m.renderChart(firstContainer)
    console.log("✅ 渲染完成！")
    const chartDiv = firstContainer.querySelector("div[style*='height: 400px']")
    if (chartDiv) {
      const rect = chartDiv.getBoundingClientRect()
      console.log(`✅ 图表位置: (${rect.left}, ${rect.top}), 大小: ${rect.width}x${rect.height}`)
    } else {
      console.error("❌ 图表元素未找到！")
    }
  } catch (e) {
    console.error("❌ 渲染失败:", e)
  }
  console.log("=== 测试完成 ===")
}

function debugHistoricalChartsImpl(m: ChartDebugContext): void {
  console.log("=== 开始验证历史会话图表 ===")
  const containers = Array.from(document.querySelectorAll(".markdown-chart-container"))
  console.log(`1. 找到 ${containers.length} 个图表容器`)
  const historicalCharts: Array<{ id: string; type: string; dataLength: number; hasChartElement: boolean; isConnected: boolean; dataPreview: string; canParse: boolean }> = []
  for (const container of containers) {
    if (!(container instanceof HTMLElement)) continue
    const chartId = container.getAttribute("data-chart-id") || "无ID"
    const chartType = container.getAttribute("data-chart-type") || "无类型"
    const chartData = container.getAttribute("data-chart-data") || ""
    const hasChartElement = !!container.querySelector("div[style*='height: 400px']")
    let canParse = false
    let dataPreview = ""
    try {
      const decoded = m.decodeChartData(chartData)
      dataPreview = decoded.substring(0, 100)
      const parsed = JSON.parse(decoded)
      canParse = !!parsed && (!!parsed.labels || !!parsed.datasets)
    } catch (e) {
      dataPreview = `解析失败: ${e instanceof Error ? e.message : String(e)}`
    }
    historicalCharts.push({ id: chartId, type: chartType, dataLength: chartData.length, hasChartElement, isConnected: container.isConnected, dataPreview, canParse })
  }
  console.log("2. 图表容器详情:", historicalCharts)
  const chartsWithoutElement = historicalCharts.filter((c) => !c.hasChartElement && c.dataLength > 50)
  console.log(`3. 需要渲染的图表（无图表元素但有数据）: ${chartsWithoutElement.length} 个`)
  console.log("   详情:", chartsWithoutElement)
  console.log(`4. 当前渲染队列长度: ${m.renderQueue.length}`)
  console.log(`5. 已渲染的图表数量: ${m.charts.size}`)
  console.log("   已渲染的图表ID:", Array.from(m.charts.keys()))
  if (chartsWithoutElement.length > 0) {
    const firstChart = chartsWithoutElement[0]
    const container = Array.from(document.querySelectorAll(".markdown-chart-container")).find(
      (c) => c instanceof HTMLElement && c.getAttribute("data-chart-id") === firstChart.id
    ) as HTMLElement | undefined
    if (container) {
      console.log(`6. 尝试手动渲染第一个图表: ${firstChart.id}`)
      m.renderChart(container)
        .then(() => {
          console.log(`   ✓ 手动渲染成功: ${firstChart.id}`)
          console.log(`   ✓ 图表元素存在: ${!!container.querySelector("div[style*='height: 400px']")}`)
        })
        .catch((e) => console.error(`   ✗ 手动渲染失败: ${firstChart.id}`, e))
    }
  }
  console.log("=== 验证完成 ===")
}

/**
 * 图表调试门面
 *
 * 负责统一暴露图表调试与故障恢复入口。
 *
 * 核心功能：
 * - 紧急修复历史图表渲染
 * - 最小化渲染链路验证
 * - 历史图表状态诊断
 */
export class ChartDebug {
  /**
   * 执行历史图表紧急修复
   *
   * @param m - 调试上下文
   * @returns 修复任务 Promise
   */
  static emergencyFix(m: ChartDebugContext): Promise<void> {
    // 统一从门面入口执行，便于后续注入调试开关与埋点
    return emergencyFixImpl(m)
  }

  /**
   * 运行首图渲染最小测试
   *
   * @param m - 渲染函数上下文
   * @returns 测试任务 Promise
   */
  static testRenderFirst(m: { renderChart(container: HTMLElement): Promise<void> }): Promise<void> {
    return testRenderFirstImpl(m)
  }

  /**
   * 打印历史图表调试信息
   *
   * @param m - 调试上下文
   */
  static debugHistoricalCharts(m: ChartDebugContext): void {
    debugHistoricalChartsImpl(m)
  }
}
