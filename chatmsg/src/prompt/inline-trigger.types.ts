import type { Component } from "vue"

/** 与快捷按钮同源：清空触发词并直接提交该提示（见 PromptInput `onInlineSubmitPrompt`） */
export type InlineTriggerSubmitShortcutEcho = {
  label: string
  action?: string
  prompt?: string
}

export type InlineTriggerSubmitResult = {
  submitPrompt: string
  /** 若提供：SessionMainColumn 将按此先 emit shortcutClick，再提交 submitPrompt */
  shortcutClickEcho?: InlineTriggerSubmitShortcutEcho
  /** 群组 v0.6：随 prompt_async 提交的显式路由 */
  groupRouting?: import("../session/groupRouting").GroupRoutingPayload
}

/**
 * `onTrigger` 返回值：
 * - `void`：打开宿主内联态（如弹窗），由 `inlinePopupSlot` 接管
 * - `false`：不打开内联态（例如前缀已匹配但 query 非空、仅展示命令面板）
 * - `string`：替换触发区间为该文本
 * - `{ submitPrompt }`：清空输入并提交该文案
 */
export type InlineTriggerResult = void | false | string | InlineTriggerSubmitResult

/** 内联触发器：宿主声明「哪些前缀值得拦截」 */
export interface InlineTriggerSpec {
  /** 触发前缀，如 "/" 或 "@:"；多字符时长前缀优先匹配 */
  prefix: string
  /** 触发器语义 ID，回传宿主以区分 /command vs @mention 等 */
  id: string
  /** 命令面板中展示名，默认用 prefix */
  label?: string
  /** 命令面板副文案 */
  description?: string
  /**
   * 命令面板排序权重（越小越靠前）；未设置时按 {@link prefix} 字母序排在已设置项之后。
   */
  paletteOrder?: number
  /** 触发后：阻止默认 Enter 发送（补全/弹窗场景通常需要） */
  interceptEnter?: boolean
  /**
   * 触发后：宿主接管下一步（弹窗/补全）。
   * ctx 含光标位置、触发前缀在文本中的 range、已输入的 query 等。
   * 详见 {@link InlineTriggerResult}。
   */
  onTrigger: (ctx: InlineTriggerContext) => InlineTriggerResult
}

/** 触发回调的上下文：宿主拿到这些信息后自行决定弹窗或补全 */
export interface InlineTriggerContext {
  triggerId: string
  prefix: string
  /** 触发前缀后的已输入片段（如输入 "@:66" 后 query = "66"） */
  query: string
  /** 输入框全文 */
  fullText: string
  /** 从触发前缀起点到当前光标的区间（含前缀与 query，选中后整段替换为 chip） */
  triggerRange: { start: number; end: number }
  /** 光标在全文中的偏移 */
  caretOffset: number
  /** 操控输入框的 API */
  inputApi: PromptInputApi
}

/** PromptInput 暴露给宿主的操控接口 */
export interface PromptInputApi {
  /** 获取输入框全文 */
  getText: () => string
  /** 替换指定区间（用于「选中后替换 @:xxx → @:张三(666)」） */
  replaceRange: (start: number, end: number, text: string) => void
  /**
   * 将 [start,end) 的纯文本区间替换为 HTML 片段（如不可编辑 chip）。
   * 偏移量与 {@link getText} 一致（基于 innerText 扁平长度）。
   */
  replaceRangeWithHtml: (start: number, end: number, html: string) => void
  /** 关闭内联触发态（宿主弹窗 Esc 等；同时关闭命令前缀面板） */
  dismissInlineTrigger: () => void
  /** 仅关闭命令前缀面板（不关闭已打开的宿主 trigger 弹窗） */
  dismissInlinePalette: () => void
  /** 在光标处插入文本 */
  insertAtCaret: (text: string) => void
  /** 获取/设置光标位置 */
  getCaretOffset: () => number
  setCaretOffset: (offset: number) => void
  /** 聚焦输入框 */
  focus: () => void
}

/** 前缀未写完时：多候选命令面板上下文 */
export interface InlinePaletteContext {
  /** 当前词元在全文中的起点（与 triggerRange.start 对齐语义） */
  tokenStart: number
  /** 词元终点（通常即光标） */
  tokenEnd: number
  /** 从词首到光标的文本（可含未完成前缀 + query） */
  token: string
  /** 与词元匹配的候选触发器（已按展示排序） */
  candidates: InlineTriggerSpec[]
}

/**
 * 内联弹窗挂载点组件的 props。
 * 宿主将浮层 Teleport 到 `body` 时，请在根节点设置 `data-chatmsg-inline-ui`，以便 PromptInput
 * 在「点击外部」关闭内联态时排除该浮层内的点击。
 */
export interface InlinePopupSlotProps {
  /** 是否激活（某个 trigger 触发后为 true） */
  active: boolean
  /** 当前触发的 triggerId */
  triggerId: string | null
  /** 输入框元素（用于浮层定位） */
  inputEl: HTMLDivElement | null
  /** 操控 API */
  inputApi: PromptInputApi
  /** 触发上下文 */
  triggerContext: InlineTriggerContext | null
  /** 命令前缀游离未写完时的多选面板 */
  paletteContext: InlinePaletteContext | null
  /** 面板中高亮项索引（键盘导航由 PromptInput 处理） */
  paletteActiveIndex: number
}
