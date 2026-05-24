import { inject, provide, type InjectionKey } from "vue"

export interface SessionListSidecarApi {
  invalidateVersion: () => number
  invalidateSessionList: () => void
  getQueriesVersion: () => number
  invalidateQueries: () => void
  pendingSessionIds: () => Set<string>
  addPendingSession: (id: string) => void
  removePendingSessions: (ids: Set<string>) => void
}

const noopSessionList: SessionListSidecarApi = {
  invalidateVersion: () => 0,
  invalidateSessionList: () => {},
  getQueriesVersion: () => 0,
  invalidateQueries: () => {},
  pendingSessionIds: () => new Set<string>(),
  addPendingSession: () => {},
  removePendingSessions: () => {},
}

const sessionListSymbol: InjectionKey<SessionListSidecarApi> = Symbol("SessionListContext")

/**
 * 会话列表 / 查询列表失效钩子上下文（Vue provide/inject）
 */
export class SessionListContext {
  static provide(value: SessionListSidecarApi) {
    provide(sessionListSymbol, value)
  }

  static use(): SessionListSidecarApi {
    return inject(sessionListSymbol, noopSessionList)
  }
}
