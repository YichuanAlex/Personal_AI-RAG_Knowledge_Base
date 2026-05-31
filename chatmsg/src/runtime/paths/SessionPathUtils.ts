import { Encode } from "../../shared/agutils/Encode"

/** 会话路径解析（无工作区目录）：支持 `/session/:id`、`/session`、`/mainapp/:id` */
export function parseAgentrtSessionPath(path: string): { route: "session" | "mainapp"; sessionId: string } | null {
  const s = path.replace(/^\//, "")
  if (!s) return null
  const parts = s.split("/").filter(Boolean)
  if (parts.length === 0) return null
  const first = parts[0]
  if (first === "session") {
    return { route: "session", sessionId: parts[1] ?? "" }
  }
  if (first === "mainapp") {
    return { route: "mainapp", sessionId: parts[1] ?? "" }
  }
  // 兼容历史路径：`/:encodedDir/session/:id`、`/:encodedDir/mainapp/:id`
  const sessionIdx = parts.indexOf("session")
  if (sessionIdx >= 0) {
    return { route: "session", sessionId: parts[sessionIdx + 1] ?? "" }
  }
  const mainAppIdx = parts.indexOf("mainapp")
  if (mainAppIdx >= 0) {
    return { route: "mainapp", sessionId: parts[mainAppIdx + 1] ?? "" }
  }
  return null
}

export function encodeWorkspaceDirectoryForUrl(directory: string): string {
  return Encode.base64Encode(directory) ?? ""
}

export function decodeWorkspaceDirectoryFromUrl(encoded: string): string | undefined {
  try {
    const d = Encode.base64Decode(encoded)
    return d && d.length > 0 ? d : undefined
  } catch {
    return undefined
  }
}

/** 路由中持久化 id 与 `new` 的区分 */
export function persistedSessionIdFromRoute(segment: string | undefined): string | undefined {
  if (!segment || segment === "new") {
    return undefined
  }
  return segment
}
