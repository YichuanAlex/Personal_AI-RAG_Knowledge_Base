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
    directory: string,
    options: Ref<{ directory: string; sessionId: string; agent: string; model: { providerID: string; modelID: string } } | null>,
    sessionKeyRef: Ref<string>,
    onCreated: (created: { id: string }) => void,
    onError: () => void,
  ): Promise<void> {
    if (initial.mode !== "agentrt" || !initialRouteIsNew || !directory) {
      return
    }
    try {
      const created = await postCreateSession(directory, "chatmsg 联调")
      sessionKeyRef.value = created.id
      options.value = { directory, sessionId: created.id, ...readAgentrtDefaultsFromEnv() }
      onCreated({ id: created.id })
    } catch (e) {
      window.console.error("[chatmsg-demo] postCreateSession", e)
      onError()
    }
  }

  static replaceUrlAfterCreate(createdId: string): void {
    if (typeof window === "undefined") {
      return
    }
    const nextPath = `/session/${encodeURIComponent(createdId)}`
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
