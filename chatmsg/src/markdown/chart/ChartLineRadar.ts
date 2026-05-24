import type { ChartData } from "./chart-types"

function lineOption(
  data: ChartData,
  isDark: boolean,
  textColor: string,
  gridColor: string,
  colorPalette: string[]
): any {
  const datasets = data.datasets || []
  const labels = data.labels || []
  if (!labels || labels.length === 0) throw new Error("折线图缺少labels数据")
  if (!datasets || datasets.length === 0) throw new Error("折线图缺少datasets数据")
  const series = datasets.map((dataset, index) => {
    const color = dataset.backgroundColor || dataset.borderColor || colorPalette[index % colorPalette.length]
    const seriesData = dataset.data || []
    return {
      name: dataset.label || `系列${index + 1}`,
      type: "line",
      data: seriesData,
      itemStyle: { color },
      lineStyle: { color },
    }
  })
  return {
    tooltip: {
      trigger: "axis",
      backgroundColor: isDark ? "rgba(30, 30, 30, 0.95)" : "rgba(255, 255, 255, 0.95)",
      textStyle: { color: textColor },
    },
    legend: { data: series.map((s) => s.name), textStyle: { color: textColor } },
    grid: { left: "3%", right: "4%", bottom: "3%", containLabel: true },
    xAxis: {
      type: "category",
      boundaryGap: false,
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

function radarOption(
  data: ChartData,
  isDark: boolean,
  textColor: string,
  gridColor: string,
  colorPalette: string[]
): any {
  const datasets = data.datasets || []
  const labels = data.labels || []
  if (!labels || labels.length === 0) throw new Error("雷达图缺少labels数据")
  if (!datasets || datasets.length === 0) throw new Error("雷达图缺少datasets数据")
  const vals = datasets
    .flatMap((ds) => (Array.isArray(ds?.data) ? ds.data : []))
    .filter((v) => typeof v === "number" && Number.isFinite(v))
  const max = vals.length === 0 ? 1 : Math.max(...vals)
  const min = vals.length === 0 ? 0 : Math.min(...vals)
  const span = Math.max(1, max - min)
  const cap = max + span * 0.1
  const series = datasets.map((dataset, index) => {
    const color = dataset.borderColor || dataset.backgroundColor || colorPalette[index % colorPalette.length]
    const v = Array.isArray(dataset.data) ? dataset.data : []
    return {
      name: dataset.label || `系列${index + 1}`,
      type: "radar",
      data: [{ value: v, name: dataset.label || `系列${index + 1}` }],
      itemStyle: { color },
      lineStyle: { color },
      areaStyle: { color, opacity: 0.12 },
    }
  })
  return {
    tooltip: {
      trigger: "item",
      backgroundColor: isDark ? "rgba(30, 30, 30, 0.95)" : "rgba(255, 255, 255, 0.95)",
      textStyle: { color: textColor },
    },
    legend: { data: series.map((s) => s.name), textStyle: { color: textColor } },
    radar: {
      indicator: labels.map((name) => ({ name, max: cap })),
      axisName: { color: textColor },
      splitLine: { lineStyle: { color: gridColor } },
      splitArea: { areaStyle: { color: isDark ? ["rgba(255,255,255,0.02)"] : ["rgba(0,0,0,0.02)"] } },
      axisLine: { lineStyle: { color: gridColor } },
    },
    series,
  }
}

/**
 * 折线图 / 雷达图 ECharts option 构建门面
 */
export class ChartLineRadar {
  static lineOption(
    data: ChartData,
    isDark: boolean,
    textColor: string,
    gridColor: string,
    colorPalette: string[],
  ): any {
    return lineOption(data, isDark, textColor, gridColor, colorPalette)
  }

  static radarOption(
    data: ChartData,
    isDark: boolean,
    textColor: string,
    gridColor: string,
    colorPalette: string[],
  ): any {
    return radarOption(data, isDark, textColor, gridColor, colorPalette)
  }
}
