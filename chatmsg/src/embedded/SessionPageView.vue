<script setup lang="ts">
import type { UserMessage, SessionStatus, Todo } from "../shared/sdk"
import { computed, nextTick, onBeforeUnmount, onMounted, provide, reactive, ref, watch } from "vue"
import { PageState } from "../sespage/PageState"
import { PageHandlers } from "../sespage/PageHandlers"
import { SessionMainColumn } from "../sespage/SessionMainColumn"
import { PromptSubmitHandler } from "../prompt/PromptSubmitHandler"
import { GlobalSyncContext } from "../runtime/sync/GlobalSyncContext"
import { MarkedContext } from "../markdown/context/MarkedContext"
import { SessionDataContext, type SessionDataStore } from "../session/SessionDataContext"
import { A2uiHttpConfig } from "../shared/a2ui/A2uiHttpConfig"
import { provideAgentrtSessionDirectory } from "../session/AgentrtSessionDirectory"
import {
  readAgentrtDefaultsFromEnv,
  readAgentrtUserIdFromEnv,
  readAgentrtUserCodeFromEnv,
  getAgentrtHttpPrefix,
  setAgentrtHttpPrefix,
  withDirectory,
  configuredDefaultAgentFromConfig,
} from "../session/AgentrtHttp"
import { useSessionSSE } from "../session/useSessionSSE"
import {
  postPromptAsync,
  fetchSessionMeta,
  fetchSessionMessages,
  fetchAgentrtConfig,
  postCreateSession,
  postQuestionReply,
  postQuestionReject,
  fetchPendingInteracts,
  fetchAllSessionStatus,
  fetchSessionTodos, setUserId, setUserCode,
  ensureGroupBoundForSession,
  startGroup,
  stopGroupSession,
  fetchGroupDetail,
  fetchGroupStatus,
} from "../session/SessionApi"
import {
  migratePickerStateToSession,
  clearPreSessionPickerState,
  readAgentPickerDisplayMode,
  readPendingGroupId,
  preSessionPickerKey,
  pickerStorageKey,
  readPickerAgent,
  writePickerAgent,
  readPickerModel,
  writePickerModel,
  readSessionPickerGroupId,
  isGroupPickerMode,
} from "../prompt/agentPickerDisplayMode"
import { setPersistedSessionTodos } from "../session/sessionTodoUiState"
import { consumePendingGroupRouting } from "../session/groupRouting"
import { resolvePromptGroupForSubmit } from "../session/promptGroup"
import { buildPromptPartsForUpload, extractDocxWithMammoth, type PromptPartBody } from "../prompt/chatUploadParts"
import { applyApiMessagesToStore } from "../session/ApiMessageAdapter"
import { publishA2uiSurfaceStore, publishA2uiResolvedSurfaceIds } from "../shared/a2ui/a2uiSurfaceStoreBridge"
import type { PendingInteractItem } from "../session/SessionApi"
import { buildSessionPageDeps } from "./BuildSessionPageDeps"
import type { DataStore } from "./BuildSessionPageDeps"
import { createEmbeddedDialogApi } from "./createEmbeddedDialogApi"
import EmbeddedDialogHost from "./EmbeddedDialogHost.vue"
import type { SessionPageViewProps } from "./SessionPageView.types"
import { MDT_EMBED_PENDING_SESSION_ID } from "./SessionPageView.types"
import { ChatmsgToolEventsKey, type ChatmsgToolEvents } from "../msgpart/tools/toolEvents"
import { applyRestAuthBootstrapIfNeeded } from "../session/restAuthInject"
import type { ShortcutItem } from "../sespage/SessionMainColumn.types"
import { randomUUID } from "../shared/utils/secureRandom"
import {ToastArk} from "../widget/toast/Toast";
import Icon from "../widget/icon/Icon.vue"

const props = withDefaults(defineProps<SessionPageViewProps>(), {
  apiBase: "/agentrt",
  embedFirstTurnCreateSession: false,
  pendingSessionId: MDT_EMBED_PENDING_SESSION_ID,
  bootstrapPromptText: "",
  bootstrapPromptFiles: () => [],
  bodyFontSize: "13px",
})

watch(
  () => props.userId?.trim() || readAgentrtUserIdFromEnv() || null,
  (uid) => setUserId(uid ? String(uid) : null),
  { immediate: true },
)

watch(
  () => props.userCode?.trim() || readAgentrtUserCodeFromEnv() || null,
  (code) => setUserCode(code ? String(code) : null),
  { immediate: true },
)

const emit = defineEmits<{
  shortcutClick: [shortcut: ShortcutItem]
  bootstrapPromptConsumed: []
  bootstrapSkillsConsumed: []
}>()

function pendingSessionKey(): string {
  return props.pendingSessionId ?? MDT_EMBED_PENDING_SESSION_ID
}

// ===== Store / params / agent/model =====
const store = reactive<DataStore>({
  session: [],
  session_status: {},
  session_diff: {},
  permission: {},
  question: {},
  surface: {},
  message: {},
  part: {},
} as DataStore)

const params = reactive({ id: props.sessionId ?? undefined, dir: props.directory })

/** 每嵌入实例独立 handler，避免 PageSingletons 共享导致 setTransport/abort 落到错误的 SSE */
const sessionPagePromptHandler = new PromptSubmitHandler()

const serverConfigAgent = ref<string | undefined>(undefined)

const defaultModel = computed(() => props.defaultModel ?? readAgentrtDefaultsFromEnv().model)

function configuredDefaultAgent(): string {
  const fromServer = serverConfigAgent.value?.trim()
  if (fromServer) return fromServer
  if (props.defaultAgent?.trim()) return props.defaultAgent.trim()
  return readAgentrtDefaultsFromEnv().agent
}

function isWelcomeSessionContext(sessionId?: string): boolean {
  const sid = sessionId?.trim()
  return !sid || sid === pendingSessionKey()
}

/** 已有会话：只读该会话上次选择；欢迎页：服务端 defaultAgent */
function resolveInitialAgent(sessionId?: string): string {
  const sid = sessionId?.trim()
  if (sid && sid !== pendingSessionKey()) {
    const fromSession = readPickerAgent(sid)
    if (fromSession) return fromSession
    return configuredDefaultAgent()
  }
  const preKey = pickerStorageKey(undefined, props.directory)
  const fromPre = readPickerAgent(preKey)
  if (fromPre) return fromPre
  return configuredDefaultAgent()
}

function applyWelcomeDefaultAgent(): void {
  if (!isWelcomeSessionContext(props.sessionId)) return
  const preKey = pickerStorageKey(undefined, props.directory)
  if (readAgentPickerDisplayMode(preKey) === "group") return
  if (readPickerAgent(preKey)) return
  selectedAgent.value = configuredDefaultAgent()
}

function applySessionPickerAgent(sessionId: string | undefined): void {
  void applySessionPickerAgentAsync(sessionId)
}

async function applySessionPickerAgentAsync(sessionId: string | undefined): Promise<void> {
  const sid = sessionId?.trim()
  if (!sid || sid === pendingSessionKey()) return
  if (readAgentPickerDisplayMode(sid) === "group") {
    return
  }
  const stored = readPickerAgent(sid)
  selectedAgent.value = stored ?? configuredDefaultAgent()
}

function applyWelcomeDefaultModel(): void {
  if (!isWelcomeSessionContext(props.sessionId)) return
  const preKey = pickerStorageKey(undefined, props.directory)
  const stored = readPickerModel(preKey)
  if (stored) return // 欢迎页已有存储的模型选择，保留
  selectedModel.value = defaultModel.value
}

function applySessionPickerModel(sessionId: string | undefined): void {
  const sid = sessionId?.trim()
  if (!sid || sid === pendingSessionKey()) return
  const stored = readPickerModel(sid)
  if (stored) {
    selectedModel.value = stored
  } else {
    // 没有存储的模型选择时，从消息历史恢复或用默认值
    recoverModelFromMessages(sid)
  }
}

/** 群会商提交用 coordinator；绝不写入 selectedAgent，避免底部 picker 变成 MDT秘书 */
async function resolvePromptSubmitAgent(baseAgent: string): Promise<string> {
  const sid = params.id
  const dir = props.directory
  if (!sid || !dir || sid === pendingSessionKey() || !isGroupPickerMode(sid, dir)) {
    return baseAgent
  }
  try {
    const status = await fetchGroupStatus(sid, dir)
    const fromStatus = status?.group?.coordinator?.trim()
    if (fromStatus) return fromStatus
    const groupId = readSessionPickerGroupId(sid)
    if (groupId) {
      const detail = await fetchGroupDetail(groupId, dir)
      const fromDetail = detail?.coordinator?.trim()
      if (fromDetail) return fromDetail
    }
  } catch {
    /* ignore */
  }
  return baseAgent
}

async function loadAgentrtServerConfig(dir: string): Promise<void> {
  try {
    const config = await fetchAgentrtConfig(dir)
    deps.globalSync.data.config = config
    const da = configuredDefaultAgentFromConfig(config)
    if (da) serverConfigAgent.value = da
    if (isWelcomeSessionContext(props.sessionId)) {
      applyWelcomeDefaultAgent()
    }
  } catch {
    /* ignore */
  }
}

/** 已有会话：从 per-session storage 读上次模型；欢迎页：从 pre-session storage 读，兜底用 defaultModel */
function resolveInitialModel(sessionId?: string): { modelID: string; providerID: string } {
  const sid = sessionId?.trim()
  if (sid && sid !== pendingSessionKey()) {
    const fromSession = readPickerModel(sid)
    if (fromSession) return fromSession
    return defaultModel.value
  }
  const preKey = pickerStorageKey(undefined, props.directory)
  const fromPre = readPickerModel(preKey)
  if (fromPre) return fromPre
  return defaultModel.value
}

function persistPickerAgent(name: string, sessionIdOverride?: string) {
  const trimmed = name?.trim()
  if (!trimmed) return
  const sid = sessionIdOverride ?? params.id
  const storageKey = pickerStorageKey(
    sid && sid !== pendingSessionKey() ? sid : undefined,
    props.directory,
  )
  if (storageKey && readAgentPickerDisplayMode(storageKey) === "group") {
    return
  }
  writePickerAgent(storageKey, trimmed)
}

function persistPickerModel(model: { modelID: string; providerID: string }, sessionIdOverride?: string) {
  if (!model?.modelID || !model?.providerID) return
  const sid = sessionIdOverride ?? params.id
  const storageKey = pickerStorageKey(
    sid && sid !== pendingSessionKey() ? sid : undefined,
    props.directory,
  )
  writePickerModel(storageKey, model)
}

const selectedAgent = ref(resolveInitialAgent(props.sessionId))
const selectedModel = ref(resolveInitialModel(props.sessionId))

watch(selectedAgent, (name) => {
  if (name?.trim()) persistPickerAgent(name)
})

watch(
  selectedModel,
  (m) => {
    if (m?.modelID && m?.providerID) persistPickerModel(m)
  },
  { deep: true },
)

watch(
  () => [props.bootstrapAgentName, props.directory, props.sessionId] as const,
  ([agentName, dir, sid]) => {
    const agent = agentName?.trim()
    if (!agent || !isWelcomeSessionContext(sid)) return
    selectedAgent.value = agent
    const preKey = pickerStorageKey(undefined, dir)
    writePickerAgent(preKey, agent)
  },
  { immediate: true },
)

watch(() => props.sessionId, (id) => {
  params.id = id ?? undefined
  if (isWelcomeSessionContext(id)) {
    applyWelcomeDefaultAgent()
    applyWelcomeDefaultModel()
  } else {
    applySessionPickerAgent(id)
    applySessionPickerModel(id)
  }
})
watch(() => props.apiBase, (base) => {
  if (base) setAgentrtHttpPrefix(base)
}, { immediate: true })

watch(() => props.directory, (dir) => {
  params.dir = dir
  if (dir) void loadAgentrtServerConfig(dir)
}, { immediate: true })

provideAgentrtSessionDirectory(() => props.directory)

async function syncEmbedRestAuth(sessionId: string | undefined) {
  if (!sessionId || sessionId === pendingSessionKey()) return
  const result = await applyRestAuthBootstrapIfNeeded(
    sessionId,
    props.directory,
    props.restAuthBootstrap,
  )
  if (result.ok) return
  if (props.onRestAuthRequired) {
    const reason = result.message === "logged_out" ? "logged_out" as const : "inject_failed" as const
    await props.onRestAuthRequired({ sessionId, reason, message: result.message })
  }
}

watch(
  () => [params.id, props.restAuthBootstrap] as const,
  () => {
    void syncEmbedRestAuth(params.id)
  },
  { immediate: true },
)

// ===== A2uiHttpConfig 暂存/恢复 =====
const savedA2uiPrefix = A2uiHttpConfig.prefix
const savedA2uiGetDirectory = A2uiHttpConfig.getDirectory
const savedA2uiGetAgent = A2uiHttpConfig.getAgent
const savedA2uiGetExtraHeaders = A2uiHttpConfig.getExtraHeaders

A2uiHttpConfig.prefix = props.apiBase
A2uiHttpConfig.getDirectory = () => props.directory
A2uiHttpConfig.getAgent = () => selectedAgent.value
A2uiHttpConfig.getExtraHeaders = () => {
  const uid = (props.userId ?? readAgentrtUserIdFromEnv()) || null
  return uid ? { "X-Agentrt-User-Id": String(uid) } : null
}

async function mdtFirstTurnPreparePromptSubmit(text: string): Promise<boolean | void> {
  const pend = pendingSessionKey()
  if ((params.id ?? "") !== pend) return
  const h = sessionPagePromptHandler
  h.lastError.value = null
  try {
    const created = await postCreateSession(props.directory, text.slice(0, 50) || "MDT 对话")
    const sid = created.id
    const preKey = preSessionPickerKey(props.directory)
    const wasGroupMode = readAgentPickerDisplayMode(preKey) === "group"
    migratePickerStateToSession(props.directory, sid)
    if (store.message[pend] !== undefined) delete store.message[pend]
    params.id = sid
    if (!wasGroupMode) {
      writePickerAgent(sid, selectedAgent.value)
      persistPickerAgent(selectedAgent.value, sid)
    }
    writePickerModel(sid, selectedModel.value)
    persistPickerModel(selectedModel.value, sid)
    if (store.message[sid] === undefined) store.message[sid] = []
    if (props.onSessionCreated) await props.onSessionCreated(sid)
    void syncEmbedRestAuth(sid)
  } catch (e) {
    h.lastError.value = e instanceof Error ? e.message : String(e)
    return false
  }
}

function wrapExternalPrepareSubmit(
  orig?: (t: string) => Promise<boolean | void>,
): ((t: string) => Promise<boolean | void>) | undefined {
  if (!orig) return undefined
  return async (text: string) => {
    const before = params.id
    const r = await orig(text)
    if (r === false) return false
    const after = params.id
    if (after && after !== before && props.onSessionCreated) await props.onSessionCreated(after)
    return r
  }
}

const preparePromptSubmitEffective = async (text: string): Promise<boolean | void> => {
  const hostPrep = wrapExternalPrepareSubmit(props.preparePromptSubmit)
  if (hostPrep) {
    const hostResult = await hostPrep(text)
    if (hostResult === false) return false
  }
  const dir = props.directory
  const sid = params.id
  if (dir && sid && sid !== pendingSessionKey()) {
    if (isGroupPickerMode(sid, dir)) {
      await ensureGroupBoundForSession(
        sid,
        dir,
        selectedAgent.value,
        readSessionPickerGroupId(pickerStorageKey(sid, dir)),
      )
    } else {
      try {
        await stopGroupSession(sid, dir)
      } catch {
        /* ignore — 幂等解除会商 */
      }
    }
  }
  if (props.embedFirstTurnCreateSession) {
    return mdtFirstTurnPreparePromptSubmit(text)
  }
  return undefined
}

const skipPromptAbortEffective =
  props.skipPromptAbort
  ?? (props.embedFirstTurnCreateSession ? () => (params.id ?? "") === pendingSessionKey() : undefined)

// ===== Deps / State / Handlers =====
const embeddedDialog = createEmbeddedDialogApi()

const deps = buildSessionPageDeps(store, params, { agent: selectedAgent, model: selectedModel }, {
  navigate: props.navigate,
  /** 与 apiBase 一致，避免嵌入场景只改了 api-base 却仍以默认前缀请求 abort */
  getSessionBase: props.getSessionBase ?? (() => props.apiBase),
  i18nDict: props.i18nDict,
  preparePromptSubmit: preparePromptSubmitEffective,
  skipPromptAbort: skipPromptAbortEffective,
  onSessionAbort: props.onSessionAbort,
  newSessionView: props.newSessionView,
  transformBeforeSubmit: props.transformBeforeSubmit,
  serializePromptForSubmit: props.serializePromptForSubmit,
  dialog: embeddedDialog.api,
  resolvePromptSubmitAgent,
})
deps.promptSubmitHandler = sessionPagePromptHandler

const state = PageState.create(deps)
const handlers = PageHandlers.create(deps, state)

function optimisticPartsFromPromptBodies(parts: PromptPartBody[], oid: string, sid: string): unknown[] {
  const t0 = Date.now()
  return parts.map((p, i) => {
    const id = `part-${t0}-${i}`
    if (p.type === "text") {
      return { id, messageID: oid, sessionID: sid, type: "text", text: p.text }
    }
    return {
      id,
      messageID: oid,
      sessionID: sid,
      type: "file",
      mime: p.mime,
      url: p.url,
      filename: p.filename,
      source: p.source,
    }
  })
}

async function defaultWelcomeSubmit(text: string) {
  const dir = props.directory
  const h = deps.promptSubmitHandler
  const userText = text.trim()
  const pending = [...state.store.pendingPromptFiles]
  if (!userText && pending.length === 0) return
  if (h.sending.value || !dir) return
  h.sending.value = true
  h.lastError.value = null
  const titleBase = userText.slice(0, 50) || pending[0]?.file.name || "新的会话"
  try {
    const created = await postCreateSession(dir, titleBase)
    if (!created?.id) {
      h.sending.value = false
      h.lastError.value = "创建会话失败"
      return
    }
    const sid = created.id
    const pendingGroupId = readPendingGroupId(dir)
    const preKey = preSessionPickerKey(dir)
    const wasGroupMode = readAgentPickerDisplayMode(preKey) === "group"
    migratePickerStateToSession(dir, sid)
    let promptAgent = selectedAgent.value
    if (pendingGroupId && wasGroupMode) {
      try {
        const started = await startGroup(pendingGroupId, sid, dir)
        const coordinator = started?.coordinator?.trim()
        if (!coordinator) {
          h.sending.value = false
          h.lastError.value = "群组会商启动失败，请重试"
          return
        }
        promptAgent = coordinator
      } catch (e) {
        h.sending.value = false
        h.lastError.value = e instanceof Error ? e.message : "群组会商启动失败"
        console.warn("[welcomeSubmit] startGroup failed", pendingGroupId, e)
        return
      }
    }
    persistPickerModel(selectedModel.value, sid)
    if (!wasGroupMode) {
      writePickerAgent(sid, selectedAgent.value)
      persistPickerAgent(selectedAgent.value, sid)
    }
    const oid = `optimistic-${Date.now()}`
    store.message[sid] = [
      ...(store.message[sid] ?? []),
      {
        id: oid,
        sessionID: sid,
        role: "user",
        time: { created: Date.now() },
        agent: promptAgent,
        model: { providerID: selectedModel.value.providerID, modelID: selectedModel.value.modelID },
      } as UserMessage,
    ]

    const parts = await buildPromptPartsForUpload(
      pending.map((x) => x.file),
      userText,
      extractDocxWithMammoth,
    )
    store.part[oid] = optimisticPartsFromPromptBodies(parts, oid, sid) as never[]

    const groupRouting = consumePendingGroupRouting()
    const group = await resolvePromptGroupForSubmit(sid, dir, groupRouting)
    await postPromptAsync("", sid, dir, userText || pending[0]?.file.name || " ", {
      agent: promptAgent,
      model: { providerID: selectedModel.value.providerID, modelID: selectedModel.value.modelID },
    }, props.systemPrompt, parts, group)

    state.store.pendingPromptFiles = []

    if (props.onSessionCreated) await props.onSessionCreated(sid)
    void syncEmbedRestAuth(sid)

    const path = `/session/${sid}`
    props.navigate ? props.navigate(path) : (window.location.href = path)
  } catch (e) {
    h.lastError.value = e instanceof Error ? e.message : String(e)
    h.sending.value = false
  }
}

provide("welcome-context", {
  deps,
  state,
  handlers,
  onPromptSubmit: async (text: string) => {
    if (props.welcomeSubmit) await props.welcomeSubmit(text)
    else await defaultWelcomeSubmit(text)
  },
  sending: deps.promptSubmitHandler.sending,
  showSkillPicker: props.showSkillPicker ?? false,
  showConnectorPicker: props.showConnectorPicker ?? false,
  showDatasourcePicker: props.showDatasourcePicker ?? false,
  bootstrapSkillNames: () => props.bootstrapSkillNames ?? [],
  onBootstrapSkillsConsumed: () => emit("bootstrapSkillsConsumed"),
})

// ===== Context provides =====
GlobalSyncContext.provide(deps.globalSync)
MarkedContext.provide({})

// ===== Todo 执行进度轮询 =====
const todoPollTimer = ref<ReturnType<typeof setInterval> | undefined>(undefined)

function startTodoPolling(sid: string) {
  stopTodoPolling()
  todoPollTimer.value = setInterval(async () => {
    try {
      const todos = await fetchSessionTodos(sid, props.directory)
      // 含空列表：全部 completed 后 15s 整表删除时同步清除 DB 缓存；不覆盖 store.todo（SSE 为实时权威）
      setPersistedSessionTodos(sid, todos)
    } catch {
      /* 轮询失败忽略，下个周期重试 */
    }
  }, 2000)
}

function stopTodoPolling() {
  if (todoPollTimer.value !== undefined) {
    clearInterval(todoPollTimer.value)
    todoPollTimer.value = undefined
  }
}

const sessionCtx = SessionDataContext.provide({
  data: store,
  directory: props.directory,
  getCurrentAgentName: () => selectedAgent.value ?? "",
  onSwitchCurrentAgent: (agent) => {
    if (!agent) return
    selectedAgent.value = agent
    persistPickerAgent(agent)
  },
  onQuestionReply: ({ requestID, answers }) => postQuestionReply(requestID, props.directory, answers),
  onQuestionReject: ({ requestID }) => postQuestionReject(requestID, props.directory),
  requestScrollToBottom: () => state.autoScroll.forceScrollToBottom(),
  onOpenChildSessionOverlay: openChildSessionOverlay,
})
Object.assign(sessionCtx, { locale: "zh-CN", t: deps.language.t })
provide("i18n", { locale: "zh-CN", t: deps.language.t })

// ===== 写文件交互事件总线：注入深层工具组件（WriteBeginToolPart 等） =====
// 宿主通过 onFileCreated / onFileOpen props 订阅；未传则 no-op，工具组件安全忽略。
const toolEvents: ChatmsgToolEvents = {
  onWriteFileCreated: (info) => props.onFileCreated?.(info),
  onWriteFileOpen: (info) => props.onFileOpen?.(info),
}
provide(ChatmsgToolEventsKey, toolEvents)

const mainColumnRef = ref<InstanceType<typeof SessionMainColumn.View> | null>(null)

function getTodoDock() {
  return mainColumnRef.value?.getTodoDock?.() ?? null
}

const childOverlaySessionId = ref<string | undefined>(undefined)
const childOverlayTitle = computed(() => {
  const sid = childOverlaySessionId.value
  if (!sid) return ""
  const meta = store.session.find((s) => s.id === sid)
  return meta?.title ?? sid
})
function openChildSessionOverlay(sessionID: string) {
  if (!sessionID) return
  childOverlaySessionId.value = sessionID
}

function closeChildSessionOverlay() {
  childOverlaySessionId.value = undefined
}

function syncOrchestratorState(state: string) {
  ;(store as SessionDataStore & { orchestratorState?: string }).orchestratorState = state
}

// ===== SSE + Transport =====
function runPromptStopSideEffects(sessionId: string) {
  const dir = props.directory
  if (sessionId && sessionId !== pendingSessionKey()) {
    void fetchSessionTodos(sessionId, dir)
      .then((todos) => {
        setPersistedSessionTodos(sessionId, todos)
      })
      .catch(() => {})
  }
  getTodoDock()?.fetchOrchestratorStatus?.()
}

const sse = useSessionSSE({
  directory: () => props.directory,
  store,
  promptSubmitHandler: deps.promptSubmitHandler,
  sessionId: () => {
    const id = params.id ?? ""
    return id === pendingSessionKey() ? "" : id
  },
  onPromptStop: (info) => {
    runPromptStopSideEffects(info.sessionId)
    if (info.reason === "round-end" && props.onPromptStop) {
      props.onPromptStop({ sessionId: info.sessionId })
    }
  },
  onPromptStart: (info) => {
    if (props.onPromptStart) {
      props.onPromptStart(info)
    }
  },
  suppressSessionBusy: () => deps.promptSubmitHandler.shouldSuppressSessionBusy(),
  onOrchestratorStarted: (progress) => {
    syncOrchestratorState("RUNNING")
    getTodoDock()?.handleOrchestratorStarted(progress)
  },
  onOrchestratorProgress: (progress) => {
    syncOrchestratorState("RUNNING")
    getTodoDock()?.handleOrchestratorProgress(progress)
  },
  onOrchestratorPaused: (progress) => {
    syncOrchestratorState("PAUSED")
    getTodoDock()?.handleOrchestratorPaused(progress)
  },
  onOrchestratorCompleted: (progress) => {
    syncOrchestratorState("COMPLETED")
    getTodoDock()?.handleOrchestratorCompleted(progress)
  },
  onOrchestratorFailed: (progress) => {
    syncOrchestratorState("FAILED")
    getTodoDock()?.handleOrchestratorFailed(progress)
  },
  onAgentSwitch: (_agent) => {
    /* 智能体下拉仅用户手动选择，不跟运行时 agent 切换同步 */
  },
  requestScrollToBottom: () => state.autoScroll.forceScrollToBottom(),
  onPromptError: (errorMessage: string) => {
    deps.promptSubmitHandler.lastError.value = errorMessage
    ToastArk.showToast({
      title: deps.language.t("common.requestFailed"),
      description: errorMessage,
      variant: "error",
    })
  },
  rehydrateStatus: async (dir: string) => {
    try {
      return await fetchAllSessionStatus(dir)
    } catch {
      return {}
    }
  },
})

deps.promptSubmitHandler.setTransport({
  postPrompt: (sid, dir, legacyTextSummary, opts, partsOverride, group) =>
    postPromptAsync("", sid, dir, legacyTextSummary, opts, props.systemPrompt, partsOverride, group),
  abortApi: async (sid, dir) => {
    // 丢弃已排队未 flush 的 SSE，避免 abort 后迟到的 busy 覆盖乐观 idle
    sse.clearQueue()
    // 同步暂停后端编排器——必须在 abort fetch 之前
    getTodoDock()?.pauseOrchestrate?.()

    const base = deps.getSessionBase()
    const prefix = base ? `${base}` : getAgentrtHttpPrefix()
    const url = withDirectory(`${prefix}/session/${encodeURIComponent(sid)}/abort`, dir)
    const res = await fetch(url, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        /** 与 Server.resolveRequestContext 一致：防止中间层丢弃 POST 的 directory 查询串 */
        "X-Agentrt-Directory": encodeURIComponent(dir),
      },
      body: JSON.stringify({
        sessionID: sid,
        directory: dir,
      }),
    })
    if (!res.ok) {
      throw new Error(`POST abort failed: ${res.status} ${await res.text()}`)
    }
  },
})

// SSE todo.updated 更新 store.todo 后，同步到 globalSync.data.todo，
// 让 Dock（读取 globalSync）能实时获取 SSE 推送的待办状态变更
watch(
  () => store.todo,
  (todos) => {
    if (!todos) return
    const globalData = deps.globalSync.data as { todo?: Record<string, unknown[]> }
    if (!globalData.todo) globalData.todo = {}
    for (const [sessionId, list] of Object.entries(todos)) {
      globalData.todo[sessionId] = list as unknown[]
    }
  },
  { deep: true },
)

// 全部 completed 后 15s 等待期内列表仍非空，需继续轮询；SSE 推送空列表后停止
watch(
  () => store.todo,
  (todos) => {
    if (!todos || !todoPollTimer.value) return
    const sid = params.id
    if (!sid) return
    const list = todos[sid] as Todo[] | undefined
    if (Object.prototype.hasOwnProperty.call(todos, sid) && list?.length === 0) {
      stopTodoPolling()
    }
  },
  { deep: true },
)

async function rehydrateSessionRuntimeState(sid: string, dir: string) {
  try {
    const statusMap = await fetchAllSessionStatus(dir)
    for (const [sessionId, status] of Object.entries(statusMap)) {
      store.session_status[sessionId] = status as SessionStatus
    }
    const st = statusMap[sid]
    if (st && st.type !== "idle") {
      sessionPagePromptHandler.sending.value = true
    } else {
      // 会话已 idle（含后端无记录的情况），清除可能因 SSE 断连残留的发送态
      sessionPagePromptHandler.sending.value = false
      sessionPagePromptHandler.onSessionIdle()
    }
  } catch { /* ignore */ }

  try {
    const todos = await fetchSessionTodos(sid, dir)
    setPersistedSessionTodos(sid, todos)
    // 刷新/冷启动以 GET 为准（含空列表 = 已全部物理删除）
    if (!store.todo) store.todo = {}
    store.todo[sid] = todos
  } catch { /* ignore */ }
}

function applyPendingInteractsToStore(sid: string, items: PendingInteractItem[]): void {
  const sessionItems = items.filter((x) => x.sessionID === sid)
  if (sessionItems.length === 0) return

  for (const item of sessionItems) {
    const toolCtx = item.toolContext ? { messageID: item.toolContext.messageID, callID: item.toolContext.callID } : undefined

    switch (item.type) {
      case "surface": {
        const surfaceReq = {
          id: item.requestID,
          sessionID: item.sessionID,
          surfaceId: item.surfaceId ?? (item.payload?.formId as string) ?? "",
          tool: toolCtx,
        }
        if (!store.surface) store.surface = {}
        if (!store.surface[sid]) store.surface[sid] = []
        const existing = store.surface[sid].findIndex((s) => s.id === surfaceReq.id)
        if (existing >= 0) {
          store.surface[sid][existing] = surfaceReq
        } else {
          store.surface[sid].push(surfaceReq)
        }
        break
      }
      case "question": {
        const questions = (item.payload?.questions ?? []) as import("../session/SessionDataContext").QuestionInfoLite[]
        const questionReq = {
          id: item.requestID,
          sessionID: item.sessionID,
          questions: questions.map((q) => ({
            question: q.question ?? "",
            header: q.header ?? "",
            type: q.type ?? "choice",
            options: (q.options ?? []) as Array<{ label: string; description: string }>,
            multiple: q.multiple,
            custom: q.custom,
            minDate: q.minDate,
            maxDate: q.maxDate,
            minTime: q.minTime,
            maxTime: q.maxTime,
            min: q.min,
            max: q.max,
            step: q.step,
            unit: q.unit,
            placeholder: q.placeholder,
            maxLength: q.maxLength,
          })),
          tool: toolCtx,
        }
        if (!store.question) store.question = {}
        if (!store.question[sid]) store.question[sid] = []
        const existing = store.question[sid].findIndex((q) => q.id === questionReq.id)
        if (existing >= 0) {
          store.question[sid][existing] = questionReq
        } else {
          store.question[sid].push(questionReq)
        }
        break
      }
    }
  }
  publishA2uiSurfaceStore(store.surface)
}

async function loadPersistedSessionMessages(sid: string, dir: string) {
  try {
    const meta = await fetchSessionMeta("", sid, dir)
    if (meta?.id) store.session = [meta] as DataStore["session"]
  } catch { /* ignore */ }
  try {
    const rows = await fetchSessionMessages("", sid, dir)
    applyApiMessagesToStore(store, sid, rows)
  } catch (e) {
    const msg = e instanceof Error ? e.message : String(e)
    props.onError?.(msg)
  } finally {
    if (store.message[sid] === undefined) {
      store.message[sid] = []
    }
  }
  await rehydrateSessionRuntimeState(sid, dir)
  // 恢复 pending 交互请求（页面重载后 SSE 状态丢失，需从 API 重新拉取）
  try {
    const pendingItems = await fetchPendingInteracts(dir)
    applyPendingInteractsToStore(sid, pendingItems)
  } catch { /* ignore */ }
}

watch(
  () => [props.sessionId, props.directory] as const,
  async ([sid, dir], prev) => {
    if (prev?.[0] === sid && prev?.[1] === dir) return
    const pend = pendingSessionKey()
    if (sid && dir) {
      if (sid === pend) {
        if (store.message[sid] === undefined) store.message[sid] = []
      } else {
        clearPreSessionPickerState(dir)
        await loadPersistedSessionMessages(sid, dir)
        applySessionPickerAgent(sid)
        applySessionPickerModel(sid)
      }
    }
    sse.disconnect()
    sse.connect()
  },
  { flush: "post", immediate: true },
)

let teardownPromptSubmitReady: void | (() => void)

function recoverModelFromMessages(sid: string): void {
  const msgs = store.message[sid]
  if (!msgs || msgs.length === 0) return
  const lastUser = [...msgs].reverse().find((m) => m.role === "user")
  if (!lastUser?.model) return
  selectedModel.value = {
    providerID: lastUser.model.providerID,
    modelID: lastUser.model.modelID,
  }
}

// ===== 生命周期 =====
onMounted(async () => {
  if (props.onPromptSubmitReady) {
    teardownPromptSubmitReady = props.onPromptSubmitReady({
      submitText: (text) => handlers.submitPrompt(text),
      getSessionId: () => params.id,
    })
  }
})

onBeforeUnmount(() => {
  stopTodoPolling()
  teardownPromptSubmitReady?.()
  deps.promptSubmitHandler.clearWatchdog()
  sse.disconnect()
  // 恢复 A2uiHttpConfig
  A2uiHttpConfig.prefix = savedA2uiPrefix
  A2uiHttpConfig.getDirectory = savedA2uiGetDirectory
  A2uiHttpConfig.getAgent = savedA2uiGetAgent
  A2uiHttpConfig.getExtraHeaders = savedA2uiGetExtraHeaders
  // 清理 childCache 中对应 directory 的累积数据，防止 Vue reactive 追踪网络膨胀
  GlobalSyncContext.evictChild(props.directory)
  // 清理 window 全局引用，阻止旧 store 数据 GC 阻塞
  publishA2uiSurfaceStore(undefined)
  publishA2uiResolvedSurfaceIds(new Set())
})

const ready = computed(() => !!props.directory)
const lastError = computed(() => deps.promptSubmitHandler.lastError.value ?? null)
const displayError = computed(() => lastError.value)

/** 首页 composer 等注入的首条：占位会话 + 首轮创建模式下代为提交一次（须 immediate，否则挂载时已有文案不会触发） */
watch(
  () =>
    [
      props.sessionId,
      props.directory,
      props.bootstrapPromptText,
      props.bootstrapPromptFiles?.length ?? 0,
      ready.value,
      props.embedFirstTurnCreateSession,
    ] as const,
  async ([sid, dir, boot, _bootFileCount, isReady, embedFirst]) => {
    const text = (boot ?? "").trim()
    const bootFiles = props.bootstrapPromptFiles ?? []
    if ((!text && bootFiles.length === 0) || !isReady || !dir || !embedFirst) return
    if (sid !== pendingSessionKey()) return
    try {
      await nextTick()
      if (bootFiles.length > 0) {
        state.store.pendingPromptFiles = bootFiles.map((file) => ({
          id: randomUUID(),
          file,
        }))
      }
      await handlers.submitPrompt(text)
    } catch {
      /* lastError 由 handler / prepare 写入 */
    } finally {
      emit("bootstrapPromptConsumed")
    }
  },
  { flush: "post", immediate: true },
)
</script>

<template>
  <div class="session-page-view-root">
    <div v-if="!ready" class="session-page-view-loading">准备会话数据…</div>
    <template v-else>
      <div v-if="displayError" class="session-page-view-error">{{ displayError }}</div>
      <EmbeddedDialogHost :dialog="embeddedDialog.api" :render="embeddedDialog.render">
      <SessionMainColumn.View
        ref="mainColumnRef"
        class="session-page-view-main"
        embedded-readable-layout
        :deps="deps"
        :state="state"
        :handlers="handlers"
        :showTitleBar="props.showTitleBar"
        :showContentArea="props.showContentArea"
        :showPromptBar="props.showPromptBar"
        :contentBg="props.contentBg"
        :bodyFontSize="props.bodyFontSize"
        :botName="props.botName"
        :botAvatar="props.botAvatar"
        :userName="props.userName"
        :userAvatar="props.userAvatar"
        :placeholder="props.placeholder"
        :shortcuts="props.shortcuts"
        :promptExtra="props.promptExtra"
        :agents="props.agents"
        :providers="props.providers"
        :titleBarMenuItems="props.titleBarMenuItems"
        :showTurnActions="props.showTurnActions"
        :showDiffs="props.showDiffs"
        :reasoningDisplay="props.reasoningDisplay"
        :inlineTriggers="props.inlineTriggers"
        :inlinePopupSlot="props.inlinePopupSlot"
        :showSkillPicker="props.showSkillPicker"
        :showConnectorPicker="props.showConnectorPicker"
        :showDatasourcePicker="props.showDatasourcePicker"
        @shortcut-click="(s) => emit('shortcutClick', s)"
      />
      </EmbeddedDialogHost>
      <div
        v-if="childOverlaySessionId"
        class="session-child-overlay"
        data-component="child-session-overlay"
      >
        <div class="session-child-overlay__header">
          <div class="session-child-overlay__title">子会话 · {{ childOverlayTitle }}</div>
          <button type="button" class="session-child-overlay__close" @click="closeChildSessionOverlay">
            <Icon name="close-small" size="small" />
          </button>
        </div>
        <SessionPageView
          class="session-child-overlay__frame"
          :directory="props.directory"
          :session-id="childOverlaySessionId"
          :api-base="props.apiBase"
          :show-title-bar="false"
          :show-content-area="true"
          :show-prompt-bar="true"
          :navigate="() => {}"
        />
      </div>
    </template>
  </div>
</template>

<style scoped>
.session-page-view-root {
  flex: 1;
  min-height: 0;
  min-width: 0;
  width: 100%;
  display: flex;
  flex-direction: column;
  height: 100%;
  position: relative;
}

.session-page-view-main {
  flex: 1;
  min-height: 0;
  width: 100%;
  min-width: 0;
}

.session-page-view-error {
  padding: 12px 16px;
  color: #ef4444;
  font-size: 14px;
}

.session-page-view-loading {
  padding: 12px 16px;
  color: var(--text-weaker);
  font-size: 14px;
}

.session-child-overlay {
  position: absolute;
  inset: 0;
  z-index: 40;
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: var(--background-base, #f5f5f5);
}

.session-child-overlay__header {
  height: 44px;
  padding: 0 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid rgba(15, 23, 42, 0.08);
  background: rgba(255, 255, 255, 0.95);
}

.session-child-overlay__title {
  min-width: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-base, #18181b);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.session-child-overlay__close {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  border: 1px solid rgba(15, 23, 42, 0.12);
  background: #fff;
  color: #52525b;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
}

.session-child-overlay__frame {
  flex: 1;
  min-height: 0;
  width: 100%;
  border: 0;
  background: #fff;
}
</style>