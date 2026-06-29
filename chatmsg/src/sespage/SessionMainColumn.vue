<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, provide, ref, watch } from "vue"
import type { Component } from "vue"
import { ResizeHandle } from "../widget/resize-handle/ResizeHandle"
import { NewSessionView } from "./NewSessionView"
import { SessionEmptyState } from "../session/SessionEmptyState"
import { SessionTitleBar } from "../titlebar/SessionTitleBar"
import { SessionContentArea } from "../session/SessionContentArea"
import { PromptArea } from "../prompt/PromptArea"
import SessionTodoDockLite from "./SessionTodoDockLite.vue"
import { getSessionTodosForUi, shouldShowSessionTodoDock, todosFromLatestMessageStream } from "../session/sessionTodoUiState"
import type { TodoOrchestratorHandlers } from "../session/useTodoOrchestratorView"
import type { PermissionRequest } from "../prompt/PromptArea.types"
import { resolveQueryFileContent } from "../prompt/resolveQueryFileContent"
import { SessionPageBiz } from "./SessionPageBiz"
import botAvatarUrl from "../widget/assets/机器人.svg"
import maleAvatarUrl from "../widget/assets/男性.svg"
import type { SessionMainColumnProps, ShortcutItem, TitleBarMenuItem, AgentOption, ProviderOption } from "./SessionMainColumn.types"
import { fileExtDisplayLabel } from "../msgpart/message/formatBytes"
import {
  setPendingGroupRouting,
  commitComposerGroupRouting,
} from "../session/groupRouting"
import type { InlineTriggerSubmitResult } from "../prompt/inline-trigger.types"
import { planGroupBusySubmit } from "../session/groupBusySubmit"
import type { AgentSkillItem } from "../session/SkillSessionApi"
import { applySelectedSkillsToPrompt } from "../prompt/promptSkillUtils"
import { parseComposerForSubmit, removeAllSkillChips } from "../prompt/skill-chip"
import type { Todo } from "../shared/sdk"
import {
  fetchGroupDetail,
  fetchGroupSessionStatus,
  resolveBoundGroupId,
  enqueueGroupUserMessage,
} from "../session/SessionApi"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { ReasoningDisplay } from "../session/types"
import { resolveGroupSpeakerInfo, groupMembersToSpeakerAgents, knownSpeakerDisplayName } from "../session/resolveGroupSpeakerInfo"
import { readAgentPickerDisplayMode, pickerStorageKey, readSessionPickerGroupId } from "../prompt/agentPickerDisplayMode"
import { resolveAgentAvatarSrc } from "../session/resolveAgentAvatarSrc"
import { useSessionAgentProviderCatalog } from "../session/useSessionAgentProviderCatalog"
import { onGroupSessionSse } from "../session/groupSessionEvents"
import { Persist } from "../shared/utils/Persist"


/** 须与 withDefaults 里 contentBg 默认值一致：只铺外层 .session-content，内层对话「纸张」仍为白底 */
const DEFAULT_SESSION_COLUMN_CONTENT_BG = "var(--background-base)"

const props = withDefaults(defineProps<SessionMainColumnProps>(), {
  showTitleBar: true,
  showContentArea: true,
  showPromptBar: true,
  contentBg: DEFAULT_SESSION_COLUMN_CONTENT_BG,
  bodyFontSize: "13px",
  showTurnActions: true,
  welcomePromptMode: false,
  showSkillPicker: false,
  showConnectorPicker: false,
  showDatasourcePicker: false,
})

const emit = defineEmits<{
  /** 用户点击快捷按钮 */
  shortcutClick: [shortcut: ShortcutItem]
  /** 标题栏扩展菜单项点击 */
  titleBarMenuItemClick: [item: TitleBarMenuItem]
}>()
const isMainAppShell = computed(() => typeof window !== "undefined" && window.location.pathname.includes("/mainapp"))
/** 嵌入列等场景：不因 pathname 走主壳「全宽贴边」分支 */
const useMainAppShellChrome = computed(() => isMainAppShell.value && !props.embeddedReadableLayout)
const contentColumnCentered = computed(() => props.state.centered() && !useMainAppShellChrome.value)
/** 嵌入宿主：不用 max-width 居中条，与 thread-paper 全宽一致 */
const effectiveColumnCentered = computed(() => contentColumnCentered.value && !props.embeddedReadableLayout)
const maxResizePx = computed(() => (typeof globalThis !== "undefined" ? globalThis.innerWidth * 0.45 : 800))

const { agents: resolvedAgents, allAgents } = useSessionAgentProviderCatalog(
  () => props.deps.params?.dir ?? props.deps.sync.directory ?? "",
  () => props.agents,
  () => props.providers,
)

const groupMemberAgents = ref<ReturnType<typeof groupMembersToSpeakerAgents>>([])
const groupSessionBound = ref(false)
const groupDisplayName = ref<string | undefined>(undefined)
const groupCoordinatorId = ref<string | undefined>(undefined)

async function refreshGroupMemberAgents() {
  const sid = props.state.persistedSessionId()
  const dir = props.deps.params?.dir ?? props.deps.sync.directory ?? ""
  if (!sid || !dir) {
    groupMemberAgents.value = []
    groupSessionBound.value = false
    groupDisplayName.value = undefined
    groupCoordinatorId.value = undefined
    return
  }
  const status = await fetchGroupSessionStatus(sid, dir)
  const boundGroupId = resolveBoundGroupId(status)
  const pickerGroupId = readSessionPickerGroupId(pickerStorageKey(sid, dir))
  const groupPickerMode = readAgentPickerDisplayMode(pickerStorageKey(sid, dir)) === "group"
  if (!status?.bound || !boundGroupId) {
    if (groupPickerMode && pickerGroupId) {
      groupMemberAgents.value = []
      groupSessionBound.value = false
      const detail = await fetchGroupDetail(pickerGroupId, dir)
      groupDisplayName.value = detail?.displayName ?? status?.group?.displayName
      groupCoordinatorId.value = detail?.coordinator
      return
    }
    groupMemberAgents.value = []
    groupSessionBound.value = false
    groupDisplayName.value = undefined
    groupCoordinatorId.value = undefined
    return
  }
  groupSessionBound.value = true
  groupDisplayName.value = status.group?.displayName
  const detail = await fetchGroupDetail(boundGroupId, dir)
  if (detail?.displayName) groupDisplayName.value = detail.displayName
  const members = groupMembersToSpeakerAgents(detail?.members ?? [])
  const coordinator = detail?.coordinator ?? status.group?.coordinator
  groupCoordinatorId.value = coordinator
  if (coordinator) {
    const fromCatalog = allAgents.value.find((a) => a.name === coordinator)
    if (fromCatalog) {
      const exists = members.some((m) => m.name === coordinator)
      if (!exists) members.unshift(fromCatalog as ReturnType<typeof groupMembersToSpeakerAgents>[number])
    } else {
      members.unshift({
        name: coordinator,
        display_name: "操盘总管",
        __avatar: { instanceId: coordinator, instanceName: "操盘总管" },
      })
    }
  }
  groupMemberAgents.value = members
}

watch(
  () => [props.state.persistedSessionId(), props.deps.params?.dir ?? props.deps.sync.directory] as const,
  () => void refreshGroupMemberAgents(),
  { immediate: true },
)

const speakerAgentCatalog = computed(() => [
  ...allAgents.value,
  ...groupMemberAgents.value,
])

const coordinatorAvatarUrl = computed(() => {
  if (!groupSessionBound.value) return undefined
  const coordinator = groupCoordinatorId.value ?? "stkhds"
  return resolveAgentAvatarSrc(resolveGroupSpeakerInfo(coordinator, speakerAgentCatalog.value)?.avatarUrl)
})

function resolveTurnBotAvatar(agent?: { __avatar?: { avatarUrl?: string } }) {
  // 无真实头像时返回 undefined，交由 MessageColumnView 走首字母字母头像兜底，
  // 避免 working/非 working 两种状态下在「默认机器人」与「字母」之间跳变。
  const raw = props.botAvatar ?? agent?.__avatar?.avatarUrl ?? coordinatorAvatarUrl.value
  return raw ? resolveAgentAvatarSrc(raw) : undefined
}

const selectedAgent = computed(() => props.deps.local.agent.current())
const selectedModel = computed(() => props.deps.local.model.current())

const agentPickerDisplayMode = computed(() => {
  const sid = props.state.persistedSessionId()
  const dir = props.deps.params?.dir ?? props.deps.sync.directory ?? ""
  return readAgentPickerDisplayMode(pickerStorageKey(sid, dir)) ?? "agent"
})

const pickerGroupId = computed(() => {
  const sid = props.state.persistedSessionId()
  const dir = props.deps.params?.dir ?? props.deps.sync.directory ?? ""
  return readSessionPickerGroupId(pickerStorageKey(sid, dir))
})

const inGroupPickerMode = computed(
  () => agentPickerDisplayMode.value === "group" && (groupSessionBound.value || pickerGroupId.value),
)

/** 切到群组总管/席位 agent 后刷新 bound，避免 @ chip 可用但 submit 未带 groupRouting */
watch(
  () => selectedAgent.value?.name,
  () => void refreshGroupMemberAgents(),
)

let unsubscribeGroupSse: (() => void) | undefined
onMounted(() => {
  unsubscribeGroupSse = onGroupSessionSse((payload) => {
    const sid = props.state.persistedSessionId()
    const eventSid = payload.properties?.sessionId
    if (sid && eventSid && eventSid !== sid) return
    if (payload.type === "group.phase" || payload.type === "group.user_queue") {
      void refreshGroupMemberAgents()
    }
  })
})
onBeforeUnmount(() => unsubscribeGroupSse?.())

// ===== Turn identity =====
const turnIdentity = computed(() => {
  const agentName = selectedAgent.value?.name
  const fromCatalog = agentName
    ? speakerAgentCatalog.value.find((a) => a.name === agentName)
    : undefined
  const fromAgentOption = fromCatalog as AgentOption | undefined
  const isCoordinator =
    fromAgentOption?.mode === "coordinator" ||
    agentName === groupCoordinatorId.value ||
    agentName === "stkhds"
  const avatarOverride =
    fromCatalog?.__avatar ??
    (selectedAgent.value as { __avatar?: { instanceId?: string; instanceName?: string; avatarUrl?: string } } | undefined)?.__avatar
  let resolvedBotName = props.botName ?? agentName ?? ""

  if (inGroupPickerMode.value && isCoordinator) {
    resolvedBotName =
      fromCatalog?.display_name ??
      knownSpeakerDisplayName(agentName ?? "") ??
      "操盘总管"
  } else if (inGroupPickerMode.value && groupDisplayName.value) {
    resolvedBotName = groupDisplayName.value
  } else {
    resolvedBotName =
      fromCatalog?.display_name ?? avatarOverride?.instanceName ?? resolvedBotName
    if (agentName && resolvedBotName === agentName) {
      resolvedBotName = knownSpeakerDisplayName(agentName) ?? resolvedBotName
    }
  }

  if (props.botName || props.botAvatar || props.userName || props.userAvatar || avatarOverride || fromCatalog) {
    return {
      botName: resolvedBotName,
      botAvatar: resolveTurnBotAvatar(fromCatalog),
      userName: props.userName ?? "",
      userAvatar: props.userAvatar ?? maleAvatarUrl,
    }
  }
  const u = props.deps.hostedUser.user() as { display_name?: string; username?: string } | undefined
  const layoutIdentity = props.deps.agentLayout?.turnIdentity?.() as
    | { botName?: string; botAvatar?: string; userName?: string; userAvatar?: string }
    | undefined
  const layoutBotAvatar = layoutIdentity?.botAvatar ?? coordinatorAvatarUrl.value
  return {
    botName: layoutIdentity?.botName ?? resolvedBotName,
    botAvatar: layoutBotAvatar ? resolveAgentAvatarSrc(layoutBotAvatar) : undefined,
    userName: layoutIdentity?.userName ?? u?.display_name ?? u?.username ?? "",
    userAvatar: layoutIdentity?.userAvatar ?? maleAvatarUrl,
  }
})

const resolveAgentInfo = (rawName: string): { displayName: string; avatarUrl?: string } | null => {
  const info = resolveGroupSpeakerInfo(rawName, speakerAgentCatalog.value)
  if (!info) return null
  // 仅当智能体配置了真实头像时才返回 URL；无头像时保持 undefined，
  // 让 MessageColumnView 走首字母字母头像兜底，避免漏出内置默认机器人造成刷新前后不一致。
  return { ...info, avatarUrl: info.avatarUrl ? resolveAgentAvatarSrc(info.avatarUrl) : undefined }
}
provide("agentInfoResolver", resolveAgentInfo)

// ===== Export / Share / Query handlers =====
const exportHandlers = computed(() => SessionPageBiz.createExportHandlers(props.state, props.deps))
const saveQueryHandlers = computed(() => SessionPageBiz.createSaveQueryHandlers(props.state, props.deps, () => {}))
const shareHandler = computed(() => SessionPageBiz.createShareHandler(props.state, props.deps, undefined))

const onExportDocx = computed(() => exportHandlers.value.onExportDocx)
const onExportPdf = computed(() => exportHandlers.value.onExportPdf)
const onSaveLocal = computed(() => exportHandlers.value.onSaveLocal)
const onShare = computed(() => shareHandler.value.handleShareSession)
const onExtractSql = computed(() =>
  props.deps.agentLayout?.SaveQueryDialog
    ? saveQueryHandlers.value.handleTurnSaveAsQuery
    : undefined,
)
const onSaveAsQuery = computed(() => saveQueryHandlers.value.handleSessionSaveAsQuery)

// ===== TitleBar =====
const titleBarLanguage = computed(() => props.deps.language as unknown as { t: (key: string) => string })

function navigateBack() {
  const parentID = props.state.info()?.parentID
  if (!parentID) return
  props.deps.navigate(`/session/${parentID}`)
}

function onTitleKeyDown(event: KeyboardEvent) {
  if (event.key === "Enter") {
    event.preventDefault()
    void props.handlers.saveTitleEditor()
    return
  }
  if (event.key === "Escape") {
    event.preventDefault()
    props.handlers.closeTitleEditor()
  }
}

function onCloseAutoFocus(event: Event) {
  if (!props.state.title.pendingRename) return
  event.preventDefault()
  props.state.setTitle({ pendingRename: false })
  props.handlers.openTitleEditor()
}

// ===== Agent / Model（catalog 拉取在 PromptArea 内，与原先 useSessionAgentProviderCatalog 行为一致） =====

function getPermissionRequest(): PermissionRequest | undefined {
  const r = props.state.request()
  if (!r || typeof (r as { permission?: string }).permission !== "string") return undefined
  const p = r as unknown as { permission: string; patterns?: string[] }
  return { permission: p.permission, patterns: p.patterns ?? [] }
}

const promptLanguage = computed(() => props.deps.language as unknown as { t: (key: string) => string })

const promptPendingFilesForUi = computed(() =>
  props.state.store.pendingPromptFiles.map(({ id, file }) => ({
    id,
    name: file.name,
    size: file.size,
    extLabel: fileExtDisplayLabel(file.name),
  })),
)

/** 基于 SSE 推送的 session_status 判断是否正在工作中 */
const sessionBusy = computed(() => {
  const s = props.state.status()
  return s.type !== "idle"
})

const latestSessionTodos = computed((): Todo[] => {
  const sid = props.state.persistedSessionId()
  if (!sid) return []
  const messages = props.state.messages()
  const syncData = props.deps.sync.data as Pick<
    SessionDataStore,
    "part" | "message" | "todo" | "session_status"
  > & { orchestratorState?: string }
  const fromMessages = todosFromLatestMessageStream(syncData, sid, messages)
  const todos = getSessionTodosForUi(syncData, sid, fromMessages)
  if (
    !shouldShowSessionTodoDock({
      store: syncData,
      sessionID: sid,
      messages,
      sessionBusy: sessionBusy.value,
      todos,
    })
  ) {
    return []
  }
  return todos
})

const [reasoningDisplayPrefs, setReasoningDisplayPrefs] = Persist.attach<{ mode: ReasoningDisplay }>(
  Persist.global("reasoningDisplay"),
  { mode: "viewport" },
)

const effectiveReasoningDisplay = computed(
  () => props.reasoningDisplay ?? reasoningDisplayPrefs.mode,
)

function setReasoningDisplay(mode: ReasoningDisplay) {
  setReasoningDisplayPrefs((draft) => {
    draft.mode = mode
  })
}

const reasoningDisplayChangeHandler = computed(() =>
  props.reasoningDisplay === undefined ? setReasoningDisplay : undefined,
)

const hasSessionTodos = computed(
  () => latestSessionTodos.value.length > 0 && Boolean(props.state.persistedSessionId()),
)

const todoDockIntegratedRef = ref<TodoOrchestratorHandlers | null>(null)
const todoDockStandaloneRef = ref<TodoOrchestratorHandlers | null>(null)

function activeTodoDock(): TodoOrchestratorHandlers | null {
  return todoDockIntegratedRef.value ?? todoDockStandaloneRef.value
}

const isCurrentAgentPlan = computed(() => selectedAgent.value?.name === "plan")

defineExpose({
  getTodoDock: () => activeTodoDock(),
})

function onAddPromptFiles(files: FileList | File[]) {
  for (const f of Array.from(files)) props.handlers.addPromptAttachment(f)
}

function onRemovePromptFile(id: string) {
  props.handlers.removePromptAttachment(id)
}

function onDatasourceSwitchNotice(notice: string) {
  const sid = props.state.persistedSessionId()
  const dir = props.deps.params?.dir ?? props.deps.sync.directory ?? ""
  if (!sid || !notice.trim()) return
  props.handlers.addAssistantMessage(sid, notice.trim(), dir)
  props.handlers.resumeScroll()
}

// i18n fallback for empty dropdown text
const agentsEmptyText = computed(() => {
  const t = props.deps.language.t("session.agents.empty")
  return t !== "session.agents.empty" ? t : "暂无可用智能体"
})
const modelsEmptyText = computed(() => {
  const t = props.deps.language.t("session.models.empty")
  return t !== "session.models.empty" ? t : "暂无可用模型"
})

// ===== contentBg =====
const contentBgStyle = computed(() => {
  const bg = props.contentBg
  if (!bg || bg === "none" || bg === "transparent") return undefined
  return { background: bg }
})

/** 默认 contentBg 不传给 SessionContentArea，避免用 --background-base 盖住白纸；仅自定义时与内层同步 */
const contentAreaPaperBg = computed(() =>
  props.contentBg === DEFAULT_SESSION_COLUMN_CONTENT_BG ? undefined : props.contentBg,
)

// ===== Shortcuts =====
function onShortcutClick(shortcut: ShortcutItem) {
  emit("shortcutClick", shortcut)
  if (props.welcomePromptMode && props.promptBusyOverride) return
  const text = String(shortcut.prompt ?? "").trim()
  if (!text) return
  // 与 onPromptSubmit 不同：快捷带 prompt 时在 sessionBusy 下仍直接提交，由 PromptSubmitHandler / 服务端处理；
  // 发送按钮在 busy 且输入为空时会先 abort（停止）。
  if (props.welcomePromptMode && props.welcomeSubmit) {
    void props.welcomeSubmit(text)
  } else {
    void props.handlers.submitPrompt(text)
  }
  props.handlers.resumeScroll()
}

/** 群组 bound + busy 时统一处理（入队或 mentionJump submit） */
async function handleGroupBusySubmit(text: string) {
  const sid = props.state.persistedSessionId()
  const directory = props.deps.params?.dir ?? props.deps.sync.directory
  if (!sid || !directory) return

  if (groupSessionBound.value) {
    const routingErr = commitComposerGroupRouting(promptInputEl.value)
    if (routingErr) {
      props.deps.promptSubmitHandler.lastError.value = routingErr
      return
    }
  }

  const plan = planGroupBusySubmit(text, promptInputEl.value)
  if (plan.action === "reject") {
    if (plan.error !== "empty") {
      props.deps.promptSubmitHandler.lastError.value = plan.error
    }
    return
  }

  clearPromptInput()
  if (plan.action === "submit") {
    if (plan.groupRouting) setPendingGroupRouting(plan.groupRouting)
    void props.handlers.submitPrompt(plan.text)
  } else {
    try {
      await enqueueGroupUserMessage(sid, directory, plan.text, plan.groupRouting ?? null)
    } catch (e) {
      console.error("[handleGroupBusySubmit] enqueue failed", e)
      props.deps.promptSubmitHandler.lastError.value =
        e instanceof Error ? e.message : String(e)
    }
  }
  props.handlers.resumeScroll()
}

/** 与快捷按钮同源：内联指令（如 `/ppt`）直接提交固定提示 */
function onInlineSubmitPrompt(payload: InlineTriggerSubmitResult) {
  const t = String(payload.submitPrompt ?? "").trim()
  if (!t) return
  if (payload.groupRouting) {
    setPendingGroupRouting(payload.groupRouting)
  }
  const echo = payload.shortcutClickEcho
  emit("shortcutClick", {
    label: echo?.label ?? "内联指令",
    action: echo?.action ?? "inline-submit-prompt",
    prompt: echo?.prompt ?? t,
  })
  if (props.welcomePromptMode && props.promptBusyOverride) return
  if (
    !props.welcomePromptMode
    && sessionBusy.value
    && groupSessionBound.value
    && !props.state.store.pendingPromptFiles.length
  ) {
    void handleGroupBusySubmit(t)
    return
  }
  if (props.welcomePromptMode && props.welcomeSubmit) {
    void props.welcomeSubmit(t)
  } else {
    void props.handlers.submitPrompt(t)
  }
  props.handlers.resumeScroll()
}

// ===== Prompt =====
const promptInputEl = ref<HTMLDivElement | null>(null)

const sendCircleStop = computed(() => !props.welcomePromptMode && (sessionBusy.value || props.state.sending()))

function setPromptInputRef(el: HTMLDivElement) {
  promptInputEl.value = el
  props.handlers.setInputRef(el)
}

watch(
  () => selectedAgent.value?.name,
  () => {
    if (promptInputEl.value) removeAllSkillChips(promptInputEl.value)
  },
)

function getPromptPayload() {
  const el = promptInputEl.value
  if (!el) return { text: "", skills: [] as AgentSkillItem[], wsChips: [] as import("../prompt/workspace-file-chip").WorkspaceFileMention[] }
  return parseComposerForSubmit(el, props.deps.serializePromptForSubmit)
}

function getPromptText() {
  return getPromptPayload().text
}

function clearPromptInput() {
  if (promptInputEl.value) promptInputEl.value.textContent = ""
}

/** 中断当前会话的 AI 处理 */
function abort() {
  void props.handlers.abortSession()
}

function onPromptSubmit() {
  // Safety: if SSE idle was lost, sending.value stays true while session is idle.
  // Reset sending before any further action so the prompt can actually be submitted.
  if (!props.welcomePromptMode && !sessionBusy.value && props.state.sending()) {
    console.warn("[onPromptSubmit] sending stuck while session idle — resetting sending")
    props.deps.promptSubmitHandler.sending.value = false
    props.deps.promptSubmitHandler.clearWatchdog()
  }

  const { text: rawText, skills, wsChips } = getPromptPayload()
  const text = applySelectedSkillsToPrompt(rawText, skills)
  const hasFiles = props.state.store.pendingPromptFiles.length > 0

  // 已有会话：工作中 + 输入为空 → 点击等同于停止
  if (!props.welcomePromptMode && sessionBusy.value) {
    if (!text && !hasFiles) {
      abort()
      return
    }
    // 群组会商：运行中有文字则入用户消息队列，不打断当前模型调用
    const sid = props.state.persistedSessionId()
    const directory = props.deps.params?.dir ?? props.deps.sync.directory
    if (groupSessionBound.value && text && !hasFiles && sid && directory) {
      void handleGroupBusySubmit(text)
      return
    }
    console.warn("[onPromptSubmit] sessionBusy=true, aborting instead of submitting", {
      statusType: props.state.status()?.type,
      sending: props.state.sending(),
    })
    abort()
    return
  }
  if (props.welcomePromptMode && props.promptBusyOverride) return
  if (!text && !hasFiles) return

  if (groupSessionBound.value) {
    const routingErr = commitComposerGroupRouting(promptInputEl.value)
    if (routingErr) {
      props.deps.promptSubmitHandler.lastError.value = routingErr
      return
    }
  }

  clearPromptInput()
  if (props.welcomePromptMode && props.welcomeSubmit) {
    void props.welcomeSubmit(text)
  } else {
    void props.handlers.submitPrompt(text, wsChips)
  }
  props.handlers.resumeScroll()
}

/** 底部输入区是否可见 */
const showPromptShell = computed(
  () =>
    props.showPromptBar
    && (props.welcomePromptMode || (Boolean(props.state.persistedSessionId()) && props.state.messagesReady())),
)

/** 主对话区与底部输入同时启用 → 一体「白纸」（与会话是否就绪无关） */
const integratedThreadLayout = computed(() => props.showContentArea && props.showPromptBar)

/** 一体布局且显示顶栏时：标题放进 thread-paper，与对话/输入同宽 */
const titleInsideThreadPaper = computed(
  () => integratedThreadLayout.value && props.showTitleBar,
)

/** 一体纸张：左右留白只加在标题/正文/底栏，中间滚动区全宽使滚动条贴右内缘 */
const threadPaperInsetX = computed(() => (useMainAppShellChrome.value ? "" : "px-3 md:px-4"))

const threadPaperShellClass = computed(() =>
  [
    "session-thread-paper",
    props.embeddedReadableLayout && "session-thread-paper--embed-host",
    "flex flex-col flex-1 min-h-0 min-w-0 overflow-hidden",
    "w-full",
  ]
    .filter(Boolean)
    .join(" "),
)
</script>

<template>
  <div
    class="session-main-column @container relative shrink-0 flex flex-col min-h-0 h-full"
    :class="[
      useMainAppShellChrome ? 'flex-1 pt-0' : 'flex-1 pt-0 md:pt-0',
      props.deps.layout.fileTree.opened() ? 'md:flex-none' : '',
    ]"
    :style="{
      width: props.deps.layout.fileTree.opened() ? `${props.deps.layout.session.width()}px` : '100%',
      '--prompt-height': '0px',
      '--font-size-base': props.bodyFontSize,
      // 消息内容区字号统一由正文字体参数控制：small/large/x-small 全部跟随 base，
      // 计时与 MCP 展开详情用固定 px（不取这些 token），故不受影响。
      '--font-size-small': props.bodyFontSize,
      '--font-size-large': props.bodyFontSize,
      '--font-size-x-small': props.bodyFontSize,
    }"
  >
    <!-- ====== 头部 (TitleBar) ====== -->
    <SessionTitleBar.View
      v-if="showTitleBar && props.state.persistedSessionId() && props.state.messagesReady() && !titleInsideThreadPaper"
      :sessionID="props.state.persistedSessionId()"
      :parentID="props.state.info()?.parentID"
      :title="props.state.info()?.title"
      :editing="props.state.title.editing"
      :draft="props.state.title.draft"
      :saving="props.state.title.saving"
      :menuOpen="props.state.title.menuOpen"
      :pendingRename="props.state.title.pendingRename"
      :centered="effectiveColumnCentered"
      :language="titleBarLanguage"
      :onNavigateBack="navigateBack"
      :onTitleDblClick="props.handlers.openTitleEditor"
      :onTitleInput="(value) => props.state.setTitle({ draft: value })"
      :onTitleKeyDown="onTitleKeyDown"
      :onTitleBlur="() => props.handlers.closeTitleEditor()"
      :setTitleRef="(el) => props.handlers.setTitleRef(el as HTMLInputElement | undefined)"
      :onMenuOpenChange="(open) => props.state.setTitle({ menuOpen: open })"
      :onCloseAutoFocus="onCloseAutoFocus"
      :onRename="() => props.state.setTitle({ pendingRename: true, menuOpen: false })"
      :onArchive="(id) => void props.handlers.archiveSession(id)"
      :onDelete="async (sid) => { await props.handlers.deleteSession(sid) }"
      :onSaveAsQuery="onSaveAsQuery"
      :onShareSession="() => onShare()"
      :dialogShow="props.deps.dialog.show"
      :extraMenuItems="titleBarMenuItems"
    />

    <!-- ====== 主对话区 ====== -->
    <div
      v-if="showContentArea"
      class="session-content flex-1 min-h-0 overflow-hidden flex flex-col"
      :style="contentBgStyle"
    >
      <template v-if="integratedThreadLayout">
        <div :class="threadPaperShellClass">
          <div
            v-if="titleInsideThreadPaper && props.state.persistedSessionId()"
            class="session-thread-paper__inset shrink-0 min-w-0"
            :class="threadPaperInsetX"
          >
            <SessionTitleBar.View
              embed-in-thread-paper
              :sessionID="props.state.persistedSessionId()"
              :parentID="props.state.info()?.parentID"
              :title="props.state.info()?.title"
              :editing="props.state.title.editing"
              :draft="props.state.title.draft"
              :saving="props.state.title.saving"
              :menuOpen="props.state.title.menuOpen"
              :pendingRename="props.state.title.pendingRename"
              :centered="false"
              :language="titleBarLanguage"
              :onNavigateBack="navigateBack"
              :onTitleDblClick="props.handlers.openTitleEditor"
              :onTitleInput="(value) => props.state.setTitle({ draft: value })"
              :onTitleKeyDown="onTitleKeyDown"
              :onTitleBlur="() => props.handlers.closeTitleEditor()"
              :setTitleRef="(el) => props.handlers.setTitleRef(el as HTMLInputElement | undefined)"
              :onMenuOpenChange="(open) => props.state.setTitle({ menuOpen: open })"
              :onCloseAutoFocus="onCloseAutoFocus"
              :onRename="() => props.state.setTitle({ pendingRename: true, menuOpen: false })"
              :onArchive="(id) => void props.handlers.archiveSession(id)"
              :onDelete="async (sid) => { await props.handlers.deleteSession(sid) }"
              :onSaveAsQuery="onSaveAsQuery"
              :onShareSession="() => onShare()"
              :dialogShow="props.deps.dialog.show"
              :extraMenuItems="titleBarMenuItems"
            />
          </div>
          <div class="flex-1 min-h-0 min-w-0 flex flex-col overflow-hidden">
            <template v-if="props.state.persistedSessionId()">
              <template v-if="props.state.messagesReady()">
                <SessionContentArea.View
                  :deps="props.deps"
                  :state="props.state"
                  :handlers="props.handlers"
                  :hideTitleBar="true"
                  :content-bg="contentAreaPaperBg"
                  :dock-prompt="true"
                  :dock-prompt-flat-top="titleInsideThreadPaper"
                  :showTurnActions="props.showTurnActions"
                  :showDiffs="props.showDiffs"
                  :reasoningDisplay="effectiveReasoningDisplay"
                  :onExportDocx="onExportDocx"
                  :onExportPdf="onExportPdf"
                  :onShare="onShare"
                  :onSaveLocal="onSaveLocal"
                  :onExtractSql="onExtractSql"
                  :onSaveAsQuery="onSaveAsQuery"
                  :onShareSession="() => onShare()"
                  :turnIdentity="turnIdentity"
                />
              </template>
              <SessionEmptyState.View v-else :message="props.deps.language.t('session.messages.loading')" />
            </template>
            <template v-else>
              <component
                v-if="props.deps.agentLayout?.NewSessionView"
                :is="props.deps.agentLayout.NewSessionView"
              />
              <NewSessionView.View
                v-else
                :worktree="props.state.newSessionWorktree()"
                :onWorktreeChange="
                  (value: string) => {
                    if (value === 'create') {
                      props.state.setStore('newSessionWorktree', value)
                      return
                    }
                    props.state.setStore('newSessionWorktree', 'main')
                    const target = value === 'main' ? props.deps.sync.project?.worktree : value
                    if (!target) return
                    if (target === props.deps.sync.data.path.directory) return
                    props.deps.layout.projects.open(target)
                    props.deps.navigate(`/${encodeURIComponent(target)}/session`)
                  }
                "
              />
            </template>
          </div>
          <div
            v-if="props.showPromptBar && (props.state.persistedSessionId() || !props.deps.agentLayout?.NewSessionView)"
            class="session-prompt-docked shrink-0 min-w-0"
            :class="threadPaperInsetX"
          >
            <SessionTodoDockLite
              v-if="hasSessionTodos"
              ref="todoDockIntegratedRef"
              :session-i-d="props.state.persistedSessionId()!"
              :todos="latestSessionTodos"
              :is-current-agent-plan="isCurrentAgentPlan"
            />
            <PromptArea.View
                  :centered="effectiveColumnCentered"
                  embedded
                  input-class="session-prompt-input session-prompt-input--docked !ring-0 focus-visible:!ring-0 focus-visible:!shadow-none"
                  :placeholder-override="placeholder"
                  :request="getPermissionRequest()"
                  :responding="props.state.ui.responding"
                  :on-decide="props.handlers.decide"
                  :prompt-ready="props.deps.prompt.ready()"
                  :prompt-fallback="
                    props.deps.handoff.session.get(props.state.sessionKey())?.prompt || props.deps.language.t('prompt.loading')
                  "
                  :input-ref="setPromptInputRef"
                  :new-session-worktree="props.state.newSessionWorktree()"
                  :on-new-session-worktree-reset="() => props.state.setStore('newSessionWorktree', 'main')"
                  :on-submit="onPromptSubmit"
                  :model-selector-hide-search-bar="props.deps.agentLayout?.modelSelectorHideSearchBar"
                  :language="promptLanguage"
                  :resolve-query-file-content="resolveQueryFileContent"
                  :flush-horizontal="useMainAppShellChrome"
                  :sending="sendCircleStop"
                  :on-abort="abort"
                  :pending-prompt-files="promptPendingFilesForUi"
                  :on-add-prompt-files="onAddPromptFiles"
                  :on-remove-prompt-file="onRemovePromptFile"
                  :picker-workspace-directory="() => props.deps.params?.dir ?? props.deps.sync.directory ?? ''"
                  :picker-agents-override="() => props.agents"
                  :picker-providers-override="() => props.providers"
                  :picker-selected-agent-name="selectedAgent?.name"
                  :picker-selected-provider-id="selectedModel?.provider?.id"
                  :picker-selected-model-id="selectedModel?.id"
                  :on-picker-select-agent="(name: string) => props.deps.local.agent.set(name)"
                  :on-picker-select-model="
                    (providerId: string, modelId: string) =>
                      props.deps.local.model.set({ provider: { id: providerId }, id: modelId })
                  "
                  :picker-agents-empty-text="agentsEmptyText"
                  :picker-models-empty-text="modelsEmptyText"
                  :picker-session-id="() => props.state.persistedSessionId()"
                  :picker-group-session-bound="() => groupSessionBound"
                  :on-datasource-switch-notice="onDatasourceSwitchNotice"
                  :inline-triggers="inlineTriggers"
                  :inline-popup-slot="inlinePopupSlot"
                  :on-inline-submit-prompt="onInlineSubmitPrompt"
                  :show-skill-picker="props.showSkillPicker"
                  :show-connector-picker="props.showConnectorPicker"
                  :show-datasource-picker="props.showDatasourcePicker"
                  :reasoning-display="effectiveReasoningDisplay"
                  :on-reasoning-display-change="reasoningDisplayChangeHandler"
                >
                  <template #footer>
                    <div v-if="shortcuts?.length" class="session-prompt-shortcuts">
                      <button
                        v-for="shortcut in shortcuts"
                        :key="shortcut.label"
                        type="button"
                        class="session-shortcut-btn"
                        @click="onShortcutClick(shortcut)"
                      >
                        {{ shortcut.label }}
                      </button>
                    </div>
                    <component v-if="promptExtra" :is="promptExtra" />
                  </template>
            </PromptArea.View>
          </div>
        </div>
        <ResizeHandle.View
          v-if="props.deps.layout.fileTree.opened() && props.state.messagesReady()"
          direction="horizontal"
          :size="props.deps.layout.session.width()"
          :min="450"
          :max="maxResizePx"
          :onResize="props.deps.layout.session.resize"
        />
      </template>

      <template v-else>
        <template v-if="props.state.persistedSessionId()">
          <template v-if="props.state.messagesReady()">
            <SessionContentArea.View
              :deps="props.deps"
              :state="props.state"
              :handlers="props.handlers"
              :hideTitleBar="true"
              :content-bg="contentAreaPaperBg"
              :showTurnActions="props.showTurnActions"
              :showDiffs="props.showDiffs"
              :reasoningDisplay="effectiveReasoningDisplay"
              :onExportDocx="onExportDocx"
              :onExportPdf="onExportPdf"
              :onShare="onShare"
              :onSaveLocal="onSaveLocal"
              :onExtractSql="onExtractSql"
              :onSaveAsQuery="onSaveAsQuery"
              :onShareSession="() => onShare()"
              :turnIdentity="turnIdentity"
            />
            <ResizeHandle.View
              v-if="props.deps.layout.fileTree.opened()"
              direction="horizontal"
              :size="props.deps.layout.session.width()"
              :min="450"
              :max="maxResizePx"
              :onResize="props.deps.layout.session.resize"
            />
          </template>
          <SessionEmptyState.View v-else :message="props.deps.language.t('session.messages.loading')" />
        </template>
        <template v-else>
          <component
            v-if="props.deps.agentLayout?.NewSessionView"
            :is="props.deps.agentLayout.NewSessionView"
          />
          <NewSessionView.View
            v-else
            :worktree="props.state.newSessionWorktree()"
            :onWorktreeChange="
              (value: string) => {
                if (value === 'create') {
                  props.state.setStore('newSessionWorktree', value)
                  return
                }
                props.state.setStore('newSessionWorktree', 'main')
                const target = value === 'main' ? props.deps.sync.project?.worktree : value
                if (!target) return
                if (target === props.deps.sync.data.path.directory) return
                props.deps.layout.projects.open(target)
                props.deps.navigate(`/${encodeURIComponent(target)}/session`)
              }
            "
          />
        </template>
      </template>
    </div>

    <!-- 非一体（仅主区或仅底栏等）：底部输入区单独一条 -->
    <div
      v-if="showPromptShell && !integratedThreadLayout"
      class="session-prompt-bar flex min-w-0 shrink-0 flex-col"
      :class="[
        useMainAppShellChrome ? 'px-0' : 'px-3 md:px-4',
        effectiveColumnCentered
          ? 'mx-auto w-full md:max-w-[880px] 3xl:max-w-[1280px] 4xl:max-w-[1680px] 5xl:max-w-[1980px]'
          : 'w-full',
      ]"
    >
        <SessionTodoDockLite
          v-if="hasSessionTodos"
          ref="todoDockStandaloneRef"
          :session-i-d="props.state.persistedSessionId()!"
          :todos="latestSessionTodos"
          :is-current-agent-plan="isCurrentAgentPlan"
        />
        <PromptArea.View
          :centered="effectiveColumnCentered"
          embedded
          input-class="session-prompt-input"
          :placeholder-override="placeholder"
          :request="getPermissionRequest()"
          :responding="props.state.ui.responding"
          :on-decide="props.handlers.decide"
          :prompt-ready="props.deps.prompt.ready()"
          :prompt-fallback="
            props.deps.handoff.session.get(props.state.sessionKey())?.prompt || props.deps.language.t('prompt.loading')
          "
          :input-ref="setPromptInputRef"
          :new-session-worktree="props.state.newSessionWorktree()"
          :on-new-session-worktree-reset="() => props.state.setStore('newSessionWorktree', 'main')"
          :on-submit="onPromptSubmit"
          :model-selector-hide-search-bar="props.deps.agentLayout?.modelSelectorHideSearchBar"
          :language="promptLanguage"
          :resolve-query-file-content="resolveQueryFileContent"
          :flush-horizontal="useMainAppShellChrome"
          :sending="sendCircleStop"
          :on-abort="abort"
          :pending-prompt-files="promptPendingFilesForUi"
          :on-add-prompt-files="onAddPromptFiles"
          :on-remove-prompt-file="onRemovePromptFile"
          :picker-workspace-directory="() => props.deps.params?.dir ?? props.deps.sync.directory ?? ''"
          :picker-agents-override="() => props.agents"
          :picker-providers-override="() => props.providers"
          :picker-selected-agent-name="selectedAgent?.name"
          :picker-selected-provider-id="selectedModel?.provider?.id"
          :picker-selected-model-id="selectedModel?.id"
          :on-picker-select-agent="(name: string) => props.deps.local.agent.set(name)"
          :on-picker-select-model="
            (providerId: string, modelId: string) =>
              props.deps.local.model.set({ provider: { id: providerId }, id: modelId })
          "
          :picker-agents-empty-text="agentsEmptyText"
          :picker-models-empty-text="modelsEmptyText"
          :picker-session-id="() => props.state.persistedSessionId()"
          :picker-group-session-bound="() => groupSessionBound"
          :on-datasource-switch-notice="onDatasourceSwitchNotice"
          :inline-triggers="inlineTriggers"
          :inline-popup-slot="inlinePopupSlot"
          :on-inline-submit-prompt="onInlineSubmitPrompt"
          :show-skill-picker="props.showSkillPicker"
          :show-connector-picker="props.showConnectorPicker"
          :show-datasource-picker="props.showDatasourcePicker"
          :reasoning-display="effectiveReasoningDisplay"
          :on-reasoning-display-change="reasoningDisplayChangeHandler"
        >
          <template #footer>
            <div v-if="shortcuts?.length" class="session-prompt-shortcuts">
              <button
                v-for="shortcut in shortcuts"
                :key="shortcut.label"
                type="button"
                class="session-shortcut-btn"
                @click="onShortcutClick(shortcut)"
              >
                {{ shortcut.label }}
              </button>
            </div>
            <component v-if="promptExtra" :is="promptExtra" />
          </template>
        </PromptArea.View>
    </div>
  </div>
</template>

<style scoped>
/* In SessionMainColumn layout, prompt bar is a separate flex section,
   so the scroller must fill the content area — no max-height subtraction needed. */
.session-content :deep([data-session-content-area]) {
  max-height: none;
  scrollbar-color: rgb(221, 221, 221) transparent;
}

.session-prompt-bar {
  /* 与外层 session-content 同色，在「对话白纸」与输入卡片之间形成窄分隔带，避免两块白底直接硬贴 */
  padding-top: 8px;
  padding-bottom: 12px;
  background: var(--background-base, #f5f5f5);
}

@media (min-width: 768px) {
  .session-prompt-bar {
    padding-bottom: 16px;
  }
}

/* 纸张容器：多层阴影悬浮 + 内边缘高光 + hover 微升 + 入场动画 */
.session-thread-paper {
  --thread-paper-fill: color-mix(in srgb, var(--surface-strong, #ffffff) 86%, var(--background-base) 14%);
  background: var(--surface-strong, #ffffff);
  background: var(--thread-paper-fill);
  transition:
    transform 0.25s cubic-bezier(0.4, 0, 0.2, 1),
    box-shadow 0.25s cubic-bezier(0.4, 0, 0.2, 1);
  animation: paper-appear 0.4s cubic-bezier(0.16, 1, 0.3, 1) both;
}

.session-thread-paper:hover {
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.7),
    0 2px 4px rgba(15, 23, 42, 0.06),
    0 8px 20px -4px rgba(15, 23, 42, 0.08),
    0 16px 48px -10px rgba(15, 23, 42, 0.06);
}

/* 嵌入宿主：纸张与宿主同宽，无卡片边框与阴影 */
.session-thread-paper.session-thread-paper--embed-host {
  border: none;
  box-shadow: none !important;
  transition: none;
  animation: none;
}

.session-thread-paper.session-thread-paper--embed-host:hover {
  transform: none;
  box-shadow: none !important;
}

/* 一体布局：底部输入整块；顶部渐变分割线代替实色 border */
.session-prompt-docked {
  padding-top: 10px;
  padding-bottom: 12px;
  background: transparent;
  position: relative;
  min-width: 0;
  border-radius: 12px;
  overflow: hidden;
}

@media (min-width: 768px) {
  .session-prompt-docked {
    padding-bottom: 16px;
  }
}

.session-prompt-docked :deep(.prompt-input),
.session-prompt-docked :deep(.prompt-input:focus),
.session-prompt-docked :deep(.prompt-input:focus-visible) {
  outline: none !important;
  box-shadow: none !important;
}

.session-prompt-docked :deep(.session-prompt-footer) {
  background: transparent;
}

/* 一体布局：输入框与上方消息区同底，去掉内嵌灰底与圆角，避免「盒中盒」 */
.session-prompt-docked :deep(.session-prompt-input--docked) {
  min-height: 72px;
  border: 0 !important;
  border-radius: 0 !important;
  background: transparent !important;
  padding: 14px 18px 10px;
  box-sizing: border-box;
  font-size: 15px;
  line-height: 1.5;
  color: var(--text-base);
}

:deep(.session-prompt-input) {
  min-height: 72px;
  border: 0;
  border-radius: 0;
  background: transparent;
  padding: 14px 18px 8px;
  box-sizing: border-box;
  font-size: 15px;
  line-height: 1.5;
  color: var(--text-base);
}

:deep(.session-prompt-input:focus) {
  outline: none;
}

.session-prompt-shortcuts {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding: 2px 0;
}

.session-shortcut-btn {
  padding: 5px 14px;
  font-size: 12px;
  font-weight: 500;
  letter-spacing: 0.01em;
  border: 1px solid rgba(15, 23, 42, 0.08);
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.72);
  backdrop-filter: blur(6px);
  -webkit-backdrop-filter: blur(6px);
  cursor: pointer;
  transition:
    transform 0.18s cubic-bezier(0.4, 0, 0.2, 1),
    box-shadow 0.18s ease,
    background 0.18s ease,
    border-color 0.18s ease;
  animation: shortcut-pop 0.35s cubic-bezier(0.16, 1, 0.3, 1) both;
}

.session-shortcut-btn:nth-child(1) { animation-delay: 0ms; }
.session-shortcut-btn:nth-child(2) { animation-delay: 40ms; }
.session-shortcut-btn:nth-child(3) { animation-delay: 80ms; }
.session-shortcut-btn:nth-child(4) { animation-delay: 120ms; }
.session-shortcut-btn:nth-child(5) { animation-delay: 160ms; }
.session-shortcut-btn:nth-child(n+6) { animation-delay: 200ms; }

.session-shortcut-btn:hover {
  transform: translateY(-1px);
  background: rgba(255, 255, 255, 0.92);
  border-color: rgba(15, 23, 42, 0.12);
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.08);
}

.session-shortcut-btn:active {
  transform: translateY(0) scale(0.97);
  box-shadow: 0 1px 2px rgba(15, 23, 42, 0.06);
}

@keyframes paper-appear {
  from {
    opacity: 0;
    transform: translateY(8px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes shortcut-pop {
  from {
    opacity: 0;
    transform: translateY(4px) scale(0.95);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}
</style>