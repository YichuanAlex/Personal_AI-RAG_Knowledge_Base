import { fileURLToPath, URL } from "node:url"
import { defineConfig } from "vite"
import vue from "@vitejs/plugin-vue"
import tailwindcss from "@tailwindcss/vite"
import { resolve } from "node:path"
import { isLibExternal } from "./scripts/vite-lib-external"

const pkgRoot = fileURLToPath(new URL(".", import.meta.url))

export default defineConfig({
  plugins: [vue(), tailwindcss()],
  build: {
    cssCodeSplit: false,
    lib: {
      entry: {
        index: resolve(pkgRoot, "src/index.ts"),
      },
      formats: ["es"],
    },
    rollupOptions: {
      // 宿主提供 peer 依赖；file-viewer / mermaid 等不打入 dist，避免 dist 碎片化
      external: (id) => isLibExternal(id),
      output: {
        assetFileNames: "agentrt-chat[extname]",
      },
    },
    outDir: resolve(pkgRoot, "dist"),
    emptyOutDir: true,
    minify: false,
    sourcemap: false,
  },
})