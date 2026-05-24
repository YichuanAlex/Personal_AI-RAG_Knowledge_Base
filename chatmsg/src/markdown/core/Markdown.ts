import MarkdownView from "./MarkdownView.vue"

/**
 * Markdown 渲染入口（marked + 表格/图表/代码复制增强）
 *
 * 核心功能：
 * - `Markdown.View`：Vue 组件，负责解析、morph 更新与 DOM 增强
 */
export class Markdown {
  /** 会话内 Markdown 正文视图 */
  static View = MarkdownView
}
