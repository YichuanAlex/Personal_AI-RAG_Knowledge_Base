/** 解析结果缓存条目（hash 一致才命中） */
export type MarkdownCacheEntry = {
  hash: string
  html: string
}

/** 代码块复制按钮文案 */
export type CopyLabels = {
  copy: string
  copied: string
}

/** Markdown 表格工具栏与全屏相关文案 */
export type TableLabels = {
  maximize: string
  minimize: string
  exportExcel: string
  exportPDF: string
}

/** marked / 正文管道生成的 `<table>` 挂载类，避免与容器内其它表格样式串扰 */
export const MARKDOWN_GENERATED_TABLE_CLASS = "markdown-generated-table"

/** 是否启用表格逻辑去重（可快速回退） */
export const ENABLE_TABLE_DEDUPE = true

/** fullSignature 采样行数（含表头） */
export const TABLE_SIGNATURE_SAMPLE_ROWS = 8

/** 流式增量期间是否无视用户滚动强制贴底（易与主会话/过程视口贴底冲突导致闪烁，默认关闭） */
export const TABLE_STREAM_FORCE_FOLLOW = false
