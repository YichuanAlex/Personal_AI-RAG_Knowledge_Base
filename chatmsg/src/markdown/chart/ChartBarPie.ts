import type { ChartData } from "./chart-types"

function barOption(
  data: ChartData,
  isDark: boolean,
  textColor: string,
  gridColor: string,
  colorPalette: string[],
  defaultColor: string
): any {
  const datasets = data.datasets || []
  const labels = data.labels || []
  if (!labels || labels.length === 0) throw new Error("柱状图缺少labels数据")
  if (!datasets || datasets.length === 0) throw new Error("柱状图缺少datasets数据")
  const series = datasets.map((dataset, index) => {
    const color = dataset.backgroundColor || dataset.borderColor ||
      (datasets.length === 1 ? defaultColor : colorPalette[index % colorPalette.length])
    const seriesData = dataset.data || []
    return {
      name: dataset.label || `系列${index + 1}`,
      type: "bar",
      data: seriesData,
      itemStyle: { color },
    }
  })
  return {
    tooltip: {
      trigger: "axis",
      axisPointer: { type: "shadow" },
      backgroundColor: isDark ? "rgba(30, 30, 30, 0.95)" : "rgba(255, 255, 255, 0.95)",
      textStyle: { color: textColor },
    },
    legend: { data: series.map((s) => s.name), textStyle: { color: textColor } },
    grid: { left: "3%", right: "4%", bottom: "3%", containLabel: true },
    xAxis: {
      type: "category",
      data: labels,
      axisLabel: { color: textColor },
      axisLine: { lineStyle: { color: gridColor } },
    },
    yAxis: {
      type: "value",
      axisLabel: { color: textColor },
      axisLine: { lineStyle: { color: gridColor } },
      splitLine: { lineStyle: { color: gridColor } },
    },
    series,
  }
}

function pieOption(
  data: ChartData,
  isDark: boolean,
  textColor: string
): any {
  const datasets = data.datasets || [{ data: data.data || [] }]
  const pieData = datasets[0].data || data.data || []
  const labels = data.labels || []
  if (!labels || labels.length === 0) throw new Error("饼图缺少labels数据")
  if (!pieData || pieData.length === 0) throw new Error("饼图缺少data数据")
  return {
    tooltip: {
      trigger: "item",
      backgroundColor: isDark ? "rgba(30, 30, 30, 0.95)" : "rgba(255, 255, 255, 0.95)",
      textStyle: { color: textColor },
    },
    legend: { orient: "horizontal", bottom: "bottom", textStyle: { color: textColor } },
    series: [{
      name: datasets[0].label || "数据",
      type: "pie",
      radius: "50%",
      data: labels.map((label, index) => ({ value: pieData[index] || 0, name: label })),
      emphasis: {
        itemStyle: { shadowBlur: 10, shadowOffsetX: 0, shadowColor: "rgba(0, 0, 0, 0.5)" },
      },
    }],
  }
}

function barOrPieOption(
  chartType: "bar" | "pie",
  data: ChartData,
  isDark: boolean,
  textColor: string,
  gridColor: string,
  colorPalette: string[],
  defaultColor: string
): any {
  if (chartType === "bar") return barOption(data, isDark, textColor, gridColor, colorPalette, defaultColor)
  return pieOption(data, isDark, textColor)
}

/**
 * 柱状图 / 饼图 ECharts option 构建门面
 *
 * 按类型组装 bar / pie 的 option，供 ChartOption 统一调度。
 */
export class ChartBarPie {
  static barOption(
    data: ChartData,
    isDark: boolean,
    textColor: string,
    gridColor: string,
    colorPalette: string[],
    defaultColor: string,
  ): any {
    return barOption(data, isDark, textColor, gridColor, colorPalette, defaultColor)
  }

  static pieOption(data: ChartData, isDark: boolean, textColor: string): any {
    return pieOption(data, isDark, textColor)
  }

  static barOrPieOption(
    chartType: "bar" | "pie",
    data: ChartData,
    isDark: boolean,
    textColor: string,
    gridColor: string,
    colorPalette: string[],
    defaultColor: string,
  ): any {
    return barOrPieOption(chartType, data, isDark, textColor, gridColor, colorPalette, defaultColor)
  }
}
