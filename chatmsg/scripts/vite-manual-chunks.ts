/**
 * 将 node_modules 与大型懒加载依赖合并到少量 vendor chunk，避免 dist 碎片化。
 * 分组尽量少且避免 vue ↔ ui、common ↔ editor 之间的循环 chunk 引用。
 */
export function createManualChunks(): (id: string) => string | undefined {
  return (id: string) => {
    const norm = id.replace(/\\/g, "/")

    if (norm.includes("node_modules")) {
      if (
        norm.includes("@flyfish-group/file-viewer") ||
        norm.includes("/file-viewer")
      ) {
        return "vendor-file-viewer"
      }

      if (
        norm.includes("mermaid") ||
        norm.includes("cytoscape") ||
        norm.includes("/dagre") ||
        norm.includes("graphlib") ||
        norm.includes("/d3-") ||
        norm.includes("/d3/") ||
        norm.includes("katex")
      ) {
        return "vendor-diagram"
      }

      if (
        norm.includes("/xlsx") ||
        norm.includes("jspdf") ||
        norm.includes("/docx") ||
        norm.includes("mammoth") ||
        norm.includes("jszip") ||
        norm.includes("file-saver")
      ) {
        return "vendor-office"
      }

      if (norm.includes("echarts")) {
        return "vendor-charts"
      }

      // vue 与 UI 库同组，避免 vendor-ui ↔ vendor-vue 循环 chunk
      if (
        norm.includes("/vue/") ||
        norm.includes("/@vue/") ||
        norm.includes("/pinia/") ||
        norm.includes("/vue-router/") ||
        norm.includes("/@vueuse/") ||
        norm.includes("@winning") ||
        norm.includes("win-design") ||
        norm.includes("element-plus") ||
        norm.includes("ant-design")
      ) {
        return "vendor-framework"
      }

      // 其余依赖（含 marked/shiki/dompurify 等）统一归入 common
      return "vendor-common"
    }

    // 业务侧懒加载模块（PDF 字体、A2UI 等）合并，避免每个 dynamic import 单独成文件
    if (
      norm.includes("/src/") &&
      (norm.includes("pdf-chinese-font") ||
        norm.includes("/shared/a2ui/") ||
        norm.includes("/markdown/chart/") ||
        norm.includes("/markdown/table/"))
    ) {
      return "app-lazy"
    }

    return undefined
  }
}

export const chatmsgBuildOutput = {
  chunkFileNames: "js/[name]-[hash].js",
  entryFileNames: "js/[name]-[hash].js",
  assetFileNames: "assets/[name]-[hash][extname]",
} as const
