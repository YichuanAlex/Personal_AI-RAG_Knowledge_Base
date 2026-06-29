import { produce } from "immer"
import type { DragEvent } from "../runtime/stubs/SolidDndDraggable"
import { ToastArk } from "../widget/toast/ToastArk"
import { unref } from "vue"
import { Binary } from "../shared/agutils/Binary"
import type { FileSelection } from "../shared/types/file-workspace"
import { FileContextSelection } from "../shared/utils/FileContextSelection"
import { SessionLocal } from "../session/SessionLocal"
import { ErrorMessage } from "../shared/utils/ErrorMessage"
import { Identifier } from "../shared/utils/Identifier"
import { randomUUID } from "../shared/utils/secureRandom"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { SessionPageDeps, SessionPageState, SessionPageHandlers } from "./SessionPage.types"
import type { TitleEditorDeps } from "../session/TitleEditor"
import type { AddCommentToContextInput } from "../session/types"
import { createTabNormalizer, getScrollDeps as buildScrollDeps, getBackfillDeps as buildBackfillDeps } from "./SharedBuilders"
import { CHAT_UPLOAD_MAX_FILES, CHAT_UPLOAD_MAX_TOTAL_BYTES } from "../prompt/chatUploadConstants"
import { assertAllowedUpload, buildPromptPartsForUpload, buildWorkspaceFileRefParts, extractDocxWithMammoth } from "../prompt/chatUploadParts"
import { consumePendingGroupRouting, detectMixedGroupRouting, resolveGroupRoutingForSubmit } from "../session/groupRouting"
import { readGroupMemberMentionsFromComposer } from "../prompt/group-member-chip"
import { resolvePromptGroupForSubmit } from "../session/promptGroup"

const scrollGestureWindowMs = 250

/**
 * 创建会话页面的所有事件/业务回调（模块内实现，对外请用 PageHandlers.create）。
 * 将 deps、state 与各单例（scrollCtrl、turnBackfill、titleEditor、sessionActions 等）组装成 SessionPageHandlers。
 */
function createSessionPageHandlers(
  deps: SessionPageDeps,
  state: SessionPageState,
): SessionPageHandlers {
  /** 调度一次轮次回填（确定首屏从哪条消息开始显示） */
  const scheduleTurnBackfill = (): void => {
    deps.turnBackfill.schedule(buildBackfillDeps(state))
  }

  /** 滚动控制器依赖构建 */
  const scrollDeps = () => buildScrollDeps(state, scheduleTurnBackfill)

  const resumeScroll = (): void => deps.scrollCtrl.resumeScroll(scrollDeps())
  const scrollToMessage = (message: { id: string }, behavior: ScrollBehavior = "smooth"): void =>
    deps.scrollCtrl.scrollToMessage(scrollDeps(), message, behavior)

  const errorMessage = (err: unknown): string =>
    ErrorMessage.formatErrorMessage(err, (k) => deps.language.t(k as Parameters<typeof deps.language.t>[0]))

  const { normalizeTab, normalizeTabs } = createTabNormalizer(deps.file.tab)

  /** 标题编辑器所需的依赖（sessionID、info、draft、sync、toast 等） */
  const getTitleEditorDeps = (): TitleEditorDeps => ({
    sessionID: () => state.persistedSessionId(),
    infoTitle: () => state.info()?.title,
    titleDraft: () => state.title.draft,
    titleSaving: () => state.title.saving,
    setTitle: (updates) => state.setTitle(updates as Partial<typeof state.title>),
    setTitleField: (key, value) => state.setTitleField(key, value),
    titleRef: () => state.refs.titleRef,
    sessionUpdate: (p) => deps.sdk.client.session.update(p),
    syncRename: (sid, t) =>
      deps.sync.set(produce((draft) => { SessionLocal.renameSessionLocal(draft, sid, t) })),
    showError: (err: unknown) =>
      ToastArk.showToast({
        title: deps.language.t("common.requestFailed"),
        description: errorMessage(err),
      }),
    getSessionBase: deps.getSessionBase,
  })

  /** 会话操作（归档、删除）所需的依赖 */
  const getActionDeps = (): import("../session/SessionCrud").SessionActionsDeps => ({
    syncSessionGet: (id) => deps.sync.session.get(id) as { parentID?: string } | undefined,
    syncSessions: () => deps.sync.data.session ?? [],
    syncSet: (fn) => deps.sync.set(fn as Parameters<typeof deps.sync.set>[0]),
    sdkSessionUpdate: (p) => deps.sdk.client.session.update(p),
    sdkSessionDelete: (p) => deps.sdk.client.session.delete(p) as Promise<{ data: unknown }>,
    currentSessionID: () => state.persistedSessionId(),
    paramsDir: () => deps.params.dir,
    navigate: deps.navigate,
    errorMessage,
    language: deps.language as unknown as { t: (key: string) => string },
  })

  /** 评审 diff 导航所需的依赖（reviewScroll、viewSetScroll、reviewOpen 等） */
  const getReviewNavDeps = (): import("../review/ReviewDiffNavigator").ReviewDiffNavigatorDeps => ({
    reviewScroll: () => state.tree.reviewScroll,
    viewSetScroll: (tab, pos) => state.view().setScroll(tab, pos),
    reviewOpen: () => state.view().review.open(),
    reviewSetOpen: (paths) => state.view().review.setOpen(paths),
    setTree: (updates) => state.setTree(updates),
  })

  /** 根据文件路径与行选区生成预览文本（最多前两行），用于上下文/评论展示 */
  const selectionPreview = (path: string, selection: FileSelection): string | undefined => {
    const content = deps.file.get(path)?.content?.content
    if (!content) return undefined
    const start = Math.max(1, Math.min(selection.startLine, selection.endLine))
    const end = Math.max(selection.startLine, selection.endLine)
    const lines = content.split("\n").slice(start - 1, end)
    if (lines.length === 0) return undefined
    return lines.slice(0, 2).join("\n")
  }

  /** 拖拽（消息/终端）所需的依赖 */
  const getDragDeps = (): import("../review/DragHandlers").DragHandlerDeps => ({
    setActiveDraggable: (id) => state.setStore("activeDraggable", id),
    setActiveTerminalDraggable: (id) => state.setStore("activeTerminalDraggable", id),
    tabs: state.tabs,
    terminal: deps.terminal,
  })

  const markScrollGesture = (target?: EventTarget | null): void => {
    const root = state.refs.scroller
    if (!root) return
    const el = target instanceof Element ? target : undefined
    const nested = el?.closest("[data-scrollable]")
    if (nested && nested !== root) return
    state.setUi("scrollGesture", Date.now())
  }

  const getPromptSubmitRuntime = async () => {
    const baseAgent = deps.local.agent.current()?.name ?? ""
    const agent = deps.resolvePromptSubmitAgent
      ? await deps.resolvePromptSubmitAgent(baseAgent)
      : baseAgent
    return {
      sessionId: state.persistedSessionId(),
      directory: deps.params.dir,
      store: deps.sync.data as unknown as SessionDataStore,
      agent,
      model: {
        providerID: deps.local.model.current()?.provider?.id ?? "",
        modelID: deps.local.model.current()?.id ?? "",
      },
    }
  }

  return {
    addAssistantMessage: (sessionID: string, content: string, directory: string): void => {
      deps.optimisticMessageHelper.addAssistantMessage({
        sessionID,
        content,
        directory,
        projectDirectory: unref(deps.sdk.directory),
        agentName: deps.local.agent.current()?.name ?? "",
        modelID: deps.local.model.current()?.id ?? "",
        providerID: deps.local.model.current()?.provider?.id ?? "",
        syncSet: (recipe) => deps.sync.set(produce(recipe)),
        globalSyncChild: (dir) => deps.globalSync.child(dir) as [unknown, (fn: (d: unknown) => void) => void],
        identifierAscending: (tag) => Identifier.ascending(tag as "message"),
        binarySearch: <T,>(arr: T[], id: string, key: (m: T) => string) =>
          Binary.search(arr, id, key),
      })
    },

    decide: (response: "once" | "always" | "reject"): void => {
      const perm = state.request()
      if (!perm) return
      if (state.ui.responding) return
      state.setUi("responding", true)
      deps.sdk.client.permission
        .respond({ sessionID: perm.sessionID, permissionID: perm.id, response })
        .catch((err: unknown) => {
          ToastArk.showToast({
            title: deps.language.t("common.requestFailed"),
            description: errorMessage(err),
          })
        })
        .finally(() => state.setUi("responding", false))
    },

    normalizeTab,
    normalizeTabs,

    openTab: (value: string): void => {
      const next = normalizeTab(value)
      state.tabs().open(next)
      const path = deps.file.pathFromTab(next)
      if (path) deps.file.load(path)
    },

    setActiveMessage: (message: import("../shared/sdk").UserMessage | undefined): void => {
      state.setStore("messageId", message?.id)
    },

    navigateMessageByOffset: (offset: number): void => {
      const msgs = state.visibleUserMessages()
      if (msgs.length === 0) return
      const current = state.activeMessage()
      const currentIndex = current ? msgs.findIndex((m) => m.id === current.id) : -1
      const targetIndex =
        currentIndex === -1 ? (offset > 0 ? 0 : msgs.length - 1) : currentIndex + offset
      if (targetIndex < 0 || targetIndex >= msgs.length) return
      if (targetIndex === msgs.length - 1) {
        resumeScroll()
        return
      }
      state.autoScroll.pause()
      scrollToMessage(msgs[targetIndex], "auto")
    },

    selectionPreview,

    addSelectionToContext: (path: string, selection: FileSelection): void => {
      const preview = selectionPreview(path, selection)
      deps.prompt.context.add({ type: "file", path, selection, preview })
    },

    addCommentToContext: (input: AddCommentToContextInput): void => {
      const selection = FileContextSelection.fromLines(input.selection)
      const preview = input.preview ?? selectionPreview(input.file, selection)
      const saved = deps.comments.add({
        file: input.file,
        selection: input.selection,
        comment: input.comment,
      })
      deps.prompt.context.add({
        type: "file",
        path: input.file,
        selection,
        comment: input.comment,
        commentID: saved.id,
        commentOrigin: input.origin,
        preview,
      })
    },

    fileTreeTab: () => deps.layout.fileTree.tab(),
    setFileTreeTab: (value: "changes" | "all" | "preferences") =>
      deps.layout.fileTree.setTab(value),

    showAllFiles: (): void => {
      if (deps.layout.fileTree.tab() !== "changes") return
      deps.layout.fileTree.setTab("all")
    },

    setFileTreeTabValue: (value: string): void => {
      if (value !== "changes" && value !== "all" && value !== "preferences") return
      deps.layout.fileTree.setTab(value as "changes" | "all" | "preferences")
    },

    openTitleEditor: () => deps.titleEditor.open(getTitleEditorDeps()),
    closeTitleEditor: () => deps.titleEditor.close(getTitleEditorDeps()),
    saveTitleEditor: () => deps.titleEditor.save(getTitleEditorDeps()),

    archiveSession: (sessionID: string) => deps.sessionActions.archive(getActionDeps(), sessionID),
    deleteSession: (sessionID: string) => deps.sessionActions.delete(getActionDeps(), sessionID),

    clearMessageHash: () => deps.scrollCtrl.clearMessageHash(),
    resumeScroll,
    anchor: (id: string) => deps.scrollCtrl.anchor(id),
    scrollToMessage,
    applyHash: (behavior: ScrollBehavior) => deps.scrollCtrl.applyHash(scrollDeps(), behavior),

    handleKeyDown: (event: KeyboardEvent) =>
      deps.keyboardHandler.handleKeyDown(
        {
          inputRef: () => state.refs.inputRef,
          dialogActive: () => !!deps.dialog.active,
          terminalOpened: () => state.view().terminal.opened(),
          markScrollGesture: (t?: EventTarget | null) => markScrollGesture(t),
        },
        event,
      ),

    handleDragStart: (event: unknown) => deps.dragHandlers.handleDragStart(getDragDeps(), event),
    handleDragOver: (event: DragEvent) => deps.dragHandlers.handleDragOver(getDragDeps(), event),
    handleDragEnd: () => deps.dragHandlers.handleDragEnd(getDragDeps()),
    handleTerminalDragStart: (event: unknown) =>
      deps.dragHandlers.handleTerminalDragStart(getDragDeps(), event),
    handleTerminalDragOver: (event: DragEvent) =>
      deps.dragHandlers.handleTerminalDragOver(getDragDeps(), event),
    handleTerminalDragEnd: () => deps.dragHandlers.handleTerminalDragEnd(getDragDeps()),

    reviewDiffTop: (path: string) => deps.reviewDiffNav.diffTop(getReviewNavDeps(), path),
    scrollToReviewDiff: (path: string) => deps.reviewDiffNav.scrollTo(getReviewNavDeps(), path),
    focusReviewDiff: (path: string) => deps.reviewDiffNav.focus(getReviewNavDeps(), path),

    setScrollRef: (el: HTMLDivElement | undefined): void => {
      state.refs.scroller = el
      state.autoScroll.scrollRef(el)
      deps.agentLayout?.setScrollRef?.(el)
    },

    markScrollGesture,

    hasScrollGesture: (): boolean =>
      Date.now() - state.ui.scrollGesture < scrollGestureWindowMs,

    scheduleScrollSpy: (container: HTMLDivElement): void => {
      state.refs.scrollSpyFrame = requestAnimationFrame(() => {
        state.refs.scrollSpyFrame = undefined
        const target = container
        if (!target) return
        const id = deps.scrollCtrl.getActiveMessageId(target)
        if (!id) return
        if (id === state.store.messageId) return
        state.setStore("messageId", id)
      })
    },

    setInputRef: (el: HTMLDivElement | undefined) => {
      state.refs.inputRef = el
    },
    setPromptDockRef: (el: HTMLDivElement | undefined) => {
      state.refs.promptDock = el
    },
    setTitleRef: (el: HTMLInputElement | undefined) => {
      state.refs.titleRef = el
    },

    errorMessage,

    addPromptAttachment: (file: File) => {
      if (deps.promptSubmitHandler.sending.value || deps.promptSubmitHandler.aborting.value) return
      deps.promptSubmitHandler.lastError.value = null
      try {
        assertAllowedUpload(file.name, file.size)
      } catch (e) {
        deps.promptSubmitHandler.lastError.value = e instanceof Error ? e.message : String(e)
        return
      }
      if (state.store.pendingPromptFiles.length >= CHAT_UPLOAD_MAX_FILES) {
        deps.promptSubmitHandler.lastError.value = deps.language.t("prompt.attach.tooMany")
        return
      }
      state.store.pendingPromptFiles.push({ id: randomUUID(), file })
    },

    removePromptAttachment: (id: string) => {
      state.store.pendingPromptFiles = state.store.pendingPromptFiles.filter((x) => x.id !== id)
    },

    submitPrompt: async (text: string, wsChips?: import("../prompt/workspace-file-chip").WorkspaceFileMention[]) => {
      const userText = text.trim()
      const snapshot = [...state.store.pendingPromptFiles]
      const prepText = userText || snapshot[0]?.file.name || " "
      const transformed = deps.transformBeforeSubmit ? await deps.transformBeforeSubmit(prepText) : prepText
      const submitText = deps.transformBeforeSubmit ? transformed.trim() : userText
      const prep = await deps.preparePromptSubmit?.(transformed)
      if (prep === false) return

      if (!submitText && snapshot.length === 0) return

      for (const { file: f } of snapshot) {
        try {
          assertAllowedUpload(f.name, f.size)
        } catch (e) {
          deps.promptSubmitHandler.lastError.value = e instanceof Error ? e.message : String(e)
          return
        }
      }

      let est = submitText.length
      for (const { file: f } of snapshot) est += f.size
      if (est > CHAT_UPLOAD_MAX_TOTAL_BYTES) {
        deps.promptSubmitHandler.lastError.value = deps.language.t("prompt.attach.totalTooLarge")
        return
      }

      let parts: Awaited<ReturnType<typeof buildPromptPartsForUpload>>
      try {
        parts = await buildPromptPartsForUpload(
          snapshot.map((x) => x.file),
          submitText,
          extractDocxWithMammoth,
        )
      } catch (e) {
        deps.promptSubmitHandler.lastError.value = e instanceof Error ? e.message : String(e)
        return
      }

      // 工作区文件 chip → 带来源.文本 区间的 file part，渲染端整体高亮 `@绝对路径`（含空格）
      if (wsChips && wsChips.length) {
        const textPart = parts.find((p) => p.type === "text") as
          | { type: "text"; text: string }
          | undefined
        const refText = textPart?.text ?? submitText
        const refParts = buildWorkspaceFileRefParts(wsChips, refText)
        console.log("[submitPrompt] wsChips=", wsChips.length, "refParts=", refParts.length, "refText=", refText.slice(0, 80))
        parts.push(...refParts)
      }

      const restorePending = () => {
        state.store.pendingPromptFiles = snapshot
      }
      const clearPending = () => {
        state.store.pendingPromptFiles = []
      }

      const mentionEl = state.refs.inputRef
      const mentionSeatIds = mentionEl
        ? readGroupMemberMentionsFromComposer(mentionEl).map((m) => m.seatId)
        : []
      const pending = consumePendingGroupRouting()
      const mixed = detectMixedGroupRouting(pending, mentionSeatIds)
      if (mixed) {
        deps.promptSubmitHandler.lastError.value = mixed
        restorePending()
        return
      }
      const groupRouting = resolveGroupRoutingForSubmit(pending, mentionSeatIds)
      const sid = state.persistedSessionId()
      const dir = deps.params.dir
      if (mentionSeatIds.length && !groupRouting) {
        deps.promptSubmitHandler.lastError.value = "未能解析 @ 成员路由，请重试"
        restorePending()
        return
      }
      const group = await resolvePromptGroupForSubmit(sid, dir, groupRouting)
      if (groupRouting && !group) {
        deps.promptSubmitHandler.lastError.value = "当前会话未绑定群组，无法 @ 成员"
        restorePending()
        return
      }

      await deps.promptSubmitHandler.submitParts(parts, await getPromptSubmitRuntime(), {
        onSuccessClearPending: clearPending,
        onFailureRestore: restorePending,
        group,
      })
    },

    abortSession: async () => {
      if (deps.skipPromptAbort?.()) return
      const sid = (await getPromptSubmitRuntime()).sessionId
      if (sid) {
        deps.onSessionAbort?.({ sessionId: sid })
      }
      await deps.promptSubmitHandler.abort(await getPromptSubmitRuntime())
    },
  }
}

/**
 * 会话页事件处理器构建器
 *
 * 负责把状态与依赖组合成统一的页面交互处理器集合。
 *
 * 核心功能：
 * - 构建页面交互回调
 * - 汇聚滚动、拖拽、导航、标题编辑等行为
 * - 统一错误提示与上下文写入路径
 */
export class PageHandlers {
  /**
   * 创建会话页处理器
   *
   * @param deps - 页面依赖
   * @param state - 页面状态
   * @returns 处理器集合
   */
  static create(
    deps: SessionPageDeps,
    state: SessionPageState,
  ): SessionPageHandlers {
    // 统一从单入口构建 handlers，避免页面层散落拼装逻辑
    return createSessionPageHandlers(deps, state)
  }
}
