/** 与 chatmsg InlinePopupSlotProps 对齐；本地定义供 Vue SFC defineProps 解析 */
export interface ChatmsgInlinePopupProps {
  active: boolean
  triggerId: string | null
  inputEl: HTMLDivElement | null
  inputApi: {
    replaceRangeWithHtml: (start: number, end: number, html: string) => void
    getCaretOffset: () => number
    focus: () => void
    dismissInlineTrigger: () => void
  }
  triggerContext: {
    triggerId: string
    query: string
    triggerRange: { start: number; end: number }
    caretOffset: number
  } | null
  paletteContext: unknown
  paletteActiveIndex: number
}
