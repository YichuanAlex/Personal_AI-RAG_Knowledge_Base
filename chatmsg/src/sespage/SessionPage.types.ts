import type { Component } from "vue"
import type { AddCommentToContextInput } from "../session/types"
import type { UserMessage } from "../shared/sdk"
import type { FileSelection } from "../shared/types/file-workspace"
import type { Message, Part } from "../shared/sdk/client"

/** Getter：与 Solid Accessor 等价的无参函数 */
export type Getter<T> = () => T

/** 页面依赖：由宿主 useSessionPageDeps() 注入 */
export interface SessionPageDeps {
  layout: any
  local: ReturnType<typeof import("../runtime/providers/LocalProvider").useLocal>
  file: any
  sync: ReturnType<typeof import("../session/SyncContext").SyncContext["use"]>
  terminal: any
  dialog: ReturnType<(typeof import("../widget/dialog/Dialog").Dialog)["use"]>
  codeComponent: ReturnType<(typeof import("../widget/context/CodeComponent").CodeComponent)["use"]>
  command: ReturnType<typeof import("../runtime/providers/CommandProvider").useCommand>
  language: ReturnType<typeof import("../runtime/i18n/LanguageContext").useLanguage>
  params: Readonly<{ id?: string; dir?: string }>
  navigate: (path: string) => void
  sdk: ReturnType<typeof import("../runtime/sdk/SdkContext").useSDK>
  prompt: ReturnType<(typeof import("../prompt/PromptContext").PromptContext)["use"]>
  comments: ReturnType<typeof import("../runtime/providers/CommentsProvider").useComments>
  permission: ReturnType<typeof import("../session/PermissionContext").PermissionContext["use"]>
  globalSync: ReturnType<(typeof import("../runtime/sync/GlobalSyncContext").GlobalSyncContext)["use"]>
  hostedUser: ReturnType<(typeof import("../runtime/adapters/user").User)["use"]>
  getSessionBase: () => string
  agentLayout: ReturnType<(typeof import("../titlebar/AgentSessionLayout").AgentSessionLayout)["use"]>
  agentBehavior?: { onSessionCreated?: (session: import("../prompt/AgentPromptBehavior").SessionInfoForAgent) => void }
  handoff: import("../session/SessionHandoffStore").SessionHandoffStore
  directoryResolver: import("../session/DirectoryResolver").DirectoryResolver
  optimisticMessageHelper: import("../session/OptimisticMessageHelper").OptimisticMessageHelper
  commandRegistry: import("../runtime/commands/CommandRegistry").CommandRegistry
  dragHandlers: import("../review/DragHandlers").DragHandlers
  scrollCtrl: import("../session/ScrollController").ScrollController
  turnBackfill: import("../sesturn/TurnBackfill").TurnBackfill
  keyboardHandler: import("../session/KeyboardHandler").KeyboardHandler
  reviewDiffNav: import("../review/ReviewDiffNavigator").ReviewDiffNavigator
  titleEditor: import("../session/TitleEditor").TitleEditor
  scrollGesture: import("../session/ScrollGestureHandler").ScrollGestureHandler
  diffKindsComputer: import("../review/DiffKindsComputer").DiffKindsComputer
  sessionActions: import("../session/SessionCrud").SessionActions
  promptSubmitHandler: import("../prompt/PromptSubmitHandler").PromptSubmitHandler
  /**
   * 在提交 prompt 前调用（如占位会话先创建 agentrt session）。
   * 返回 false 时中止提交（可将错误写入 promptSubmitHandler.lastError）。
   */
  preparePromptSubmit?: (text: string) => Promise<boolean | void>
  /** 返回 true 时 handlers.abortSession 直接返回（如无真实会话可中断） */
  skipPromptAbort?: () => boolean
  /** 用户点击停止生成且 abort API 成功后回调 */
  onSessionAbort?: (info: { sessionId: string }) => void
  /** 发送前改写文本（宿主可选注入，将输入框显示文本转为后端约定格式）；在 preparePromptSubmit 之前调用 */
  transformBeforeSubmit?: (rawText: string) => string | Promise<string>
  /**
   * 将输入框 DOM 序列化为提交用纯文本（如把 chip span 展开为 `@patient:id`）。
   * 未设置时使用 `innerText`。
   */
  serializePromptForSubmit?: (inputEl: HTMLDivElement) => string
  /** 读取当前会话注入的 system 提示词（用于 prompt_async） */
  getSessionSystemPrompt?: () => string | undefined
  /** 更新当前会话注入的 system 提示词 */
  setSessionSystemPrompt?: (text: string) => void
}

export interface SessionPageRefs {
  inputRef: HTMLDivElement | undefined
  promptDock: HTMLDivElement | undefined
  scroller: HTMLDivElement | undefined
  titleRef: HTMLInputElement | undefined
  scrollSpyFrame: number | undefined
}

export interface SessionPageUi {
  responding: boolean
  pendingMessage: string | undefined
  scrollGesture: number
  autoCreated: boolean
}

export interface SessionPageTitle {
  draft: string
  editing: boolean
  saving: boolean
  menuOpen: boolean
  pendingRename: boolean
}

/** 输入区待发送附件（与 `PromptArea` 回形针选择对应） */
export interface PendingPromptFile {
  id: string
  file: File
}

export interface SessionPageStore {
  activeDraggable: string | undefined
  activeTerminalDraggable: string | undefined
  expanded: Record<string, boolean>
  messageId: string | undefined
  turnStart: number
  newSessionWorktree: string
  promptHeight: number
  /** 待随下一条 prompt 一并发送的本地文件 */
  pendingPromptFiles: PendingPromptFile[]
  /** 当前会话 db_query 数据源名称 */
  selectedDatasource: string
}

export interface SessionPageTree {
  reviewScroll: HTMLDivElement | undefined
  pendingDiff: string | undefined
  activeDiff: string | undefined
}

export interface SessionPageState {
  /** DirectoryResolver 解析后的工程目录（提交保存查询等 API 用） */
  resolvedProjectDirectory: Getter<string>
  request: Getter<{ id: string; sessionID: string } | undefined>
  ui: SessionPageUi
  setUi: <K extends keyof SessionPageUi>(key: K, value: SessionPageUi[K]) => void
  persistedSessionId: Getter<string | undefined>
  sessionKey: Getter<string>
  workspaceKey: Getter<string>
  workspaceTabs: Getter<{
    tabs: () => { all: string[]; active?: string }
    setAll: (v: string[]) => void
    setActive: (v: string | undefined) => void
    open: (v: string) => void
    close: (v: string) => void
    move: (id: string, index: number) => void
  }>
  tabs: Getter<{
    tabs: () => { all: string[]; active?: string }
    active: () => string | undefined
    all: () => string[]
    setAll: (v: string[]) => void
    setActive: (v: string | undefined) => void
    open: (v: string) => void
    close: (v: string) => void
    move: (id: string, index: number) => void
  }>
  view: Getter<{
    terminal: { opened: () => boolean; open: () => void; toggle: () => void; close: () => void }
    review: { open: () => string[] | undefined; setOpen: (paths: string[]) => void }
    setScroll: (tab: string, pos: { x: number; y: number }) => void
    scroll: (tab: string) => { x: number; y: number } | undefined
  }>
  centered: Getter<boolean>
  info: Getter<
    | {
        title?: string
        parentID?: string
        summary?: { files?: number }
        revert?: { messageID?: string }
        time?: { archived?: number }
      }
    | undefined
  >
  diffs: Getter<import("../shared/sdk/client").FileDiff[]>
  reviewCount: Getter<number>
  hasReview: Getter<boolean>
  revertMessageID: Getter<string | undefined>
  messages: Getter<Message[]>
  messagesReady: Getter<boolean>
  historyMore: Getter<boolean>
  historyLoading: Getter<boolean>
  title: SessionPageTitle
  setTitle: (updates: Partial<SessionPageTitle>) => void
  setTitleField: (key: string, value: unknown) => void
  store: SessionPageStore
  setStore: {
    <K extends keyof SessionPageStore>(key: K, value: SessionPageStore[K]): void
    (key: "expanded", map: Record<string, boolean>): void
    (key: "expanded", messageId: string, value: boolean | ((prev: boolean | undefined) => boolean)): void
  }
  userMessages: Getter<UserMessage[]>
  visibleUserMessages: Getter<UserMessage[]>
  lastUserMessage: Getter<UserMessage | undefined>
  renderedUserMessages: Getter<UserMessage[]>
  newSessionWorktree: Getter<string>
  activeMessage: Getter<UserMessage | undefined>
  kinds: Getter<Map<string, "add" | "del" | "mix">>
  diffFiles: Getter<string[]>
  diffsReady: Getter<boolean>
  contextOpen: Getter<boolean>
  openedTabs: Getter<string[]>
  tree: SessionPageTree
  setTree: ((updates: Partial<SessionPageTree>) => void) & ((key: keyof SessionPageTree, value: SessionPageTree[keyof SessionPageTree]) => void)
  activeTab: Getter<string>
  status: Getter<{ type: string }>
  /** PromptSubmitHandler 的 sending 状态，供按钮即时反映发送中状态 */
  sending: Getter<boolean>
  autoScroll: ReturnType<(typeof import("../widget/hooks/CreateAutoScroll").CreateAutoScroll)["create"]>
  refs: SessionPageRefs
}

export interface SessionPageHandlers {
  addAssistantMessage: (sessionID: string, content: string, directory: string) => void
  decide: (response: "once" | "always" | "reject") => void
  normalizeTab: (tab: string) => string
  normalizeTabs: (list: string[]) => string[]
  openTab: (value: string) => void
  setActiveMessage: (message: UserMessage | undefined) => void
  navigateMessageByOffset: (offset: number) => void
  selectionPreview: (path: string, selection: FileSelection) => string | undefined
  addSelectionToContext: (path: string, selection: FileSelection) => void
  addCommentToContext: (input: AddCommentToContextInput) => void
  fileTreeTab: () => "changes" | "all" | "preferences"
  setFileTreeTab: (value: "changes" | "all" | "preferences") => void
  showAllFiles: () => void
  setFileTreeTabValue: (value: string) => void
  openTitleEditor: () => void
  closeTitleEditor: () => void
  saveTitleEditor: () => Promise<void>
  archiveSession: (sessionID: string) => Promise<import("../session/SessionCrud").ArchiveResult>
  deleteSession: (sessionID: string) => Promise<import("../session/SessionCrud").DeleteResult>
  clearMessageHash: () => void
  resumeScroll: () => void
  anchor: (id: string) => string
  scrollToMessage: (message: { id: string }, behavior?: ScrollBehavior) => void
  applyHash: (behavior: ScrollBehavior) => void
  handleKeyDown: (event: KeyboardEvent) => void
  handleDragStart: (event: unknown) => void
  handleDragOver: (event: import("../runtime/stubs/SolidDndDraggable").DragEvent) => void
  handleDragEnd: () => void
  handleTerminalDragStart: (event: unknown) => void
  handleTerminalDragOver: (event: import("../runtime/stubs/SolidDndDraggable").DragEvent) => void
  handleTerminalDragEnd: () => void
  reviewDiffTop: (path: string) => number | undefined
  scrollToReviewDiff: (path: string) => boolean
  focusReviewDiff: (path: string) => void
  setScrollRef: (el: HTMLDivElement | undefined) => void
  markScrollGesture: (target?: EventTarget | null) => void
  hasScrollGesture: () => boolean
  scheduleScrollSpy: (container: HTMLDivElement) => void
  setInputRef: (el: HTMLDivElement | undefined) => void
  setPromptDockRef: (el: HTMLDivElement | undefined) => void
  setTitleRef: (el: HTMLInputElement | undefined) => void
  errorMessage: (err: unknown) => string
  /** 已有会话：提交用户输入并发起 prompt_async */
  submitPrompt: (text: string) => Promise<void>
  /** 从文件选择器加入待发送列表（类型/大小在内部校验） */
  addPromptAttachment: (file: File) => void
  /** 移除一条待发送附件 */
  removePromptAttachment: (id: string) => void
  /** 中断当前会话的 AI 处理 */
  abortSession: () => Promise<void>
}

/** 由外部已构建的 deps/state/handlers 拼装会话主列（如直接使用 SessionMainColumn）时的 props */
export interface BuiltSessionPageProps {
  deps: SessionPageDeps
  state: SessionPageState
  handlers: SessionPageHandlers
  abovePrompt?: Component | null
}

export type { Message, Part }
