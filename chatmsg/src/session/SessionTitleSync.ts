/** 标题同步依赖：origin、sessionId、title */
export interface SessionTitleSyncDeps {
  origin: string
  sessionId: string
  title: string
}

/** 同步结果：成功或带 error 的失败 */
export type UpdateSessionTitleResult = { ok: true } | { ok: false; error: string }

/**
 * 将会话标题同步到 AgentRT chat_session；标题确定后（用户编辑或后端生成）调用。
 */
export class SessionTitleSync {
  constructor(
    private readonly fetchUpdate: (deps: SessionTitleSyncDeps) => Promise<UpdateSessionTitleResult>,
  ) {}

  /** 将标题 trim 后调用 fetchUpdate 同步到 AgentRT */
  async syncTitleToBackend(deps: SessionTitleSyncDeps): Promise<UpdateSessionTitleResult> {
    const trimmed = deps.title.trim()
    if (!trimmed) return { ok: false, error: "empty title" }
    return this.fetchUpdate({ ...deps, title: trimmed })
  }
}
