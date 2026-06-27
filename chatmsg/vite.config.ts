import fs from "node:fs"
import { fileURLToPath, URL } from "node:url"
import path from "node:path"
import { defineConfig, loadEnv, type Plugin } from "vite"
import vue from "@vitejs/plugin-vue"
import tailwindcss from "@tailwindcss/vite"

/** 与 `agentrt/frontend` 一致：环境文件放在 `src/.env*` 便于与业务同目录管理 */
const envDir = fileURLToPath(new URL("./src", import.meta.url))

/**
 * 本机 dev 将 `/agentrt` **直连 AgentRT 后端 Hono**。
 * 与主站 `BackendUrl` 一样：请求路径为 `原域/agentrt/...`，代理用 rewrite 去掉 `/agentrt` 后，后端根路径为 `/session`、`/config` 等。
 * 如需自定义代理目标，可设 `VITE_AGENTRT_DEV_PROXY_TARGET`（并设 `VITE_AGENTRT_DEV_PROXY_REWRITE=false`）。
 */
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, envDir, "")
  const backendHost = env.VITE_BACKEND_SERVER_HOST?.trim() || "127.0.0.1"
  const backendPort = env.VITE_BACKEND_SERVER_PORT?.trim() || env.VITE_AGENTRT_BACKEND_PORT?.trim() || "5700"
  const devServerPort = Number(env.VITE_DEV_SERVER_PORT) || 3700
  const agentrtTarget =
    env.VITE_AGENTRT_DEV_PROXY_TARGET?.trim() ||
    `http://${backendHost}:${backendPort}`
  const agentrtProxyRewrite = env.VITE_AGENTRT_DEV_PROXY_REWRITE !== "false"

  const tw = tailwindcss() as Plugin | Plugin[]
  const twPlugins: Plugin[] = Array.isArray(tw) ? tw : [tw]

  return {
    envDir,
    resolve: {
      alias: {
        // @pierre/diffs 的 package.json exports 未暴露 dist/style.js，用 alias 直连物理路径取 core CSS
        "@pierre/diffs/style": fileURLToPath(
          new URL("./node_modules/@pierre/diffs/dist/style.js", import.meta.url),
        ),
      },
    },
    plugins: [
      ...twPlugins,
      vue(),
      {
        name: "chatmsg-test-spa",
        configureServer(server) {
          server.middlewares.use((req, _res, next) => {
            if (!req.url) {
              next()
              return
            }
            try {
              const u = new URL(req.url, "http://message.local")
              if (
                u.pathname &&
                u.pathname !== "/" &&
                u.pathname !== "/test.html" &&
                !u.pathname.startsWith("/agentrt") &&
                !u.pathname.startsWith("/@") &&
                !u.pathname.startsWith("/node_modules") &&
                !u.pathname.startsWith("/src") &&
                !/\.[a-zA-Z0-9]+$/.test(u.pathname) &&
                u.pathname.includes("/session/")
              ) {
                u.searchParams.set("routerPath", u.pathname)
                const q = u.searchParams.toString()
                req.url = "/test.html" + (q ? `?${q}` : "")
              }
            } catch {
              /* 忽略 */
            }
            next()
          })
        },
      },
    ],
    build: {
      rollupOptions: {
        input: {
          main: fileURLToPath(new URL("index.html", import.meta.url)),
          test: fileURLToPath(new URL("test.html", import.meta.url)),
        },
      },
    },
    server: {
      host: "0.0.0.0",
      port: devServerPort,
      strictPort: true,
      proxy: {
        "/agentrt": {
          target: agentrtTarget,
          changeOrigin: true,
          ...(agentrtProxyRewrite ? { rewrite: (path: string) => path.replace(/^\/agentrt/, "") || "/" } : {}),
        },
        // 直连后端根路径 API（与 `/agentrt` 前缀无关），供 demo 页拉取 A2UI 模板 / surface / question
        "/a2ui-template": { target: agentrtTarget, changeOrigin: true },
        "/surface": { target: agentrtTarget, changeOrigin: true },
        "/question": { target: agentrtTarget, changeOrigin: true },
        "/apimdt": {
          target: "http://localhost:8091/",
          changeOrigin: true,
          rewrite: (path) => path.replace(/^\/apimdt/, ""),
        },
      },
    },
  }
})