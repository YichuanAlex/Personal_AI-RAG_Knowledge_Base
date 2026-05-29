import { Encode } from "../../shared/agutils/Encode"

/** `/:b64session/session/...` 的 session 段解析 */
export function parseAgentrtSessionPath(path: string): { encodedDirectory: string; sessionId: string } | null {
  const s = path.replace(/^\//, "")
  if (!s) {
    return null
  }
  const parts = s.split("/")
  const i = parts.indexOf("session")
  if (i < 1 || i + 1 >= parts.length) {
    return null
  }
  return { encodedDirectory: parts[i - 1] ?? "", sessionId: parts[i + 1] ?? "" }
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
