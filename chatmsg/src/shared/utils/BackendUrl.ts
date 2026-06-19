import { getAgentrtHttpPrefix } from "../../session/AgentrtHttp"

/** 构造 AgentRT 后端基路径 */
export const BackendUrl = {
  fromWindow(): string {
    if (typeof window === "undefined") return "/agentrt"
    return "/agentrt"
  },
  join(base: string, path: string): string {
    return `${base.replace(/\/$/, "")}/${path.replace(/^\//, "")}`
  },
  /** HTTP API 基址：优先 window 注入，否则与 AgentrtHttp 前缀一致 */
  getHttpApiBase(): string {
    if (typeof window !== "undefined" && (window as unknown as { __HTTP_API_BASE__?: string }).__HTTP_API_BASE__) {
      return (window as unknown as { __HTTP_API_BASE__: string }).__HTTP_API_BASE__
    }
    return getAgentrtHttpPrefix()
  },
  getBackendUrl(): string {
    if (typeof window === "undefined") return ""
    return window.location.origin
  },
}