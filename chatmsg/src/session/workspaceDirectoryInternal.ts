import { ref } from "vue"
import { readAgentrtDefaultWorkspaceDirectory } from "./AgentrtHttp"

/**
 * 宿主未通过 `provideAgentrtSessionDirectory` / `pickerWorkspaceDirectory` 提供目录，
 * 且无 `VITE_AGENTRT_DIRECTORY` 时：若宿主配置了 `VITE_AGENTRT_CONFIG_URL`，则异步 GET 补全目录供 Agent/模型下拉。
 *
 * 不在库内写死任何业务网关路径；由宿主 `.env` 注入接口地址。
 */

export const internalWorkspaceDirectory = ref("")

let ensureOnce: Promise<void> | null = null

/** 宿主配置：GET，响应可为 `{ directory }` 或常见 `{ code, data: { directory } }` */
function configFetchUrl(): string | undefined {
  const env = import.meta.env as { VITE_AGENTRT_CONFIG_URL?: string }
  const u =
    typeof env.VITE_AGENTRT_CONFIG_URL === "string" ? env.VITE_AGENTRT_CONFIG_URL.trim() : ""
  return u || undefined
}

function extractDirectoryFromJson(json: unknown): string | undefined {
  if (!json || typeof json !== "object") return undefined
  const o = json as Record<string, unknown>
  if ("data" in o && o.data && typeof o.data === "object") {
    const dir = (o.data as Record<string, unknown>).directory
    if (typeof dir === "string" && dir.trim()) return dir.trim()
  }
  if (typeof o.directory === "string" && o.directory.trim()) return o.directory.trim()
  return undefined
}

/** 若存在 `code` 字段则校验业务成功码（与常见网关一致）；无 `code` 则视为裸 JSON */
function acceptJsonBody(json: unknown): boolean {
  if (!json || typeof json !== "object") return true
  const code = (json as Record<string, unknown>).code
  if (code === undefined) return true
  const n = typeof code === "number" ? code : Number(code)
  return Number.isFinite(n) && n === 20000
}

export function ensureInternalWorkspaceDirectory(): Promise<void> {
  if (ensureOnce) return ensureOnce

  ensureOnce = (async () => {
    const fromEnv = readAgentrtDefaultWorkspaceDirectory()
    if (fromEnv) {
      internalWorkspaceDirectory.value = fromEnv
      return
    }
    if (internalWorkspaceDirectory.value) return

    const url = configFetchUrl()
    if (!url) return

    try {
      const res = await fetch(url, {
        credentials: "include",
        headers: { "Content-Type": "application/json" },
      })
      if (!res.ok) return
      const json = await res.json()
      if (!acceptJsonBody(json)) return
      const d = extractDirectoryFromJson(json)
      if (d) internalWorkspaceDirectory.value = d
    } catch {
      /* 网络失败或非 JSON 接口时可忽略 */
    }
  })()

  return ensureOnce
}
