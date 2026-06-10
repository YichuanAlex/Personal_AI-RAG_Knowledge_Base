<script setup lang="ts">
import type { UserMessage, SessionStatus, Todo } from "../shared/sdk"
import { computed, defineComponent, nextTick, onBeforeUnmount, onMounted, provide, reactive, ref, shallowRef, watch, type VNode } from "vue"
import { PageState } from "../sespage/PageState"
import { PageHandlers } from "../sespage/PageHandlers"
import { SessionMainColumn } from "../sespage/SessionMainColumn"
import { PromptSubmitHandler } from "../prompt/PromptSubmitHandler"
import { GlobalSyncContext } from "../runtime/sync/GlobalSyncContext"
import { MarkedContext } from "../markdown/context/MarkedContext"
import { SessionDataContext } from "../session/SessionDataContext"
import { A2uiHttpConfig } from "../shared/a2ui/A2uiHttpConfig"
import { provideAgentrtSessionDirectory } from "../session/AgentrtSessionDirectory"
import {
  readAgentrtDefaultsFromEnv,
  readAgentrtUserIdFromEnv,
  getAgentrtHttpPrefix,
  withDirectory,
} from "../session/AgentrtHttp"
import { useSessionSSE } from "../session/useSessionSSE"
import {
  postPromptAsync,
  putTodoStatusById,
  postTodoExecuteAsync,
  fetchSessionMeta,
  fetchSessionMessages,
  fetchAgentrtConfig,
  postCreateSession,
  postQuestionReply,
  postQuestionReject,
  fetchPendingInteracts,
  fetchAllSessionStatus,
  fetchSessionTodos, setUserId,
} from "../session/SessionApi"
import { setPersistedSessionTodos } from "../session/sessionTodoUiState"
import { buildPromptPartsForUpload, extractDocxWithMammoth, type PromptPartBody } from "../prompt/chatUploadParts"
import { applyApiMessagesToStore } from "../session/ApiMessageAdapter"
import { publishA2uiSurfaceStore, publishA2uiResolvedSurfaceIds } from "../shared/a2ui/a2uiSurfaceStoreBridge"
import type { PendingInteractItem } from "../session/SessionApi"
import { buildSessionPageDeps } from "./BuildSessionPageDeps"
import type { DataStore } from "./BuildSessionPageDeps"
import type { SessionPageViewProps } from "./SessionPageView.types"
import { MDT_EMBED_PENDING_SESSION_ID } from "./SessionPageView.types"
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
})

watch(
  () => (props.userId ?? readAgentrtUserIdFromEnv()) || null,
  (uid) => setUserId(uid && uid.length > 0 ? uid : null),
  { immediate: true },
)

const emit = defineEmits<{
  shortcutClick: [shortcut: ShortcutItem]
  bootstrapPromptConsumed: []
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

const selectedAgent = ref(props.defaultAgent ?? readAgentrtDefaultsFromEnv().agent)
const selectedModel = ref(props.defaultModel ?? readAgentrtDefaultsFromEnv().model)

const SESSION_STORAGE_KEY_AGENT = "agentrt:lastSelectedAgent"
const SESSION_STORAGE_KEY_MODEL = "agentrt:lastSelectedModel"

watch(() => props.sessionId, (id) => { params.id = id ?? undefined })
watch(() => props.directory, (dir) => { params.dir = dir })

provideAgentrtSessionDirectory(() => props.directory)

// ===== A2uiHttpConfig 暂存/恢复 =====
const savedA2uiPrefix = A2uiHttpConfig.prefix
const savedA2uiGetDirectory = A2uiHttpConfig.getDirectory
const savedA2uiGetAgent = A2uiHttpConfig.getAgent

A2uiHttpConfig.prefix = props.apiBase
A2uiHttpConfig.getDirectory = () => props.directory
A2uiHttpConfig.getAgent = () => selectedAgent.value

async function mdtFirstTurnPreparePromptSubmit(text: string): Promise<boolean | void> {
  const pend = pendingSessionKey()
  if ((params.id ?? "") !== pend) return
  const h = sessionPagePromptHandler
  h.lastError.value = null
  try {
    const created = await postCreateSession(props.directory, text.slice(0, 50) || "MDT 对话")
    const sid = created.id
    if (store.message[pend] !== undefined) delete store.message[pend]
    params.id = sid
    if (store.message[sid] === undefined) store.message[sid] = []
    if (props.onSessionCreated) await props.onSessionCreated(sid)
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
  if (props.embedFirstTurnCreateSession) {
    return mdtFirstTurnPreparePromptSubmit(text)
  }
  return undefined
}

const skipPromptAbortEffective =
  props.skipPromptAbort
  ?? (props.embedFirstTurnCreateSession ? () => (params.id ?? "") === pendingSessionKey() : undefined)

// ===== Deps / State / Handlers =====
const sessionSystemPrompt = ref(props.systemPrompt ?? "")
watch(
  () => props.systemPrompt,
  (v) => {
    if (v !== undefined) sessionSystemPrompt.value = v
  },
)

function effectiveSystemPrompt(): string | undefined {
  const text = sessionSystemPrompt.value.trim()
  return text || undefined
}

const dialogOpen = ref(false)
const dialogRender = shallowRef<(() => VNode) | null>(null)
const SessionPageDialogHost = defineComponent({
  name: "SessionPageDialogHost",
  setup() {
    return () => (dialogRender.value ? dialogRender.value() : null)
  },
})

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
})
deps.promptSubmitHandler = sessionPagePromptHandler
deps.dialog = {
  get active() {
    return dialogOpen.value
  },
  show(render: () => unknown) {
    dialogRender.value = render as () => VNode
    dialogOpen.value = true
  },
  close() {
    dialogOpen.value = false
    dialogRender.value = null
  },
}
deps.getSessionSystemPrompt = () => effectiveSystemPrompt()
deps.setSessionSystemPrompt = (text: string) => {
  sessionSystemPrompt.value = text
}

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
    const oid = `optimistic-${Date.now()}`
    store.message[sid] = [
      ...(store.message[sid] ?? []),
      {
        id: oid,
        sessionID: sid,
        role: "user",
        time: { created: Date.now() },
        agent: selectedAgent.value,
        model: { providerID: selectedModel.value.providerID, modelID: selectedModel.value.modelID },
      } as UserMessage,
    ]

    const parts = await buildPromptPartsForUpload(
      pending.map((x) => x.file),
      userText,
      extractDocxWithMammoth,
    )
    store.part[oid] = optimisticPartsFromPromptBodies(parts, oid, sid) as never[]

    await postPromptAsync("", sid, dir, userText || pending[0]?.file.name || " ", {
      agent: selectedAgent.value,
      model: { providerID: selectedModel.value.providerID, modelID: selectedModel.value.modelID },
    }, effectiveSystemPrompt(), parts)

    state.store.pendingPromptFiles = []

    if (props.onSessionCreated) await props.onSessionCreated(sid)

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
  },
  onQuestionReply: ({ requestID, answers }) => postQuestionReply(requestID, props.directory, answers),
  onQuestionReject: ({ requestID }) => postQuestionReject(requestID, props.directory),
  requestScrollToBottom: () => state.autoScroll.forceScrollToBottom(),
  onUpdateTodoStatus: async (sessionID, todoId, status) => {
    await putTodoStatusById(sessionID, todoId, status, props.directory)
  },
  onSendSinglePrompt: (sessionID, content, agent) => {
    postTodoExecuteAsync(
      "",
      sessionID,
      props.directory,
      content,
      {
        agent: agent ?? selectedAgent.value,
        model: selectedModel.value,
      },
      effectiveSystemPrompt(),
      true,
    )
      .catch((e) => {
        const msg = e instanceof Error ? e.message : String(e)
        ToastArk.showToast({ title: "待办执行失败", description: msg, variant: "error" })
      })
    startTodoPolling(sessionID)
  },
  onOpenChildSessionOverlay: openChildSessionOverlay,
})
Object.assign(sessionCtx, { locale: "zh-CN", t: deps.language.t })
provide("i18n", { locale: "zh-CN", t: deps.language.t })

// 提取编排器 idle 触发函数，供 SSE idle 回调使用（避免在非 setup 上下文调 use）
const triggerOrchestratorIdle = sessionCtx.triggerOrchestratorIdle
const triggerOrchestratorCancel = sessionCtx.triggerOrchestratorCancel
const triggerPlanExitAutoRun = sessionCtx.triggerPlanExitAutoRun
const notifyPlanExitHistoryLoaded = sessionCtx.notifyPlanExitHistoryLoaded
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

// ===== SSE + Transport =====
function notifyHostSessionIdle(): void {
  const sid = params.id ?? ""
  const dir = props.directory
  const abortInFlight = deps.promptSubmitHandler.aborting.value
  if (sid && sid !== pendingSessionKey()) {
    void fetchSessionTodos(sid, dir)
      .then((todos) => {
        // 仅更新 DB 缓存供 reconcile；store.todo 由 SSE todo.updated 维护
        setPersistedSessionTodos(sid, todos)
      })
      .catch(() => {})
  }
  deps.promptSubmitHandler.onSessionIdle()
  // Stop 期间迟到的 idle 不得推进编排器，否则 cancel 后仍会发下一条 execute
  if (!abortInFlight && !deps.promptSubmitHandler.shouldSuppressSessionBusy()) {
    triggerOrchestratorIdle?.()
  }
  if (sid && sid !== pendingSessionKey() && props.onSessionIdle) {
    props.onSessionIdle({ sessionId: sid })
  }
}

const sse = useSessionSSE({
  directory: () => props.directory,
  store,
  sessionId: () => {
    const id = params.id ?? ""
    return id === pendingSessionKey() ? "" : id
  },
  onSessionIdle: () => {
    notifyHostSessionIdle()
  },
  suppressSessionBusy: () => deps.promptSubmitHandler.shouldSuppressSessionBusy(),
  onOrchestratorAdvance: () => {
    if (deps.promptSubmitHandler.aborting.value || deps.promptSubmitHandler.shouldSuppressSessionBusy()) {
      return
    }
    triggerOrchestratorIdle?.()
  },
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
  onPlanExitAutoRun: ({ signal }) => {
    triggerPlanExitAutoRun?.(signal)
  },
})

/** 本地 store 进入 idle（含 abort 成功、SSE 未送达等）时也通知宿主 */
watch(
  () => {
    const sid = params.id ?? ""
    if (!sid || sid === pendingSessionKey()) return undefined
    return store.session_status[sid]?.type
  },
  (type, prev) => {
    if (type === "idle" && prev && prev !== "idle") {
      notifyHostSessionIdle()
    }
  },
)

deps.promptSubmitHandler.setTransport({
  postPrompt: (sid, dir, legacyTextSummary, opts, partsOverride) =>
    postPromptAsync("", sid, dir, legacyTextSummary, opts, effectiveSystemPrompt(), partsOverride),
  abortApi: async (sid, dir) => {
    // 丢弃已排队未 flush 的 SSE，避免 abort 后迟到的 busy 覆盖乐观 idle
    sse.clearQueue()
    // 同步触发编排器取消——必须在 abort fetch 之前，
    // 因为 SSE idle 先于 abort HTTP 响应到达，
    // 若 cancel 在 abort 之后才触发，onAgentIdle 已先执行推进了
    triggerOrchestratorCancel?.()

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
    notifyPlanExitHistoryLoaded?.(sid)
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
        await loadPersistedSessionMessages(sid, dir)
        recoverAgentModelFromMessages(sid)
      }
    }
    sse.disconnect()
    sse.connect()
  },
  { flush: "post", immediate: true },
)

let teardownPromptSubmitReady: void | (() => void)

function recoverAgentModelFromMessages(sid: string): void {
  const msgs = store.message[sid]
  if (!msgs || msgs.length === 0) return
  const lastUser = [...msgs].reverse().find((m) => m.role === "user")
  if (!lastUser) return
  if (lastUser.agent) selectedAgent.value = lastUser.agent
  if (lastUser.model) {
    selectedModel.value = {
      providerID: lastUser.model.providerID,
      modelID: lastUser.model.modelID,
    }
  }
}

// ===== 生命周期 =====
onMounted(async () => {
  try { deps.globalSync.data.config = await fetchAgentrtConfig(props.directory) } catch { /* ignore */ }

  const sid = props.sessionId
  if (!sid || sid === pendingSessionKey()) {
    const savedAgent = sessionStorage.getItem(SESSION_STORAGE_KEY_AGENT)
    const savedModel = sessionStorage.getItem(SESSION_STORAGE_KEY_MODEL)
    if (savedAgent) {
      selectedAgent.value = savedAgent
    } else {
      selectedAgent.value = props.defaultAgent ?? readAgentrtDefaultsFromEnv().agent
    }
    if (savedModel) {
      try { selectedModel.value = JSON.parse(savedModel) } catch { /* ignore */ }
    } else {
      selectedModel.value = props.defaultModel ?? readAgentrtDefaultsFromEnv().model
    }
  }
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
      <SessionMainColumn.View
        class="session-page-view-main"
        embedded-readable-layout
        :deps="deps"
        :state="state"
        :handlers="handlers"
        :showTitleBar="props.showTitleBar"
        :showContentArea="props.showContentArea"
        :showPromptBar="props.showPromptBar"
        :contentBg="props.contentBg"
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
        :inlineTriggers="props.inlineTriggers"
        :inlinePopupSlot="props.inlinePopupSlot"
        @shortcut-click="(s) => emit('shortcutClick', s)"
      />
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
    <Teleport to="body">
      <div
        v-if="dialogOpen"
        class="session-page-dialog-overlay"
        @click.self="deps.dialog.close()"
      >
        <SessionPageDialogHost />
      </div>
    </Teleport>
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

.session-page-dialog-overlay {
  position: fixed;
  inset: 0;
  z-index: 10000;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(15, 23, 42, 0.4);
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