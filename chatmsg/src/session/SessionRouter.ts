import {
  decodeWorkspaceDirectoryFromUrl,
  parseAgentrtSessionPath,
  persistedSessionIdFromRoute,
} from "../runtime/paths/SessionPathUtils"
import type { AppInitialDetect, AppMode } from "./types"

/**
 * URL 路由与首屏模式解析
 */
export class SessionRouter {
  static readRoutePathLabel(): string {
    if (typeof window === "undefined") {
      return ""
    }
    const sp = new URLSearchParams(window.location.search)
    return sp.get("routerPath") || window.location.pathname
  }

  static showHomeFromWindow(): boolean {
    if (typeof window === "undefined") {
      return false
    }
    const label = this.readRoutePathLabel()
    if (parseAgentrtSessionPath(label)) {
      return false
    }
    const p = window.location.pathname.replace(/\/+$/, "") || "/"
    return p === "/test.html" || p === "/" || p === "/index.html"
  }

  static detectInitialMode(): AppInitialDetect {
    const path = this.readRoutePathLabel()
    const parsed = parseAgentrtSessionPath(path)
    if (!parsed) {
      return { mode: "agentrt" as AppMode }
    }
    const dir = decodeWorkspaceDirectoryFromUrl(parsed.encodedDirectory)
    if (!dir) {
      return { mode: "agentrt" as AppMode }
    }
    if (parsed.sessionId === "new") {
      return { mode: "agentrt" as AppMode, encodedDir: parsed.encodedDirectory, sessionId: "new", routeIsNew: true }
    }
    const sid = persistedSessionIdFromRoute(parsed.sessionId)
    if (!sid) {
      return { mode: "agentrt" as AppMode }
    }
    return { mode: "agentrt" as AppMode, encodedDir: parsed.encodedDirectory, sessionId: sid }
  }
}
