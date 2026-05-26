<script setup lang="ts">
import type { UserMessage } from "agt-util/sdk"
import { computed, nextTick, onBeforeUnmount, onMounted, provide, reactive, ref, watch } from "vue"
import { PageState } from "../sespage/PageState"
import { PageHandlers } from "../sespage/PageHandlers"
import { SessionMainColumn } from "../sespage/SessionMainColumn"
import { PromptSubmitHandler } from "../prompt/PromptSubmitHandler"
import { GlobalSyncContext } from "../runtime/sync/GlobalSyncContext"
import { MarkedContext } from "../markdown/context/MarkedContext"
import { SessionDataContext } from "../session/SessionDataContext"
import { A2uiHttpConfig } from "../shared/a2ui/A2uiHttpConfig"
import { provideAgentrtSessionDirectory } from "../session/AgentrtSessionDirectory"
import { readAgentrtDefaultsFromEnv, getAgentrtHttpPrefix, withDirectory } from "../session/AgentrtHttp"
import { useSessionSSE } from "../session/useSessionSSE"
import { encodeWorkspaceDirectoryForUrl } from "../runtime/paths/SessionPathUtils"
import {
  postPromptAsync,
  postTodoExecuteAsync,
  putTodoStatusById,
  sendSinglePromptAsync,
  fetchSessionMeta,
  fetchSessionMessages,
  fetchAgentrtConfig,
  postCreateSession,
  postQuestionReply,
  postQuestionReject,
  fetchPendingInteracts,
  fetchAllSessionStatus,
  fetchSessionTodos,
} from "../session/SessionApi"
import { setPersistedSessionTodos } from "../session/sessionTodoUiState"
import type { SessionStatus } from "agt-util/sdk"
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
import { ToastArk } from "../widget/toast/ToastArk"


const props = withDefaults(defineProps<SessionPageViewProps>(), {
  apiBase: "/agentrt",
  embedFirstTurnCreateSession: false,
  pendingSessionId: MDT_EMBED_PENDING_SESSION_ID,
  bootstrapPromptText: "",
  bootstrapPromptFiles: () => [],
})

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
  executingTodos: {},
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

A2uiHttpConfig.prefix = props.apiBase
A2uiHttpConfig.getDirectory = () => props.directory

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

const preparePromptSubmitEffective = props.embedFirstTurnCreateSession
  ? mdtFirstTurnPreparePromptSubmit
  : wrapExternalPrepareSubmit(props.preparePromptSubmit)

const skipPromptAbortEffective =
  props.skipPromptAbort
  ?? (props.embedFirstTurnCreateSession ? () => (params.id ?? "") === pendingSessionKey() : undefined)

// ===== Deps / State / Handlers =====
const deps = buildSessionPageDeps(store, params, { agent: selectedAgent, model: selectedModel }, {
  navigate: props.navigate,
  /** 与 apiBase 一致，避免嵌入场景只改了 api-base 却仍以默认前缀请求 abort */
  getSessionBase: props.getSessionBase ?? (() => props.apiBase),
  i18nDict: props.i18nDict,
  preparePromptSubmit: preparePromptSubmitEffective,
  skipPromptAbort: skipPromptAbortEffective,
  newSessionView: props.newSessionView,
  transformBeforeSubmit: props.transformBeforeSubmit,
  serializePromptForSubmit: props.serializePromptForSubmit,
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
    }, props.systemPrompt, parts)

    state.store.pendingPromptFiles = []

    if (props.onSessionCreated) await props.onSessionCreated(sid)

    sessionStorage.setItem(SESSION_STORAGE_KEY_AGENT, selectedAgent.value)
    sessionStorage.setItem(SESSION_STORAGE_KEY_MODEL, JSON.stringify(selectedModel.value))

    const encodedDir = encodeWorkspaceDirectoryForUrl(dir)
    const path = `/${encodedDir}/session/${sid}`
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

const sessionCtx = SessionDataContext.provide({
  data: store,
  directory: props.directory,
  getCurrentAgentName: () => selectedAgent.value ?? "",
  onQuestionReply: ({ requestID, answers }) => postQuestionReply(requestID, props.directory, answers),
  onQuestionReject: ({ requestID }) => postQuestionReject(requestID, props.directory),
  onTodoExecute: async ({ todo, sessionID, executeAll }) => {
    const content = typeof todo.content === "string" ? todo.content.trim() : ""
    if (!content) return
    const sid = sessionID || params.id
    if (!sid || sid === pendingSessionKey()) return
    const isExecuteAllRequest = Boolean(executeAll)
    if (!isExecuteAllRequest && (deps.promptSubmitHandler.sending.value || deps.promptSubmitHandler.aborting.value)) return
    if (isExecuteAllRequest && deps.promptSubmitHandler.aborting.value) return

    // 「开始执行」使用当前下拉框选中的智能体，不做自动切换
    // 用户先手动切换到想要的智能体（如 mdt、build 等），再点击「开始执行」
    const effectiveAgent = selectedAgent.value

    deps.promptSubmitHandler.sending.value = true
    store.session_status[sid] = { type: "busy" }
    // 批量执行态由 todo.updated（in_progress）+ session busy 推导，见 isBatchExecutionActive
    const prompt = isExecuteAllRequest ? `请执行以下待办项：${content}` : content
    try {
      if (isExecuteAllRequest) {
        /** "开始执行"用 todo/execute_async，后端触发 promptSyntheticUser，
         *  消息标记为 synthetic，前端自动隐藏用户消息，只显示 agent 执行过程。 */
        await postTodoExecuteAsync(
          "",
          sid,
          props.directory,
          prompt,
          {
            agent: effectiveAgent,
            model: {
              providerID: selectedModel.value.providerID,
              modelID: selectedModel.value.modelID,
            },
          },
          props.systemPrompt,
          true,
        )
      } else {
        await postTodoExecuteAsync(
        "",
        sid,
        props.directory,
        prompt,
        {
          agent: effectiveAgent,
          model: {
            providerID: selectedModel.value.providerID,
            modelID: selectedModel.value.modelID,
          },
        },
        props.systemPrompt,
        true,
      )
      }
      // 启动待办进度轮询（执行期间每 2s 拉取最新 todo 状态）
      startTodoPolling(sid)
    } catch (e) {
      deps.promptSubmitHandler.sending.value = false
      store.session_status[sid] = { type: "idle" }
      const msg = e instanceof Error ? e.message : String(e)
      deps.promptSubmitHandler.lastError.value = msg
      ToastArk.showToast({
        title: "待办执行失败",
        description: msg,
        variant: "error",
      })
    }
  },
  requestScrollToBottom: () => state.autoScroll.forceScrollToBottom(),
  onUpdateTodoStatus: async (sessionID, todoId, status) => {
    await putTodoStatusById(sessionID, todoId, status, props.directory)
  },
  onSendSinglePrompt: (sessionID, content, agent) => {
    sendSinglePromptAsync(sessionID, content, agent, props.directory, props.systemPrompt)
      .catch((e) => {
        const msg = e instanceof Error ? e.message : String(e)
        ToastArk.showToast({ title: "待办执行失败", description: msg, variant: "error" })
      })
    startTodoPolling(sessionID)
  },
})
Object.assign(sessionCtx, { locale: "zh-CN", t: deps.language.t })
provide("i18n", { locale: "zh-CN", t: deps.language.t })

// 提取编排器 idle 触发函数，供 SSE idle 回调使用（避免在非 setup 上下文调 use）
const triggerOrchestratorIdle = sessionCtx.triggerOrchestratorIdle

// ===== Todo 执行进度轮询 =====
const todoPollTimer = ref<ReturnType<typeof setInterval> | undefined>(undefined)

function startTodoPolling(sid: string) {
  stopTodoPolling()
  todoPollTimer.value = setInterval(async () => {
    try {
      const todos = await fetchSessionTodos(sid, props.directory)
      if (todos.length > 0) {
        // 仅更新 DB 缓存，供 reconcile 合并；不覆盖 store.todo（SSE 实时数据）
        setPersistedSessionTodos(sid, todos)
      }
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

// ===== SSE + Transport =====
const sse = useSessionSSE({
  directory: () => props.directory,
  store,
  sessionId: () => {
    const id = params.id ?? ""
    return id === pendingSessionKey() ? "" : id
  },
  onReconnect: () => {
    // SSE 断连后浏览器自动重连成功，重新拉取会话状态防止 UI 卡在 busy
    const sid = params.id
    const dir = props.directory
    if (sid && sid !== pendingSessionKey() && dir) {
      void rehydrateSessionRuntimeState(sid, dir)
    }
  },
  onSessionIdle: () => {
    stopTodoPolling()
    const sid = params.id
    const dir = props.directory
    if (sid && sid !== pendingSessionKey()) {
      void fetchSessionTodos(sid, dir)
        .then((todos) => {
          if (todos.length > 0) {
            setPersistedSessionTodos(sid, todos)
            if (!store.todo) store.todo = {}
            store.todo[sid] = todos
          }
        })
        .catch(() => {})
    }
    deps.promptSubmitHandler.onSessionIdle()
    // 编排器 idle 推进：SSE idle 时通知编排器推进下一条待办
    triggerOrchestratorIdle?.()
  },
})


deps.promptSubmitHandler.setTransport({
  postPrompt: (sid, dir, legacyTextSummary, opts, partsOverride) =>
    postPromptAsync("", sid, dir, legacyTextSummary, opts, props.systemPrompt, partsOverride),
  abortApi: async (sid, dir) => {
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
    if (todos.length > 0) {
      setPersistedSessionTodos(sid, todos)
      // API 返回的 todos 也写入 store.todo，触发 watch → globalSync.data.todo，
      // 保证 Dock 在初始加载（无 SSE 推送）时也能拿到实时数据
      store.todo[sid] = todos
    }
  } catch { /* ignore */ }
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
        await loadPersistedSessionMessages(sid, dir)
      }
    }
    sse.disconnect()
    sse.connect()
  },
  { flush: "post", immediate: true },
)

// ===== 生命周期 =====
onMounted(async () => {
  try { deps.globalSync.data.config = await fetchAgentrtConfig(props.directory) } catch { /* ignore */ }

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
})

/** 每次 agent/model 变更时持久化到 sessionStorage，保证页面刷新后仍保留用户选择 */
watch(() => selectedAgent.value, (agent) => {
  if (agent) sessionStorage.setItem(SESSION_STORAGE_KEY_AGENT, agent)
})

watch(() => selectedModel.value, (model) => {
  if (model) sessionStorage.setItem(SESSION_STORAGE_KEY_MODEL, JSON.stringify(model))
}, { deep: true })

onBeforeUnmount(() => {
  stopTodoPolling()
  deps.promptSubmitHandler.clearWatchdog()
  sse.disconnect()
  // 恢复 A2uiHttpConfig
  A2uiHttpConfig.prefix = savedA2uiPrefix
  A2uiHttpConfig.getDirectory = savedA2uiGetDirectory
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
</style>