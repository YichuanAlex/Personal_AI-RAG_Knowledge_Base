import type { ChartData, ChartInstance, ChartType } from "./chart-types"
import type { ChartRenderContext } from "./ChartRender"

async function tryIncrementalUpdateImpl(
  m: ChartRenderContext,
  container: HTMLElement,
  chartId: string,
  chartType: ChartType,
  chartDataAttr: string | null,
  existing: ChartInstance | undefined
): Promise<boolean> {
  if (!existing || !chartDataAttr || !m.isChartDataComplete(chartDataAttr, chartType)) return false
  if (existing.data === chartDataAttr) {
    console.log(`[Chart] renderChart: 图表 ${chartId} 数据未变化，跳过`)
    return true
  }
  m.releaseLoadingSpinner(container)
  const errorEl = container.querySelector('[data-chart-error="true"]')
  if (errorEl) errorEl.remove()
  const parsed = m.parseChartData(chartDataAttr)
  if (!parsed.data) {
    console.log(`[Chart] renderChart: 图表 ${chartId} 解析失败`)
    return true
  }
  try {
    const option = existing.build(parsed.data)
    existing.chart.setOption(option, { notMerge: true, lazyUpdate: true })
    await m.finished(existing.chart)
    await m.paint()
    existing.data = chartDataAttr
    console.log(`[Chart] renderChart: 图表 ${chartId} 增量更新成功`)
  } catch (e) {
    console.error(`图表增量更新失败: ${chartId}`, e)
  }
  return true
}

function setupIncompleteSpinnerAndObserverImpl(m: ChartRenderContext, container: HTMLElement, chartId: string, chartType: ChartType): void {
  m.ensureLoadingSpinner(container)
  if (m.observers.has(chartId)) return
  let debounceTimer: ReturnType<typeof setTimeout> | undefined
  const observer = new MutationObserver(async () => {
    if (debounceTimer) clearTimeout(debounceTimer)
    debounceTimer = setTimeout(async () => {
      const currentData = container.getAttribute("data-chart-data")
      if (!currentData || !m.isChartDataComplete(currentData, chartType)) return
      observer.disconnect()
      m.observers.delete(chartId)
      if (debounceTimer) clearTimeout(debounceTimer)
      const timeoutTimer = setTimeout(() => {
        if (!m.charts.has(chartId)) {
          const s = container.querySelector('[data-chart-loading="true"]')
          if (s) {
            m.releaseLoadingSpinner(container)
            container.appendChild(m.createChartError("图表数据已完整，但渲染超时。请检查数据格式是否正确。"))
          }
          m.timeoutTimers.delete(chartId)
        }
      }, 5000)
      m.timeoutTimers.set(chartId, timeoutTimer)
      await m.waitSpinnerMinDuration(container)
      // 不在此处移除 spinner，由 mountNewChart / applyOptionToExisting 在真正挂载图表时移除，避免解析失败时重新添加导致动画重置
      console.log(`[Chart] renderChart MutationObserver: 数据完整，直接渲染图表 ${chartId}`)
      m.renderChart(container).catch((e) => console.error(`[Chart] renderChart MutationObserver: 图表 ${chartId} 渲染失败:`, e))
    }, 100)
  })
  observer.observe(container, { attributes: true, attributeFilter: ["data-chart-data", "data-chart-incomplete"] })
  m.observers.set(chartId, observer)
}

async function prepareForFullRenderImpl(m: ChartRenderContext, container: HTMLElement, chartId: string): Promise<void> {
  await m.waitSpinnerMinDuration(container)
  // 不在这里移除 spinner：若随后 parse 失败会走 handleRenderChartError 并重新添加 spinner，导致动画反复重置
  const err = container.querySelector('[data-chart-error="true"]')
  if (err) err.remove()
  const obs = m.observers.get(chartId)
  if (obs) {
    obs.disconnect()
    m.observers.delete(chartId)
  }
}

function parseDataAndBuildOptionImpl(
  m: ChartRenderContext,
  chartId: string,
  chartType: ChartType,
  chartDataAttr: string
): { data: ChartData; option: any; build: (data: ChartData) => any } {
  console.log(`[Chart] renderChart: 解析图表数据 ${chartId}`)
  let data: ChartData
  try {
    const parsed = m.parseChartData(chartDataAttr)
    if (!parsed.data) {
      const decoded = m.decodeChartData(chartDataAttr)
      console.error(`[Chart] renderChart: 图表 ${chartId} 解析后数据为空，解码后长度: ${decoded.length}`)
      throw new Error(`流式 JSON 尚未形成有效结构：${decoded.substring(0, 120)}`)
    }
    data = parsed.data
  } catch (parseError) {
    const decoded = m.decodeChartData(chartDataAttr)
    const errorMsg = `JSON 解析失败: ${parseError instanceof Error ? parseError.message : String(parseError)}。数据: ${decoded.substring(0, 100)}`
    console.error(`[Chart] renderChart: 图表 ${chartId} 解析失败`, parseError)
    throw new Error(errorMsg)
  }
  console.log(`[Chart] renderChart: 图表 ${chartId} 解析成功，labels: ${data.labels?.length || 0}, datasets: ${data.datasets?.length || 0}`)
  const isDark = document.documentElement.classList.contains("dark") || getComputedStyle(document.documentElement).colorScheme === "dark"
  const textColor = isDark ? "rgba(255, 255, 255, 0.87)" : "rgba(0, 0, 0, 0.87)"
  const gridColor = isDark ? "rgba(255, 255, 255, 0.1)" : "rgba(0, 0, 0, 0.1)"
  const colorPalette = isDark
    ? ["#6366f1", "#22c55e", "#fb923c", "#ef4444", "#a855f7", "#3b82f6", "#ec4899", "#0ea5e9", "#fbbf24", "#10b981"]
    : ["#6366f1", "#22c55e", "#fb923c", "#ef4444", "#a855f7", "#3b82f6", "#ec4899", "#0ea5e9", "#fbbf24", "#10b981"]
  const defaultColor = "#6366f1"
  const build = (d: ChartData) => m.chartOption(chartType, d, isDark, textColor, gridColor, colorPalette, defaultColor)
  return { data, option: build(data), build }
}

async function applyOptionToExistingImpl(
  m: ChartRenderContext,
  existing: ChartInstance,
  option: any,
  chartId: string,
  chartDataAttr: string
): Promise<void> {
  existing.chart.setOption(option, { notMerge: true, lazyUpdate: true })
  await m.finished(existing.chart)
  await m.paint()
  existing.data = chartDataAttr
  if (m.timeoutTimers.has(chartId)) {
    clearTimeout(m.timeoutTimers.get(chartId)!)
    m.timeoutTimers.delete(chartId)
  }
}

async function mountNewChartImpl(
  m: ChartRenderContext,
  container: HTMLElement,
  chartId: string,
  chartDataAttr: string,
  option: any,
  build: (data: ChartData) => any
): Promise<void> {
  const echarts = await m.loadEChartsModule()
  if (!echarts?.init) throw new Error("ECharts 模块加载失败")
  if (!container.isConnected) throw new Error("图表容器已从DOM中移除")
  const existingChartDiv = container.querySelector("div[style*='height: 400px']")
  if (existingChartDiv) existingChartDiv.remove()
  m.releaseLoadingSpinner(container)
  const existingError = container.querySelector('[data-chart-error="true"]')
  if (existingError) existingError.remove()
  const chartDiv = document.createElement("div")
  chartDiv.style.width = "100%"
  chartDiv.style.height = "400px"
  container.appendChild(chartDiv)
  const chart = echarts.init(chartDiv)
  if (!chart) throw new Error("ECharts实例创建失败")
  console.log(`[Chart] renderChart: 图表 ${chartId} ECharts 实例创建成功，设置选项`)
  chart.setOption(option)
  await m.finished(chart)
  await m.paint()
  let chartDivInDOM = container.querySelector("div[style*='height: 400px']")
  if (!chartDivInDOM || chartDivInDOM !== chartDiv) {
    await new Promise((r) => requestAnimationFrame(r))
    chartDivInDOM = container.querySelector("div[style*='height: 400px']")
  }
  if (!chartDivInDOM || chartDivInDOM !== chartDiv) console.warn(`[Chart] renderChart: 图表 ${chartId} DOM 校验未通过，可能为短暂不同步，继续注册实例`)
  const rect = chartDiv.getBoundingClientRect()
  const isVisible =
    rect.width > 0 && rect.height > 0 && getComputedStyle(chartDiv).display !== "none" && getComputedStyle(container).display !== "none"
  if (!isVisible) console.warn(`[Chart] renderChart: 图表 ${chartId} 可能不可见，rect:`, rect)
  const resizeObserver = new ResizeObserver(() => chart.resize())
  resizeObserver.observe(chartDiv)
  m.charts.set(chartId, { chart, resizeObserver, data: chartDataAttr, build })
  console.log(`[Chart] renderChart: 图表 ${chartId} 渲染成功，DOM已添加，可见: ${isVisible}, 位置: (${rect.left}, ${rect.top}), 大小: ${rect.width}x${rect.height}`)
  if (m.timeoutTimers.has(chartId)) {
    clearTimeout(m.timeoutTimers.get(chartId)!)
    m.timeoutTimers.delete(chartId)
  }
}

function handleRenderChartErrorImpl(m: ChartRenderContext, container: HTMLElement, chartId: string, error: unknown): void {
  console.error(`图表渲染失败: ${chartId}`, { error })
  if (m.timeoutTimers.has(chartId)) {
    clearTimeout(m.timeoutTimers.get(chartId)!)
    m.timeoutTimers.delete(chartId)
  }
  const incomplete = container.getAttribute("data-chart-incomplete") === "true"
  if (incomplete) {
    m.ensureLoadingSpinner(container)
    return
  }
  m.releaseLoadingSpinner(container)
  const errorMsg = error instanceof Error ? error.message : String(error)
  container.appendChild(m.createChartError(errorMsg))
}

/**
 * 单容器渲染步骤门面
 *
 * 将增量更新、不完整等待、全量解析与挂载等步骤集中为静态入口，供 ChartRender 编排。
 */
export class ChartRenderSteps {
  static tryIncrementalUpdate(
    m: ChartRenderContext,
    container: HTMLElement,
    chartId: string,
    chartType: ChartType,
    chartDataAttr: string | null,
    existing: ChartInstance | undefined,
  ): Promise<boolean> {
    return tryIncrementalUpdateImpl(m, container, chartId, chartType, chartDataAttr, existing)
  }

  static setupIncompleteSpinnerAndObserver(
    m: ChartRenderContext,
    container: HTMLElement,
    chartId: string,
    chartType: ChartType,
  ): void {
    setupIncompleteSpinnerAndObserverImpl(m, container, chartId, chartType)
  }

  static prepareForFullRender(m: ChartRenderContext, container: HTMLElement, chartId: string): Promise<void> {
    return prepareForFullRenderImpl(m, container, chartId)
  }

  static parseDataAndBuildOption(
    m: ChartRenderContext,
    chartId: string,
    chartType: ChartType,
    chartDataAttr: string,
  ): { data: ChartData; option: any; build: (data: ChartData) => any } {
    return parseDataAndBuildOptionImpl(m, chartId, chartType, chartDataAttr)
  }

  static applyOptionToExisting(
    m: ChartRenderContext,
    existing: ChartInstance,
    option: any,
    chartId: string,
    chartDataAttr: string,
  ): Promise<void> {
    return applyOptionToExistingImpl(m, existing, option, chartId, chartDataAttr)
  }

  static mountNewChart(
    m: ChartRenderContext,
    container: HTMLElement,
    chartId: string,
    chartDataAttr: string,
    option: any,
    build: (data: ChartData) => any,
  ): Promise<void> {
    return mountNewChartImpl(m, container, chartId, chartDataAttr, option, build)
  }

  static handleRenderChartError(m: ChartRenderContext, container: HTMLElement, chartId: string, error: unknown): void {
    handleRenderChartErrorImpl(m, container, chartId, error)
  }
}
