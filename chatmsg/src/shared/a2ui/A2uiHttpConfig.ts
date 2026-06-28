/**
 * A2UI 后端 HTTP 调用配置
 *
 * 因 chatmsg lib 不能直接依赖 demo / 主站宿主的 HTTP 约定（前缀、directory 等），
 * 提供一个全局可注入的配置对象，由宿主在启动时写入：
 *
 * ```ts
 * import { A2uiHttpConfig } from "win-design-chatmsg/shared/a2ui/A2uiHttpConfig"
 * A2uiHttpConfig.prefix = "/agentrt"
 * A2uiHttpConfig.getDirectory = () => store.directory
 * A2uiHttpConfig.getAgent = () => selectedAgentName
 * ```
 *
 * 默认值 `prefix=""` + `getDirectory=null` + `getAgent=null`：URL 与历史行为保持一致（同源裸路径，不附加 directory/agent），
 * 不会回归未注入的旧调用方。
 */
export const A2uiHttpConfig: {
  /** 后端 HTTP 前缀，例如 "/agentrt"。不要带尾部斜杠。 */
  prefix: string
  /** 当前 directory 提供器；返回 null/空字符串则不附加 ?directory=... */
  getDirectory: null | (() => string | null | undefined)
  /** 当前会话选中的 agent 名；返回 null/空字符串则不附加 ?agent=... */
  getAgent: null | (() => string | null | undefined)
  /** 额外请求头注入器（如 X-Agentrt-User-Id）；返回 null/空对象则不注入。 */
  getExtraHeaders: null | (() => Record<string, string> | null | undefined)
} = {
  prefix: "",
  getDirectory: null,
  getAgent: null,
  getExtraHeaders: null,
}

/**
 * 基于 {@link A2uiHttpConfig} 构造后端 URL（pathname + search）
 *
 * - 自动加 prefix
 * - 自动追加 directory（若 getDirectory 提供且非空）
 * - 自动追加 agent（若 getAgent 提供且非空，且 extra 未显式传入 agent）
 * - extra 中的查询会与 directory / agent 合并
 * - path 自身已有 query 也能正确叠加（URL 解析后 set 写入）
 */
export function buildA2uiBackendUrl(path: string, extra?: Record<string, string>): string {
  const base = (A2uiHttpConfig.prefix || "") + path
  const origin = typeof window !== "undefined" && window.location ? window.location.origin : "http://localhost"
  const u = new URL(base, origin)
  const dir = A2uiHttpConfig.getDirectory?.()
  if (typeof dir === "string" && dir.length > 0) u.searchParams.set("directory", dir)
  if (extra) {
    for (const [k, v] of Object.entries(extra)) u.searchParams.set(k, v)
  }
  if (!u.searchParams.has("agent")) {
    const agent = A2uiHttpConfig.getAgent?.()
    if (typeof agent === "string" && agent.length > 0) u.searchParams.set("agent", agent)
  }
  return u.pathname + u.search
}

/**
 * a2ui 后端请求统一 fetch — 自动合并 {@link A2uiHttpConfig.getExtraHeaders}（如 X-Agentrt-User-Id）。
 *
 * 避免 a2ui-template 等接口因缺少用户头导致后端无法解析数字分身 agent。
 */
export function a2uiFetch(url: string, init: RequestInit = {}): Promise<Response> {
  const extra = A2uiHttpConfig.getExtraHeaders?.()
  if (extra && Object.keys(extra).length > 0) {
    const merged: Record<string, string> = { ...extra }
    if (init.headers) {
      if (init.headers instanceof Headers) {
        init.headers.forEach((v, k) => { merged[k] = v })
      } else if (Array.isArray(init.headers)) {
        for (const [k, v] of init.headers) merged[k] = v
      } else {
        Object.assign(merged, init.headers as Record<string, string>)
      }
    }
    init = { ...init, headers: merged }
  }
  return fetch(url, init)
}