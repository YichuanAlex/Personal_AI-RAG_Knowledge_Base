import type { ChartType, MarkedExtension } from "./chart-types"

function escapeHtmlImpl(text: string): string {
  if (typeof document === "undefined") {
    return text
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;")
      .replace(/'/g, "&#39;")
  }
  const div = document.createElement("div")
  div.textContent = text
  return div.innerHTML.replace(/"/g, "&quot;").replace(/'/g, "&#39;")
}

function getMarkedExtensionImpl(escapeHtmlFn: (text: string) => string): MarkedExtension {
  return {
    extensions: [
      {
        name: "chart",
        level: "block",
        start: (src: string) => src.match(/^```chart:(bar|pie|line|radar)\n/)?.index,
        tokenizer: (src: string) => {
          const completeRule = /^```chart:(bar|pie|line|radar)\n([\s\S]*?)\n```/
          const incompleteRule = /^```chart:(bar|pie|line|radar)\n([\s\S]*)$/
          const completeMatch = completeRule.exec(src)
          if (completeMatch) {
            const type = completeMatch[1] as ChartType
            const data = completeMatch[2].trim()
            return { type: "chart", raw: completeMatch[0], chartType: type, data }
          }
          const incompleteMatch = incompleteRule.exec(src)
          if (incompleteMatch) {
            const type = incompleteMatch[1] as ChartType
            const data = incompleteMatch[2].trim()
            return { type: "chart", raw: incompleteMatch[0], chartType: type, data, incomplete: true }
          }
        },
        renderer: (token: any) => {
          const id = `chart-${Math.random().toString(36).substr(2, 9)}`
          const escapedData = escapeHtmlFn(token.data)
          const isEmpty = !token.data || token.data.trim() === ""
          const incomplete = token.incomplete === true
          return `<div data-chart-type="${token.chartType}" data-chart-data="${escapedData}" data-chart-id="${id}" class="markdown-chart-container"${isEmpty ? ' data-chart-empty="true"' : ""}${incomplete ? ' data-chart-incomplete="true"' : ""}></div>`
        },
      },
    ],
  }
}

export interface ChartMarkedContext {
  escapeHtml(text: string): string
  isChartDataComplete(chartData: string, chartType: ChartType): boolean
  createLoadingSpinner(): HTMLElement
  ensureLoadingSpinner(container: HTMLElement): void
}

function convertChartCodeBlocksImpl(container: HTMLElement, m: ChartMarkedContext): void {
  const codeBlocks = container.querySelectorAll("pre code")
  for (const codeBlock of codeBlocks) {
    const pre = codeBlock.parentElement
    if (pre?.parentElement?.classList.contains("markdown-chart-container")) continue
    const text = codeBlock.textContent || ""
    const chartMatch = text.match(/^```chart:(bar|pie|line|radar)\n([\s\S]*)$/)
    if (!chartMatch || !pre || !(pre instanceof HTMLPreElement)) continue
    const chartType = chartMatch[1] as ChartType
    const chartData = chartMatch[2].trim()
    const chartId = `chart-${Math.random().toString(36).substr(2, 9)}`
    const escapedData = m.escapeHtml(chartData)
    const chartContainer = document.createElement("div")
    chartContainer.setAttribute("data-chart-type", chartType)
    chartContainer.setAttribute("data-chart-data", escapedData)
    chartContainer.setAttribute("data-chart-id", chartId)
    chartContainer.setAttribute("data-chart-incomplete", "true")
    chartContainer.className = "markdown-chart-container"
    pre.parentElement?.replaceChild(chartContainer, pre)
    if (!chartData || !m.isChartDataComplete(escapedData, chartType)) {
      m.ensureLoadingSpinner(chartContainer)
    }
  }
}

/**
 * 图表 Markdown 扩展门面
 *
 * 负责统一暴露图表 markdown 扩展相关能力。
 *
 * 核心功能：
 * - 文本 HTML 转义
 * - marked 图表扩展生成
 * - 代码块到图表容器转换
 */
export class ChartMarked {
  /**
   * 转义 HTML 文本
   *
   * @param text - 原始文本
   * @returns 转义后的文本
   */
  static escapeHtml(text: string): string {
    return escapeHtmlImpl(text)
  }

  /**
   * 获取 marked 图表扩展
   *
   * @param escapeHtmlFn - 转义函数
   * @returns marked 扩展对象
   */
  static getMarkedExtension(escapeHtmlFn: (text: string) => string): MarkedExtension {
    return getMarkedExtensionImpl(escapeHtmlFn)
  }

  /**
   * 把代码块转换为图表容器
   *
   * @param container - markdown 容器
   * @param m - 图表 markdown 上下文
   */
  static convertChartCodeBlocks(container: HTMLElement, m: ChartMarkedContext): void {
    // 统一在门面层封装转换入口，便于后续追加解析统计
    convertChartCodeBlocksImpl(container, m)
  }
}
