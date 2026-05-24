export type TriggerTitle = {
  title: string
  titleClass?: string
  subtitle?: string
  subtitleClass?: string
  args?: string[]
  argsClass?: string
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
