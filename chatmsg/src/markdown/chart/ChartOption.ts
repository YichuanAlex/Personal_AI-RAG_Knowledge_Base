import type { ChartType, ChartData } from "./chart-types"
import { ChartBarPie } from "./ChartBarPie"
import { ChartLineRadar } from "./ChartLineRadar"

function chartOptionImpl(
  chartType: ChartType,
  data: ChartData,
  isDark: boolean,
  textColor: string,
  gridColor: string,
  colorPalette: string[],
  defaultColor: string,
): any {
  if (chartType === "bar" || chartType === "pie") {
    return ChartBarPie.barOrPieOption(chartType, data, isDark, textColor, gridColor, colorPalette, defaultColor)
  }
  if (chartType === "line") {
    return ChartLineRadar.lineOption(data, isDark, textColor, gridColor, colorPalette)
  }
  if (chartType === "radar") {
    return ChartLineRadar.radarOption(data, isDark, textColor, gridColor, colorPalette)
  }
  throw new Error(`不支持的图表类型: ${chartType}`)
}

/**
 * 图表配置构建门面
 *
 * 负责根据图表类型路由到对应的 option 构建逻辑。
 *
 * 核心功能：
 * - 按类型选择 option 构建器
 * - 统一注入主题与配色参数
 */
export class ChartOption {
  /**
   * 构建图表 option
   *
   * @param chartType - 图表类型
   * @param data - 图表数据
   * @param isDark - 是否暗色主题
   * @param textColor - 文本色
   * @param gridColor - 网格色
   * @param colorPalette - 调色板
   * @param defaultColor - 默认色
   * @returns ECharts option
   */
  static chartOption(
    chartType: ChartType,
    data: ChartData,
    isDark: boolean,
    textColor: string,
    gridColor: string,
    colorPalette: string[],
    defaultColor: string,
  ): any {
    // 统一在门面层完成图表类型分发，避免调用方分支判断
    return chartOptionImpl(chartType, data, isDark, textColor, gridColor, colorPalette, defaultColor)
  }
}
