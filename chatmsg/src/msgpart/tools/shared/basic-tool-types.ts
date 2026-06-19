export type TriggerTitle = {
  title: string
  titleClass?: string
  subtitle?: string
  subtitleClass?: string
  args?: string[]
  argsClass?: string
  /** 标题与摘要分两行展示，窄宽度下避免单行挤截断 */
  stacked?: boolean
  /** 悬停提示完整文案（单行回退） */
  tooltip?: string
  /** 悬停卡片标题 */
  tooltipTitle?: string
  /** 悬停卡片多行正文 */
  tooltipLines?: string[]
  /** 为 true 时才展示悬停卡片（默认关闭，避免与触发条/展开区重复） */
  enableHoverTip?: boolean
}

export interface BasicToolProps {
  icon: string
  /** 结构化标题；与 `#trigger` 二选一 */
  trigger?: TriggerTitle
  hideDetails?: boolean
  defaultOpen?: boolean
  forceOpen?: boolean
  locked?: boolean
  onSubtitleClick?: () => void
  /** 详情尚未就绪时在整卡上横向底色扫光（如流式写入未产出正文） */
  triggerShimmer?: boolean
}
