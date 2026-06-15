import { computed, reactive, ref, type ComputedRef } from "vue"
import { CreateAutoScroll } from "../widget/hooks/CreateAutoScroll"
import type { UserMessage } from "../shared/sdk"
import { Base64 } from "../shared/utils/Base64"
import type { PendingPromptFile, SessionPageDeps, SessionPageState } from "./SessionPage.types"
import { SessionRouteId } from "../session/SessionRouteId"
import { isHiddenPlanHandoffUserTurn } from "../sesturn/turnPlanHandoff"

const emptyUserMessages: UserMessage[] = []

function createSessionPageState(deps: SessionPageDeps): SessionPageState {
  const persistedSessionId: ComputedRef<string | undefined> = computed(() =>
    SessionRouteId.persistedFromRoute(deps.params.id),
  )
  const sessionKey = computed(() => `${deps.params.dir}${persistedSessionId.value ? "/" + persistedSessionId.value : ""}`)
  const workspaceKey = computed(() => deps.params.dir ?? "")
  const workspaceTabs = computed(() => deps.layout.tabs(workspaceKey.value))
  const tabs = computed(() => deps.layout.tabs(sessionKey.value))
  const view = computed(() => deps.layout.view(sessionKey.value))

  const resolvedProjectDirectory = computed(() =>
    deps.directoryResolver.resolve({
      dir: deps.params.dir,
      decodeDir: (encoded: string) => Base64.decode(encoded) ?? "",
      projectsList: () => deps.layout.projects.list(),
      getChildProjectId: (dir: string) => deps.globalSync.child(dir, { bootstrap: false })[0].project,
      getProjectWorktree: (id: string) => deps.globalSync.data.project.find((p) => p.id === id)?.worktree,
    }),
  )

  const request = computed(() => {
    const sessionID = persistedSessionId.value
    if (!sessionID) return
    const next = deps.sync.data.permission[sessionID]?.[0]
    if (!next) return
    if (next.tool) return
    return next
  })

  const ui = reactive({
    responding: false,
    pendingMessage: undefined as string | undefined,
    scrollGesture: 0,
    autoCreated: false,
  })

  const centered = computed(() => !persistedSessionId.value || !deps.layout.fileTree.opened())

  const info = computed(() =>
    persistedSessionId.value ? deps.sync.session.get(persistedSessionId.value) : undefined,
  )
  const diffs = computed(() =>
    persistedSessionId.value ? (deps.sync.data.session_diff[persistedSessionId.value] ?? []) : [],
  )
  const reviewCount = computed(() => Math.max(info.value?.summary?.files ?? 0, diffs.value.length))
  const hasReview = computed(() => reviewCount.value > 0)
  const revertMessageID = computed(() => info.value?.revert?.messageID)
  const messages = computed(() =>
    persistedSessionId.value ? (deps.sync.data.message[persistedSessionId.value] ?? []) : [],
  )
  const messagesReady = computed(() => {
    const id = persistedSessionId.value
    if (!id) return true
    return deps.sync.data.message[id] !== undefined
  })
  const historyMore = computed(() => {
    const id = persistedSessionId.value
    if (!id) return false
    return deps.sync.session.history.more(id)
  })
  const historyLoading = computed(() => {
    const id = persistedSessionId.value
    if (!id) return false
    return deps.sync.session.history.loading(id)
  })

  const title = reactive({
    draft: "",
    editing: false,
    saving: false,
    menuOpen: false,
    pendingRename: false,
  })

  const store = reactive({
    activeDraggable: undefined as string | undefined,
    activeTerminalDraggable: undefined as string | undefined,
    expanded: {} as Record<string, boolean>,
    messageId: undefined as string | undefined,
    turnStart: 0,
    newSessionWorktree: "main",
    promptHeight: 0,
    pendingPromptFiles: [] as PendingPromptFile[],
    selectedDatasource: "",
  })

  const userMessages = computed(() => messages.value.filter((m) => m.role === "user") as UserMessage[])

  const visibleUserMessages = computed(() => {
    const revert = revertMessageID.value
    if (!revert) return userMessages.value
    return userMessages.value.filter((m) => m.id < revert)
  })

  const lastUserMessage = computed(() => visibleUserMessages.value.at(-1))

  const renderedUserMessages = computed(() => {
    const msgs = visibleUserMessages.value.filter(
      (m) => !isHiddenPlanHandoffUserTurn(m, (id) => deps.sync.data.part[id]),
    )
    const start = store.turnStart
    if (start <= 0) return msgs
    if (start >= msgs.length) return emptyUserMessages
    return msgs.slice(start)
  })

  const newSessionWorktree = computed(() => {
    if (store.newSessionWorktree === "create") return "create"
    const project = deps.sync.project
    if (project && deps.sync.data.path.directory !== project.worktree) return deps.sync.data.path.directory
    return "main"
  })

  const activeMessage = computed(() => {
    if (!store.messageId) return lastUserMessage.value
    const found = visibleUserMessages.value?.find((m) => m.id === store.messageId)
    return found ?? lastUserMessage.value
  })

  const kinds = computed(() => deps.diffKindsComputer.compute(diffs.value))
  const diffFiles = computed(() => diffs.value.map((d) => d.file))
  const diffsReady = computed(() => {
    const id = persistedSessionId.value
    if (!id) return true
    if (!hasReview.value) return true
    return deps.sync.data.session_diff[id] !== undefined
  })

  const idle = { type: "idle" as const }
  const status = computed(() => deps.sync.data.session_status[persistedSessionId.value ?? ""] ?? idle)

  const contextPanelEnabled = computed(() => deps.agentLayout?.contextPanelEnabled?.() ?? true)
  const contextOpen = computed(
    () =>
      contextPanelEnabled.value &&
      (tabs.value.active() === "context" || tabs.value.all().includes("context")),
  )
  const openedTabs = computed(() => tabs.value.all().filter((tab: string) => tab !== "context"))

  const tree = reactive({
    reviewScroll: undefined as HTMLDivElement | undefined,
    pendingDiff: undefined as string | undefined,
    activeDiff: undefined as string | undefined,
  })

  const activeTab = computed(() => {
    const active = tabs.value.active()
    if (active === "context") return "context"
    if (active && deps.file.pathFromTab(active)) {
      if (!active.startsWith("file://")) return active
      return deps.file.tab(active)
    }
    const first = openedTabs.value[0]
    if (first) return first
    if (contextOpen.value) return "context"
    return "empty"
  })

  const autoScroll = CreateAutoScroll.create({
    working: () => {
      const sid = persistedSessionId.value
      if (!sid) return false
      const status = deps.sync.data.session_status[sid]
      return status?.type !== "idle"
    },
    overflowAnchor: "dynamic",
  })

  const refs = reactive<SessionPageState["refs"]>({
    inputRef: undefined,
    promptDock: undefined,
    scroller: undefined,
    titleRef: undefined,
    scrollSpyFrame: undefined,
  })

  const setUi = <K extends keyof typeof ui>(key: K, value: (typeof ui)[K]) => {
    ui[key] = value
  }

  const setTitle = (updates: Partial<typeof title>) => {
    Object.assign(title, updates)
  }

  const setTitleField = (key: string, value: unknown) => {
    ;(title as Record<string, unknown>)[key] = value
  }

  const setStore: SessionPageState["setStore"] = (...args: unknown[]) => {
    if (args.length === 3 && args[0] === "expanded") {
      const id = args[1] as string
      const v = args[2] as boolean | ((p: boolean | undefined) => boolean)
      const prev = store.expanded[id]
      store.expanded[id] = typeof v === "function" ? (v as (p: boolean | undefined) => boolean)(prev) : v
      return
    }
    if (args.length === 2 && args[0] === "expanded" && typeof args[1] === "object" && args[1] !== null) {
      store.expanded = { ...(args[1] as Record<string, boolean>) }
      return
    }
    const key = args[0] as keyof typeof store
    store[key] = args[1] as never
  }

  const setTree: SessionPageState["setTree"] = (a: unknown, b?: unknown) => {
    if (typeof a === "object" && a !== null && b === undefined) {
      Object.assign(tree, a)
      return
    }
    ;(tree as Record<string, unknown>)[a as string] = b
  }

  return {
    resolvedProjectDirectory: () => resolvedProjectDirectory.value,
    request: () => request.value,
    ui,
    setUi,
    persistedSessionId: () => persistedSessionId.value,
    sessionKey: () => sessionKey.value,
    workspaceKey: () => workspaceKey.value,
    workspaceTabs: () => workspaceTabs.value,
    tabs: () => tabs.value,
    view: () => view.value,
    centered: () => centered.value,
    info: () => info.value,
    diffs: () => diffs.value,
    reviewCount: () => reviewCount.value,
    hasReview: () => hasReview.value,
    revertMessageID: () => revertMessageID.value,
    messages: () => messages.value,
    messagesReady: () => messagesReady.value,
    historyMore: () => historyMore.value,
    historyLoading: () => historyLoading.value,
    title,
    setTitle,
    setTitleField,
    store,
    setStore,
    userMessages: () => userMessages.value,
    visibleUserMessages: () => visibleUserMessages.value,
    lastUserMessage: () => lastUserMessage.value,
    renderedUserMessages: () => renderedUserMessages.value,
    newSessionWorktree: () => newSessionWorktree.value,
    activeMessage: () => activeMessage.value,
    kinds: () => kinds.value,
    diffFiles: () => diffFiles.value,
    diffsReady: () => diffsReady.value,
    contextOpen: () => contextOpen.value,
    openedTabs: () => openedTabs.value,
    tree,
    setTree,
    activeTab: () => activeTab.value,
    status: () => status.value,
    sending: () => deps.promptSubmitHandler.sending.value,
    autoScroll,
    refs,
  }
}

export class PageState {
  static create(deps: SessionPageDeps): SessionPageState {
    return createSessionPageState(deps)
  }
}
