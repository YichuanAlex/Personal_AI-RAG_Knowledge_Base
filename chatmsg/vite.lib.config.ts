import { fileURLToPath, URL } from "node:url"
import { defineConfig } from "vite"
import vue from "@vitejs/plugin-vue"
import tailwindcss from "@tailwindcss/vite"
import { resolve } from "node:path"

const pkgRoot = fileURLToPath(new URL(".", import.meta.url))

export default defineConfig({
  plugins: [vue(), tailwindcss()],
  build: {
    lib: {
      entry: {
        index: resolve(pkgRoot, "src/index.ts"),
      },
      formats: ["es"],
    },
    rollupOptions: {
      // Externalize deps that consumers should provide
      external: [
        "vue",
        "agt-util",
        "agt-util/sdk",
        "agt-util/sdk/client",
        "agt-util/sdk/server",
        "agt-util/Binary",
        "agt-util/Encode",
        "agt-util/ArrayUtil",
        "agt-util/PathUtil",
        "agt-util/Retry",
        "@pierre/diffs",
        "@pierre/diffs/ssr",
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
      ],
    },
    outDir: resolve(pkgRoot, "dist"),
    emptyOutDir: true,
    minify: false,
    sourcemap: false,
  },
})