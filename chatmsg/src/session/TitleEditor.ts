import { SessionApi } from "./SessionApi"

/** 标题编辑依赖：sessionID、infoTitle、draft、saving、setTitle、titleRef、sessionUpdate、syncRename、showError、getSessionBase */
export interface TitleEditorDeps {
  sessionID: () => string | undefined
  infoTitle: () => string | undefined
  titleDraft: () => string
  titleSaving: () => boolean
  setTitle: (updates: Record<string, unknown>) => void
  setTitleField: (key: string, value: unknown) => void
  titleRef: () => HTMLInputElement | undefined
  sessionUpdate: (params: { sessionID: string; title: string }) => Promise<unknown>
  syncRename: (sessionID: string, title: string) => void
  showError: (err: unknown) => void
  getSessionBase: () => string
}

/** 会话标题内联编辑：打开/关闭/保存，并同步 SDK 与 SessionApi */
export class TitleEditor {
  /** 进入编辑态并聚焦选中标题输入框 */
  open(deps: TitleEditorDeps): void {
    if (!deps.sessionID()) return
    deps.setTitle({ editing: true, draft: deps.infoTitle() ?? "" })
    requestAnimationFrame(() => {
      deps.titleRef()?.focus()
      deps.titleRef()?.select()
    })
  }

  /** 未在保存时退出编辑态 */
  close(deps: TitleEditorDeps): void {
    if (deps.titleSaving()) return
    deps.setTitle({ editing: false, saving: false })
  }

  /** 提交新标题：调用 sessionUpdate、syncRename、SessionApi.updateSessionTitle */
  async save(deps: TitleEditorDeps): Promise<void> {
    const sessionID = deps.sessionID()
    if (!sessionID) return
    if (deps.titleSaving()) return

    const next = deps.titleDraft().trim()
    if (!next || next === (deps.infoTitle() ?? "")) {
      deps.setTitle({ editing: false, saving: false })
      return
    }

    deps.setTitleField("saving", true)
    try {
      await deps.sessionUpdate({ sessionID, title: next })
      deps.syncRename(sessionID, next)
      deps.setTitle({ editing: false, saving: false })
      SessionApi.updateSessionTitle(deps.getSessionBase(), sessionID, next).catch(() => {})
    } catch (err: unknown) {
      deps.setTitleField("saving", false)
      deps.showError(err)
    }
  }
}
