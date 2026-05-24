/** 图表类型 */
export type ChartType = "bar" | "pie" | "line" | "radar"

export interface ChartData {
  labels: string[]
  datasets?: Array<{
    label?: string
    data: number[]
    backgroundColor?: string
    borderColor?: string
  }>
  data?: number[]
}

export interface ParseResult {
  data: ChartData | null
  decoded: string
  partial: boolean
}

export interface ChartInstance {
  chart: any
  resizeObserver: ResizeObserver
  data: string
  build: (data: ChartData) => any
}

export interface MarkedExtension {
  extensions: Array<{
    name: string
    level: string
    start: (src: string) => number | undefined
    tokenizer: (src: string) => any
    renderer: (token: any) => string
  }>
}

/** 历史/完整图表的渲染方式 */
export type ChartRenderMode = "immediate" | "directQueue"
