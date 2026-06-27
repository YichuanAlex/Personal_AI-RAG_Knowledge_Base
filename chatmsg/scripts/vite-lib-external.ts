/** lib 打包时 external 的依赖：不打入 dist，避免 file-viewer / mermaid 等产生大量 chunk */
const LIB_EXTERNAL_PREFIXES = [
  "vue",
  "@pierre/diffs",
  "@vueuse/core",
  "immer",
  "marked",
  "shiki",
  "dompurify",
  "morphdom",
  "katex",
  "marked-katex-extension",
  "marked-shiki",
  "luxon",
  "remeda",
  "zod",
  "xlsx",
  "jspdf",
  "jspdf-autotable",
  "echarts",
  "diff",
  "ulid",
  "win-design-next",
  "win-design-a2ui-vue",
  "win-design-ai",
  "@flyfish-group/file-viewer3",
  "file-saver",
  "docx",
  "mammoth",
] as const

export function isLibExternal(id: string): boolean {
  // @pierre/diffs/style：core CSS（导出 CSS 字符串的 JS 模块），lib 构建时通过 alias 内联入 dist，
  // 不作 external，否则 dist 会留下前端无法解析的 bare import（@pierre/diffs 未暴露 ./style 出口）
  if (id === "@pierre/diffs/style") return false
  return LIB_EXTERNAL_PREFIXES.some(
    (dep) => id === dep || id.startsWith(`${dep}/`),
  )
}
