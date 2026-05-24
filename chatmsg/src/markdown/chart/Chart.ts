import type {
  ChartData,
  ChartInstance,
  ChartRenderMode,
  ChartType,
  MarkedExtension,
} from "./chart-types"
import { ChartParse } from "./ChartParse"
import { ChartDom } from "./ChartDom"
import { ChartOption } from "./ChartOption"
import { ChartDebug } from "./ChartDebug"
import { ChartMarked } from "./ChartMarked"
import { ChartQueue } from "./ChartQueue"
import { ChartObserver } from "./ChartObserver"
import { ChartRender } from "./ChartRender"

export type { ChartData, ChartInstance, MarkedExtension, ChartRenderMode, ChartType } from "./chart-types"
export type { ParseResult } from "./chart-types"

export class Chart {
  private charts = new Map<string, ChartInstance>()
  private observers = new Map<string, MutationObserver>()
  private timeoutTimers = new Map<string, ReturnType<typeof setTimeout>>()
  private isRendering = false
  private renderQueue: HTMLElement[] = []
  private renderQueueScheduled = false
  private echartsModulePromise: Promise<any> | null = null
  private echartsInstance: any = null
  private containerObserver: MutationObserver | null = null

  public chartRenderMode: ChartRenderMode = "immediate"

  public async emergencyFix(): Promise<void> {
    return ChartDebug.emergencyFix(this as any)
  }

  public async testRenderFirst(): Promise<void> {
    return ChartDebug.testRenderFirst(this as any)
  }

  public debugHistoricalCharts(): void {
    ChartDebug.debugHistoricalCharts(this as any)
  }

  public decodeChartData(chartData: string): string {
    return ChartParse.decodeChartData(chartData)
  }

  public parseChartData(chartData: string): import("./chart-types").ParseResult {
    return ChartParse.parseChartData(chartData)
  }

  public isChartDataComplete(chartData: string, chartType: ChartType): boolean {
    return ChartParse.isChartDataComplete(chartData, chartType)
  }

  private async waitSpinnerMinDuration(container: HTMLElement): Promise<void> {
    return ChartDom.waitSpinnerMinDuration(container)
  }

  public createLoadingSpinner(): HTMLElement {
    return ChartDom.createLoadingSpinner()
  }

  public ensureLoadingSpinner(container: HTMLElement): void {
    ChartDom.ensureLoadingSpinner(container)
  }

  public releaseLoadingSpinner(container: HTMLElement): void {
    ChartDom.releaseLoadingSpinner(container)
  }

  public createChartError(message: string): HTMLElement {
    return ChartDom.createChartError(message)
  }

  private async loadEChartsModule(): Promise<any> {
    if (this.echartsInstance) return this.echartsInstance
    if (!this.echartsModulePromise) {
      this.echartsModulePromise = import("echarts").then((module) => {
        this.echartsInstance = module
        return module
      })
    }
    return this.echartsModulePromise
  }

  public escapeHtml(text: string): string {
    return ChartMarked.escapeHtml(text)
  }

  public getMarkedExtension(): MarkedExtension {
    return ChartMarked.getMarkedExtension((text: string) => this.escapeHtml(text))
  }

  public convertChartCodeBlocks(container: HTMLElement): void {
    ChartMarked.convertChartCodeBlocks(container, this as any)
  }

  public async processContainers(root: HTMLDivElement): Promise<void> {
    this.loadEChartsModule()
    await ChartQueue.processChartContainers(this as any, root)
  }

  public async setup(root: HTMLDivElement): Promise<() => void> {
    console.log(`[Chart] setup 被调用，root:`, root)
    console.log(`[Chart] root 中的图表容器数量:`, root.querySelectorAll(".markdown-chart-container").length)
    await this.processContainers(root)
    this.containerObserver = ChartObserver.createContainerObserver(this as any)
    this.containerObserver.observe(root, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ["data-chart-data", "data-chart-trigger", "data-chart-incomplete", "data-chart-empty"],
    })
    return () => this.cleanup()
  }

  public cleanup(): void {
    for (const chartData of this.charts.values()) {
      if (chartData.chart) chartData.chart.dispose()
      if (chartData.resizeObserver) chartData.resizeObserver.disconnect()
    }
    this.charts.clear()
    for (const observer of this.observers.values()) observer.disconnect()
    this.observers.clear()
    for (const timer of this.timeoutTimers.values()) clearTimeout(timer)
    this.timeoutTimers.clear()
    if (this.containerObserver) {
      this.containerObserver.disconnect()
      this.containerObserver = null
    }
  }

  private shouldSkipContainerForRender(container: HTMLElement, chartId: string): boolean {
    if (!this.charts.has(chartId)) return false
    const hasChartElement = container.querySelector("div[style*='height: 400px']")
    if (hasChartElement) return true
    const existing = this.charts.get(chartId)
    if (existing) {
      if (existing.chart) existing.chart.dispose()
      if (existing.resizeObserver) existing.resizeObserver.disconnect()
      this.charts.delete(chartId)
    }
    return false
  }

  scheduleRenderQueue(): void {
    ChartQueue.scheduleRenderQueue(this as any)
  }

  public async renderChart(container: HTMLElement): Promise<void> {
    return ChartRender.renderChart(this as any, container)
  }

  private chartOption(
    chartType: ChartType,
    data: ChartData,
    isDark: boolean,
    textColor: string,
    gridColor: string,
    colorPalette: string[],
    defaultColor: string,
  ): any {
    return ChartOption.chartOption(chartType, data, isDark, textColor, gridColor, colorPalette, defaultColor)
  }

  private frame(): Promise<void> {
    return new Promise((resolve) => requestAnimationFrame(() => resolve()))
  }

  private async paint(): Promise<void> {
    await this.frame()
    await this.frame()
  }

  private finished(chart: any): Promise<void> {
    return new Promise<void>((resolve) => {
      let done = false
      const on = () => {
        if (done) return
        done = true
        chart.off?.("finished", on)
        resolve()
      }
      const timer = setTimeout(() => {
        if (done) return
        done = true
        chart.off?.("finished", on)
        resolve()
      }, 800)
      chart.on?.("finished", on)
      void timer
    })
  }
}
