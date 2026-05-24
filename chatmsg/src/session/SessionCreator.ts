import { decodeWorkspaceDirectoryFromUrl } from "../runtime/paths/SessionPathUtils"
import { postCreateSession } from "./SessionApi"
import { readAgentrtDefaultsFromEnv } from "./AgentrtHttp"
import type { AppInitialDetect } from "./types"
import type { Ref } from "vue"

/**
 * 路由为 `.../session/new` 时创建新会话并同步 URL、ref
 */
export class SessionCreator {
  static async runIfNewRoute(
    initial: AppInitialDetect,
    initialRouteIsNew: boolean,
    options: Ref<{ directory: string; sessionId: string; agent: string; model: { providerID: string; modelID: string } } | null>,
    sessionKeyRef: Ref<string>,
    onCreated: (created: { id: string; encodedDir: string }) => void,
    onError: () => void,
  ): Promise<void> {
    if (initial.mode !== "agentrt" || !initialRouteIsNew || !initial.encodedDir) {
      return
    }
    const dir = decodeWorkspaceDirectoryFromUrl(initial.encodedDir)
    if (!dir) {
      return
    }
    try {
      const created = await postCreateSession(dir, "chatmsg 联调")
      sessionKeyRef.value = created.id
      options.value = { directory: dir, sessionId: created.id, ...readAgentrtDefaultsFromEnv() }
      onCreated({ id: created.id, encodedDir: initial.encodedDir })
    } catch (e) {
      window.console.error("[chatmsg-demo] postCreateSession", e)
      onError()
    }
  }

  static replaceUrlAfterCreate(createdId: string, encodedDir: string): void {
    if (typeof window === "undefined") {
      return
    }
    const nextPath = `/${encodedDir}/session/${encodeURIComponent(createdId)}`
    const p = window.location.pathname.replace(/\/+$/, "") || "/"
    if (p === "/test.html" || p === "/" || p === "/index.html") {
      const u = new URL(window.location.href)
      u.searchParams.set("routerPath", nextPath)
      window.history.replaceState({}, "", `${u.pathname}?${u.searchParams.toString()}`)
    } else {
      window.history.replaceState({}, "", nextPath)
    }
  }
}
