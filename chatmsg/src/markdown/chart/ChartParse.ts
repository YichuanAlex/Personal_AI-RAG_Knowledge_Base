import type { ChartType } from "./chart-types"
import type { ParseResult } from "./chart-types"

function decodeChartDataImpl(chartData: string): string {
  if (typeof document !== "undefined") {
    let cur = chartData
    for (let i = 0; i < 3; i++) {
      const el = document.createElement("div")
      el.innerHTML = cur
      const next = el.textContent || ""
      if (next === cur) return next
      cur = next
    }
    return cur
  }
  return chartData
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&#10;|&#13;/g, "\n")
}

function parseChartDataImpl(chartData: string): ParseResult {
  const decoded = decodeChartDataImpl(chartData)
  try {
    return { data: JSON.parse(decoded), decoded, partial: false }
  } catch {
    let depth = 0
    let inString = false
    let esc = false
    let last = -1
    for (let i = 0; i < decoded.length; i++) {
      const ch = decoded[i]
      if (inString) {
        if (esc) {
          esc = false
          continue
        }
        if (ch === "\\") {
          esc = true
          continue
        }
        if (ch === '"') inString = false
        continue
      }
      if (ch === '"') {
        inString = true
        continue
      }
      if (ch === "{" || ch === "[") {
        depth++
        continue
      }
      if (ch === "}" || ch === "]") {
        depth--
        if (depth === 0) last = i
      }
    }
    if (last < 0) return { data: null, decoded, partial: false }
    try {
      return { data: JSON.parse(decoded.slice(0, last + 1)), decoded, partial: true }
    } catch {
      return { data: null, decoded, partial: false }
    }
  }
}

function isChartDataCompleteImpl(chartData: string, chartType: ChartType): boolean {
  if (!chartData || chartData.trim() === "") return false
  try {
    const parsed = parseChartDataImpl(chartData)
    if (!parsed.data) return false
    const data = parsed.data
    if (chartType === "pie") {
      const labels = Array.isArray(data.labels) ? data.labels : []
      const v = Array.isArray(data.datasets) && data.datasets.length > 0 ? data.datasets[0]?.data : data.data
      const vals = Array.isArray(v) ? v : []
      return labels.length > 0 && vals.length > 0
    }
    const labels = Array.isArray(data.labels) ? data.labels : []
    const sets = Array.isArray(data.datasets) ? data.datasets : []
    if (labels.length === 0 || sets.length === 0) return false
    return sets.every((ds: { data?: number[] }) => Array.isArray(ds?.data) && ds.data.length > 0)
  } catch {
    return false
  }
}

/**
 * 图表数据解析门面
 *
 * 负责统一暴露图表数据解码、解析与完整性判断能力。
 *
 * 核心功能：
 * - HTML 编码数据解码
 * - 图表 JSON 数据解析
 * - 图表数据完整性校验
 */
export class ChartParse {
  /**
   * 解码图表数据字符串
   *
   * @param chartData - 原始图表数据
   * @returns 解码后的字符串
   */
  static decodeChartData(chartData: string): string {
    return decodeChartDataImpl(chartData)
  }

  /**
   * 解析图表数据
   *
   * @param chartData - 原始图表数据
   * @returns 解析结果
   */
  static parseChartData(chartData: string): ParseResult {
    // 保持与现有“完整 JSON + 截断回退”一致的解析策略
    return parseChartDataImpl(chartData)
  }

  /**
   * 判断图表数据是否完整
   *
   * @param chartData - 原始图表数据
   * @param chartType - 图表类型
   * @returns 是否可直接渲染
   */
  static isChartDataComplete(chartData: string, chartType: ChartType): boolean {
    return isChartDataCompleteImpl(chartData, chartType)
  }
}
