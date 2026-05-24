import { ToastArk } from "../widget/toast/ToastArk"
import { SessionLocal } from "./SessionLocal"

interface SyncDraft {
  session: Array<{ id: string }>
  [key: string]: unknown
}

/** 归档结果 */
export type ArchiveResult = { ok: true } | { ok: false; error: string }
/** 删除结果，成功时可选返回下一个会话 id */
export type DeleteResult = { ok: true; nextId?: string } | { ok: false; error: string }

/** 会话操作依赖：sync 读/写、SDK 归档/删除、当前会话 id、paramsDir、navigate、错误与语言 */
export interface SessionActionsDeps {
  syncSessionGet: (id: string) => { parentID?: string } | undefined
  syncSessions: () => Array<{ id: string }>
  syncSet: (fn: (state: SyncDraft) => SyncDraft) => void
  sdkSessionUpdate: (params: { sessionID: string; time: { archived: number } }) => Promise<unknown>
  sdkSessionDelete: (params: { sessionID: string }) => Promise<{ data: unknown }>
  currentSessionID: () => string | undefined
  paramsDir: () => string | undefined
  navigate: (path: string) => void
  errorMessage: (err: unknown) => string
  language: { t: (key: string) => string }
}

/** Vue 版 produce：直接修改 draft（Vue reactive 天然支持） */
function produce<T>(fn: (draft: T) => void): (state: T) => T {
  return (state: T) => {
    fn(state)
    return state
  }
}

/** 会话归档与删除：调用 SDK、更新 sync、归档/删除后导航到父会话或相邻会话 */
export class SessionActions {
  /** 归档指定会话并从列表移除，若当前在看该会话则导航到父或相邻 */
  async archive(deps: SessionActionsDeps, sessionID: string): Promise<ArchiveResult> {
    const session = deps.syncSessionGet(sessionID)
    if (!session) return { ok: false, error: "session not found" }

    try {
      await deps.sdkSessionUpdate({ sessionID, time: { archived: Date.now() } })

      deps.syncSet(produce((draft: SyncDraft) => {
        const i = draft.session.findIndex((s) => s.id === sessionID)
        if (i !== -1) draft.session.splice(i, 1)
      }) as unknown as (state: SyncDraft) => SyncDraft)

      if (deps.currentSessionID() !== sessionID) return { ok: true }
      if (session.parentID) { deps.navigate(`/${deps.paramsDir()}/session/${session.parentID}`); return { ok: true } }
      const sessions = deps.syncSessions()
      const index = sessions.findIndex((s) => s.id === sessionID)
      const nextSession = index === -1 ? undefined : (sessions[index + 1] ?? sessions[index - 1])
      if (nextSession) { deps.navigate(`/${deps.paramsDir()}/session/${nextSession.id}`); return { ok: true } }
      deps.navigate(`/${deps.paramsDir()}/session`)
      return { ok: true }
    } catch (err: unknown) {
      ToastArk.showToast({ title: deps.language.t("common.requestFailed"), description: deps.errorMessage(err) })
      return { ok: false, error: String(err) }
    }
  }

  /** 删除指定会话并从 sync 移除，若当前在看该会话则导航 */
  async delete(deps: SessionActionsDeps, sessionID: string): Promise<DeleteResult> {
    const session = deps.syncSessionGet(sessionID)
    if (!session) return { ok: false, error: "session not found" }

    const sessions = deps.syncSessions()
    const nextSession = SessionLocal.nextSessionAfterDelete(
      sessions as Parameters<typeof SessionLocal.nextSessionAfterDelete>[0],
      sessionID,
    )

    try {
      const result = await deps.sdkSessionDelete({ sessionID })
      if (!result.data) return { ok: false, error: "delete failed" }

      deps.syncSet(produce((draft: SyncDraft) => {
        SessionLocal.deleteSessionLocal(draft as Parameters<typeof SessionLocal.deleteSessionLocal>[0], sessionID)
      }) as unknown as (state: SyncDraft) => SyncDraft)

      if (deps.currentSessionID() !== sessionID) return { ok: true }
      if (session.parentID) { deps.navigate(`/${deps.paramsDir()}/session/${session.parentID}`); return { ok: true } }
      if (nextSession) { deps.navigate(`/${deps.paramsDir()}/session/${nextSession.id}`); return { ok: true, nextId: nextSession.id } }
      deps.navigate(`/${deps.paramsDir()}/session`)
      return { ok: true }
    } catch (err: unknown) {
      ToastArk.showToast({ title: deps.language.t("session.delete.failed.title"), description: deps.errorMessage(err) })
      return { ok: false, error: String(err) }
    }
  }
}