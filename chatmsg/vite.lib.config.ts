import { fileURLToPath, URL } from "node:url"
import { defineConfig } from "vite"
import vue from "@vitejs/plugin-vue"
import tailwindcss from "@tailwindcss/vite"
import { resolve } from "node:path"
import { isLibExternal } from "./scripts/vite-lib-external"

const pkgRoot = fileURLToPath(new URL(".", import.meta.url))

export default defineConfig({
  plugins: [vue(), tailwindcss()],
  resolve: {
    alias: {
      // 与 dev vite.config.ts 一致：@pierre/diffs 未暴露 ./style，alias 直连物理路径取 core CSS
      "@pierre/diffs/style": fileURLToPath(
        new URL("./node_modules/@pierre/diffs/dist/style.js", import.meta.url),
      ),
    },
  },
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
      treeshake: false,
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