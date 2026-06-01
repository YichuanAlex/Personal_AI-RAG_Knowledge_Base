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
  return LIB_EXTERNAL_PREFIXES.some(
    (dep) => id === dep || id.startsWith(`${dep}/`),
  )
}
