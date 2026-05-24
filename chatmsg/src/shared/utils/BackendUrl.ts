/** 构造 AgentRT 后端基路径 */
export const BackendUrl = {
  fromWindow(): string {
    if (typeof window === "undefined") return "/agentrt"
    return "/agentrt"
  },
  join(base: string, path: string): string {
    return `${base.replace(/\/$/, "")}/${path.replace(/^\//, "")}`
  },
  /** HTTP API 基址（占位：与主站 BackendUrl 对齐时可由宿主覆盖） */
  getHttpApiBase(): string {
    if (typeof window !== "undefined" && (window as unknown as { __HTTP_API_BASE__?: string }).__HTTP_API_BASE__) {
      return (window as unknown as { __HTTP_API_BASE__: string }).__HTTP_API_BASE__
    }
    return ""
  },
  getBackendUrl(): string {
    if (typeof window === "undefined") return ""
    return window.location.origin
  },
}