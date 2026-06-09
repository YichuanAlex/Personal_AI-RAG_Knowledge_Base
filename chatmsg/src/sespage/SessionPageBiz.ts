import { h } from "vue"
import type { Component } from "vue"
import type { Message, Part } from "../shared/sdk/client"
import type { SessionPageDeps, SessionPageState } from "./SessionPage.types"
import { BackendUrl } from "../shared/utils/BackendUrl"
import { SqlExtractor } from "../session/SqlExtractor"
import { ExportUtils } from "../sesturn/SessionTurnExport"
import { ToastArk } from "../widget/toast/ToastArk"
import ShareSession from "../session/ShareSession.vue"
import InjectPromptDialog from "../session/InjectPromptDialog.vue"

/**
 * 会话页面业务逻辑（导出、分享、SQL 等），避免与 page-types 中的 SessionPageHandlers 接口同名冲突。
 */
export class SessionPageBiz {
  static getParts(messageID: string, deps: SessionPageDeps): Part[] | undefined {
    return (deps.sync.data.part as Record<string, Part[]>)[messageID]
  }

  /**
   * 取出指定 user message 对应的 assistant「最终回复」文本（路线 1 改造）
   *
   * 改造前：合并该轮 assistant 全部 text part 为一段输出。会把工具调用前的过渡语
   *（"我先帮你查一下…"）一起拼进来，复制/导出文档时夹杂多余文字。
   *
   * 改造后：反向扫描该轮 assistant 全部 part，命中第一段非空 text part 即返回，
   * 与 chatmsg 的 SummaryPanel/ChatActions 复制按钮取值保持一致——所见即所得。
   *
   * @param messageID 用户消息 ID（一轮 turn 的锚点）
   * @returns 最终回复文本，找不到时返回空串
   */
  static getResponseText(messageID: string, state: SessionPageState, deps: SessionPageDeps): string {
    const allMsgs = state.messages() as Message[]
    const idx = allMsgs.findIndex((m) => m.id === messageID)
    if (idx < 0) return ""
    let lastUntilIdx = allMsgs.length - 1
    for (let i = idx + 1; i < allMsgs.length; i++) {
      if (allMsgs[i].role === "user") {
        lastUntilIdx = i - 1
        break
      }
    }
    for (let mi = lastUntilIdx; mi > idx; mi--) {
      const m = allMsgs[mi]
      if (!m || m.role !== "assistant") continue
      const parts = SessionPageBiz.getParts(m.id, deps)
      if (!parts) continue
      for (let pi = parts.length - 1; pi >= 0; pi--) {
        const p = parts[pi]
        if (p?.type === "text" && "text" in p) {
          const text = (p as { text: string }).text?.trim() ?? ""
          if (text.length > 0) return text
        }
      }
    }
    return ""
  }

  static async callAnalyzeSql(sqls: string[], context?: string, timeoutMs = 60_000) {
    try {
      const res = await fetch(`${BackendUrl.getHttpApiBase()}/queries/analyze-sql`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ sqls, context }),
        signal: AbortSignal.timeout(timeoutMs),
      })
      if (res.ok) return await res.json()
    } catch {
      /* fallback below */
    }
    return {
      sqls,
      sqlTitles: sqls.map((_, i) => `SQL ${i + 1}`),
      suggestedName: context || "未命名查询",
      suggestedDescription: "",
      suggestedTags: [],
      generated: false,
    }
  }

  static createExportHandlers(state: SessionPageState, deps: SessionPageDeps) {
    const getResponseTextLocal = (msgID: string) => SessionPageBiz.getResponseText(msgID, state, deps)

    const onExportDocx = (msgID: string) => {
      const text = getResponseTextLocal(msgID)
      if (!text) {
        ToastArk.showToast({ title: "未找到回复内容", variant: "error" })
        return
      }
      void ExportUtils.exportToDocx(text, state.info()?.title)
    }

    const onExportPdf = (msgID: string) => {
      const text = getResponseTextLocal(msgID)
      if (!text) {
        ToastArk.showToast({ title: "未找到回复内容", variant: "error" })
        return
      }
      void ExportUtils.exportToPdfFromText(text, state.info()?.title)
    }

    const onSaveLocal = (msgID: string) => {
      const text = getResponseTextLocal(msgID)
      if (!text) {
        ToastArk.showToast({ title: "未找到回复内容", variant: "error" })
        return
      }
      ExportUtils.saveAsMarkdown(text, state.info()?.title)
    }

    return { onExportDocx, onExportPdf, onSaveLocal }
  }

  static createSaveQueryHandlers(
    state: SessionPageState,
    deps: SessionPageDeps,
    invalidateQueries: () => void,
  ) {
    const openSaveQueryDialog = (sqls: string[], context?: string) => {
      const SaveQueryDialog = deps.agentLayout?.SaveQueryDialog as Component | undefined
      if (!SaveQueryDialog) {
        ToastArk.showToast({ title: "当前页面未启用查询保存", variant: "error" })
        return
      }
      const directory = state.resolvedProjectDirectory()
      const analyzePromise = sqls.length > 0 ? SessionPageBiz.callAnalyzeSql(sqls, context) : undefined

      deps.dialog.show(() =>
        h(SaveQueryDialog, {
          directory,
          initialName: context || "",
          initialSqlList: sqls,
          analyzePromise,
          defaultScope: "personal",
          userId: deps.hostedUser.user()?.id,
          onSaved: () => invalidateQueries(),
        }),
      )
    }

    const handleSessionSaveAsQuery = () => {
      if (!deps.agentLayout?.SaveQueryDialog) {
        ToastArk.showToast({ title: "当前页面未启用查询保存", variant: "error" })
        return
      }
      const messages = state.messages() as Message[]
      const getPartsLocal = (id: string) => SessionPageBiz.getParts(id, deps)
      const sqls = SqlExtractor.extractSqlFromSession(messages, getPartsLocal)
      const title = state.info()?.title
      void openSaveQueryDialog(sqls, title)
    }

    const handleTurnSaveAsQuery = (messageID: string) => {
      const allMessages = state.messages() as Message[]
      const userMsg = allMessages.find((m) => m.id === messageID)
      let sqls: string[] = []
      if (userMsg) {
        const idx = allMessages.indexOf(userMsg)
        const assistants: Message[] = []
        for (let i = idx + 1; i < allMessages.length; i++) {
          if (allMessages[i].role === "user") break
          assistants.push(allMessages[i])
        }
        sqls = SqlExtractor.extractSqlFromTurn(assistants, (id) => SessionPageBiz.getParts(id, deps))
      }
      const context = state.info()?.title
      void openSaveQueryDialog(sqls, context)
    }

    return { handleSessionSaveAsQuery, handleTurnSaveAsQuery }
  }

  static createInjectPromptHandlers(deps: SessionPageDeps) {
    const handleInjectPrompt = () => {
      const initialText = deps.getSessionSystemPrompt?.() ?? ""
      deps.dialog.show(() =>
        h(InjectPromptDialog, {
          initialText,
          onClose: () => deps.dialog.close(),
          onApply: (text: string) => {
            deps.setSessionSystemPrompt?.(text.trim())
            deps.dialog.close()
            ToastArk.showToast({ title: "已更新注入提示词", variant: "success" })
          },
        }),
      )
    }

    return { handleInjectPrompt }
  }

  static createShareHandler(
    state: SessionPageState,
    deps: SessionPageDeps,
    getDialogContainerStyle: (() => Record<string, string> | undefined) | undefined,
  ) {
    const handleShareSession = (userMessageID?: string) => {
      const sessionID = state.persistedSessionId()
      if (!sessionID) {
        ToastArk.showToast({ title: "无法分享：当前无会话", variant: "error" })
        return
      }
      deps.dialog.show(() =>
        h(ShareSession, {
          sessionId: sessionID,
          userMessageId: userMessageID,
          userId: deps.hostedUser.user()?.id ?? "",
          containerStyle: getDialogContainerStyle?.(),
        }),
      )
    }
    return { handleShareSession }
  }
}
