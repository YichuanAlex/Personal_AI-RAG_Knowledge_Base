<template>
  <div data-component="surface-tool-part" class="flex flex-col gap-2">
    <!-- pending 状态：渲染 A2UI 表单 -->
    <div
      v-if="isPending && !suppressProcessInlineShell"
      ref="a2uiContainerRef"
      class="surface-tool-a2ui"
      :class="{ 'interact-form-expired': isExpired }"
    ></div>

    <!-- display_surface completed 状态：直接渲染 A2UI 展示表单，不需要 BasicTool 折叠触发器 -->
    <div
      v-if="isDisplaySurfaceCompleted && !showDisplaySurfaceErrorBar && !suppressProcessInlineShell"
      ref="displayA2uiContainerRef"
      class="surface-tool-a2ui"
    ></div>

    <!-- 已回复 await_surface：常显答案卡片（与 ask_question 交付物样式一致） -->
    <div
      v-else-if="showAwaitSurfaceAnsweredCard"
      data-component="ask-question-answered"
      class="ask-question-answered"
      :data-collapsed="surfaceAnsweredExpanded ? undefined : ''"
    >
      <button
        type="button"
        class="ask-question-answered__header"
        :aria-expanded="surfaceAnsweredExpanded"
        :aria-label="surfaceAnsweredExpanded ? collapseLabel : expandLabel"
        @click="surfaceAnsweredExpanded = !surfaceAnsweredExpanded"
      >
        <span class="ask-question-answered__mark" aria-hidden="true">
          <Icon name="circle-check" size="small" />
        </span>
        <div class="ask-question-answered__header-main">
          <span class="ask-question-answered__badge">{{ answeredBadge }}</span>
          <span class="ask-question-answered__meta">{{ surfaceAnsweredMeta }}</span>
          <span
            v-if="!surfaceAnsweredExpanded && surfaceAnsweredPreview"
            class="ask-question-answered__preview"
          >{{ surfaceAnsweredPreview }}</span>
        </div>
        <span class="ask-question-answered__chevron" aria-hidden="true">
          <Icon name="chevron-down" size="small" />
        </span>
      </button>

      <div
        v-if="surfaceAnsweredExpanded && surfaceAnsweredView"
        class="surface-answered-body"
      >
        <div
          v-if="surfaceAnsweredView.statusLabel"
          class="surface-answered-status"
          :data-status="surfaceAnsweredView.status"
        >
          {{ surfaceAnsweredView.statusLabel }}
        </div>
        <ul v-if="surfaceAnsweredView.rows.length" class="ask-question-answered__list">
          <li
            v-for="row in surfaceAnsweredView.rows"
            :key="row.key"
            class="ask-question-answered__item"
          >
            <span class="ask-question-answered__question">{{ row.label }}</span>
            <span
              class="ask-question-answered__answer"
              :class="{ 'is-error': row.key === 'message' && surfaceAnsweredView.status === 'failure' }"
            >{{ row.value }}</span>
          </li>
        </ul>
      </div>
    </div>

    <!-- 完成状态（非 display_surface，或 display 拉取失败时回落工具条；过程区内 hideDetails 时） -->
    <BasicTool
      v-else-if="showSurfaceToolBar"
      :status="props.status"
      :output="props.output"
      :error-message="showDisplaySurfaceErrorBar ? displaySurfaceErrorMessage : props.errorMessage"
      :icon="iconName"
      :hide-details="hideDetails"
      :force-open="forceOpen"
      :locked="locked"
      :default-open="defaultOpen"
      :trigger="triggerInfo"
    >
      <template #default>
        <div v-if="isCompleted && hasAnswers" data-component="question-answers" class="flex flex-col gap-2 px-3 py-2 text-sm">
          <div v-for="(q, i) in questions" :key="i" data-slot="question-answer-item" class="flex flex-col gap-0.5">
            <div data-slot="question-text" class="text-zinc-500">{{ q.question }}</div>
            <div data-slot="answer-text" class="text-zinc-900 font-medium">{{ formatAnswer(q, i) }}</div>
          </div>
        </div>
        <template v-else-if="isCompleted">
          <div
            v-if="awaitSurfaceAgentRelyText"
            data-slot="await-surface-agent-rely"
            class="px-3 py-2 text-sm text-zinc-800 whitespace-pre-wrap"
          >
            {{ awaitSurfaceAgentRelyText }}
          </div>
          <div v-if="output && !awaitSurfaceAgentRelyText && !isDisplaySurface" class="px-3 py-2 text-sm text-zinc-700 whitespace-pre-wrap">
            {{ output }}
          </div>
        </template>
      </template>
    </BasicTool>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted, onUnmounted, watch, nextTick } from "vue"
import { A2UI_ACTION_AGENT_RELY_ANSWER_KEY, type A2uiParamEntry } from "../../../shared/types/a2ui"
import { formatAwaitSurfaceAnswerDisplay } from "../../../shared/a2ui/formatAwaitSurfaceAnswerDisplay"
import { A2uiRender } from "../../../shared/a2ui/A2uiRender"
import { A2uiDom } from "../../../shared/a2ui/A2uiDom"
import { getSurfaceFormIdIssue } from "../../../shared/a2ui/surfaceToolFormId"
import { SessionDataContext, isInteractFormExpired, type SurfaceRequest } from "../../../session/SessionDataContext"
import { resolveSurfaceToolFormId } from "../../../sesturn/turnSurfaceErrors"
import { injectProcessPartErrors } from "../../../sesturn/injectProcessPartErrors"
import { useI18n } from "../../../widget/context"
import BasicTool from "../shared/BasicTool.vue"
import Icon from "../../../widget/icon/Icon.vue"

const props = withDefaults(
  defineProps<{
    tool: string
    input?: Record<string, any>
    metadata?: Record<string, any>
    output?: string
    status?: string
    errorMessage?: string
    hideDetails?: boolean
    forceOpen?: boolean
    locked?: boolean
    defaultOpen?: boolean
  }>(),
  {
    input: () => ({}),
    metadata: () => ({}),
    output: () => "",
    status: () => "running",
    hideDetails: false,
    forceOpen: false,
    locked: false,
    defaultOpen: false,
  },
)

const { t } = useI18n()
const data = SessionDataContext.use()
const processPartErrors = injectProcessPartErrors()
const processPartId = computed(() => {
  const raw = props.metadata?.partID
  return typeof raw === "string" && raw.trim() ? raw.trim() : undefined
})

const a2uiContainerRef = ref<HTMLElement | null>(null)
const displayA2uiContainerRef = ref<HTMLElement | null>(null)
let a2uiApp: any = null
let displayA2uiApp: any = null

function registerProcessPartError(message: string): boolean {
  const id = processPartId.value
  if (!id || !processPartErrors) return false
  const trimmed = message.trim()
  if (!trimmed) {
    processPartErrors.unregisterPartError(id)
    return true
  }
  processPartErrors.registerPartError(id, trimmed)
  return true
}

function showContainerError(container: HTMLElement, message: string) {
  if (registerProcessPartError(message)) {
    container.replaceChildren()
    return
  }
  container.replaceChildren()
  container.appendChild(A2uiDom.createError(message))
}

function setDisplaySurfaceError(message: string) {
  if (registerProcessPartError(message)) {
    displaySurfaceErrorMessage.value = ""
    cleanupDisplayA2ui()
    return
  }
  displaySurfaceErrorMessage.value = message
  cleanupDisplayA2ui()
}

const iconName = computed(() => "bubble-5")

const callID = computed<string | undefined>(() => props.metadata?.callID ?? props.input?.__callID)

const pendingRequest = computed<SurfaceRequest | undefined>(() => {
  const buckets = data.store.surface
  if (!buckets) return undefined
  for (const list of Object.values(buckets)) {
    for (const req of list) {
      if (callID.value && req.tool?.callID === callID.value) return req
    }
  }
  return undefined
})

/** 交互是否仍在等待用户操作（与 tool part status 解耦，因为 await_surface 的 tool 状态始终 completed） */
const isPending = computed(() => Boolean(pendingRequest.value))

/** 表单是否已过期（存在比该表单更晚的用户消息，说明用户已跳过此表单） */
const isExpired = computed(() => {
  if (!pendingRequest.value) return false
  return isInteractFormExpired(
    data.store,
    pendingRequest.value.sessionID,
    pendingRequest.value.tool?.messageID,
  )
})

/** 交互已结束（tool 执行完毕 + 无 pending 交互请求） */
const isCompleted = computed(() => props.status === "completed" && !isPending.value)

const hasToolError = computed(
  () => props.status === "error" || Boolean(props.errorMessage?.trim()),
)

const surfaceToolPart = computed(() => ({
  type: "tool" as const,
  tool: props.tool,
  input: props.input,
  metadata: props.metadata,
  state: { status: props.status },
}))

const formId = computed(() => resolveSurfaceToolFormId(surfaceToolPart.value as any, data.store))

const surfaceFormIdIssue = computed(() => getSurfaceFormIdIssue(formId.value))

function formatSurfaceFormIdError(): string {
  const issue = surfaceFormIdIssue.value
  if (!issue) return ""
  if (issue === "missing") return t("ui.sessionTurn.surface.error.missing")
  return t("ui.sessionTurn.surface.error.placeholder", { formId: formId.value ?? "unknown" })
}

const isDisplaySurface = computed(() => props.tool === "display_surface" || props.metadata?.redirectedMode === "display")
const isDisplaySurfaceCompleted = computed(() => isDisplaySurface.value && props.status === "completed")
const displaySurfaceErrorMessage = ref("")

const showDisplaySurfaceErrorBar = computed(
  () => isDisplaySurfaceCompleted.value && Boolean(displaySurfaceErrorMessage.value.trim()),
)

/** 仅 await_surface：读取 createActionCallback 写入的专用 rely 键（见 A2uiRender.buildActionReplyAnswers） */
const awaitSurfaceAgentRelyText = computed(() => {
  if (props.tool !== "await_surface") return ""
  const answers = props.metadata?.answers
  if (!answers || typeof answers !== "object" || Array.isArray(answers)) return ""
  const raw = (answers as Record<string, unknown>)[A2UI_ACTION_AGENT_RELY_ANSWER_KEY]
  if (!Array.isArray(raw) || raw.length === 0) return ""
  return raw.map((s) => String(s)).join("\n")
})

const showAwaitSurfaceAnsweredCard = computed(
  () =>
    props.tool === "await_surface" &&
    isCompleted.value &&
    !props.hideDetails &&
    !hasToolError.value &&
    !isDisplaySurface.value,
)

const showSurfaceToolBar = computed(
  () => {
    if (showAwaitSurfaceAnsweredCard.value) return false
    return (
      (!isDisplaySurface.value && (isCompleted.value || hasToolError.value))
      || showDisplaySurfaceErrorBar.value
    )
  },
)

const surfaceAnsweredExpanded = ref(true)

const expandLabel = computed(() => t("ui.tool.askQuestion.expand"))
const collapseLabel = computed(() => t("ui.tool.askQuestion.collapse"))
const answeredBadge = computed(() => t("ui.tool.askQuestion.badgeAnswered"))

const surfaceAnsweredMeta = computed(() => {
  const header = props.input?.header || props.metadata?.header
  if (typeof header === "string" && header.trim()) return header.trim()
  return t("ui.tool.awaitSurface")
})

const surfaceAnsweredView = computed(() =>
  formatAwaitSurfaceAnswerDisplay({
    answers:
      props.metadata?.answers && typeof props.metadata.answers === "object" && !Array.isArray(props.metadata.answers)
        ? (props.metadata.answers as Record<string, unknown>)
        : undefined,
    output: props.output,
  }),
)

const surfaceAnsweredPreview = computed(() => {
  const preview = surfaceAnsweredView.value?.preview?.trim()
  if (!preview) return undefined
  return preview.length > 80 ? `${preview.slice(0, 80)}…` : preview
})

const activeProcessError = computed(() => {
  if (hasToolError.value && props.errorMessage?.trim()) return props.errorMessage.trim()
  const idErr = formatSurfaceFormIdError()
  if (idErr) return idErr
  return displaySurfaceErrorMessage.value.trim()
})

const suppressProcessInlineShell = computed(
  () => Boolean(processPartErrors) && Boolean(activeProcessError.value),
)

watch(
  activeProcessError,
  (msg) => {
    if (!processPartErrors || !processPartId.value) return
    if (msg) registerProcessPartError(msg)
    else processPartErrors.unregisterPartError(processPartId.value)
  },
  { immediate: true },
)

function resolveToolInitialData(): Record<string, unknown> {
  const fromPayload = (pendingRequest.value?.payload?.data ?? {}) as Record<string, unknown>
  const fromTool = (props.input?.data ?? {}) as Record<string, unknown>
  return { ...fromPayload, ...fromTool }
}

/** 当前消息所属 agent（优先于会话下拉，与 prompt_async 一致） */
const sessionAgent = computed(() => {
  const raw = props.metadata?.agent
  return typeof raw === "string" && raw.trim() ? raw.trim() : undefined
})

function templateFetchOptions(): { agent?: string } {
  return sessionAgent.value ? { agent: sessionAgent.value } : {}
}

const questions = computed(() => {
  if (props.tool === "question") {
    return (props.input?.questions ?? []) as Array<{ question: string; header: string; options: Array<{ label: string; description: string }> }>
  }
  return []
})

const hasAnswers = computed(() => {
  const answers = props.metadata?.answers
  return Array.isArray(answers) && answers.length > 0
})

function formatAnswer(q: any, i: number): string {
  const answers = props.metadata?.answers as Array<string[]> | undefined
  if (!answers || !answers[i]) return "无回答"
  return answers[i].join(", ")
}

const triggerInfo = computed(() => {
  if (isDisplaySurface.value) {
    return {
      title: t("ui.tool.displaySurface"),
      subtitle: props.input?.header || props.metadata?.header || "",
      titleClass: "text-sm font-medium text-zinc-900",
      subtitleClass: "text-xs text-zinc-500",
    }
  }
  if (props.tool === "await_surface") {
    const header = props.input?.header || props.metadata?.header || ""
    const subtitle = isCompleted.value ? t("ui.tool.awaitSurface.subtitleAnswered") : header
    return {
      title: t("ui.tool.awaitSurface"),
      subtitle,
      titleClass: "text-sm font-medium text-zinc-900",
      subtitleClass: "text-xs text-zinc-500",
    }
  }
  const qCount = questions.value.length
  const subtitle = isCompleted.value
    ? t("ui.tool.askQuestion.subtitleAnswered", { count: qCount })
    : t("ui.tool.askQuestion.subtitlePending", { count: qCount })
  return {
    title: t("ui.tool.questions"),
    subtitle,
    titleClass: "text-sm font-medium text-zinc-900",
    subtitleClass: "text-xs text-zinc-500",
  }
})

// ── A2UI 渲染逻辑 ──

async function renderA2uiForm() {
  const container = a2uiContainerRef.value
  if (!container || !isPending.value) return

  const syncErr = formatSurfaceFormIdError()
  if (syncErr) {
    showContainerError(container, syncErr)
    return
  }

  const fid = formId.value
  if (!fid) return

  // 1. fetch template
  let template: { formId: string; bundleId: string | null; content: any } | null = null
  try {
    template = await A2uiRender.fetchFormTemplate(fid, templateFetchOptions())
  } catch (err) {
    showContainerError(
      container,
      t("ui.sessionTurn.surface.error.fetchFailed", {
        formId: fid,
        detail: (err as Error).message,
      }),
    )
    return
  }
  if (!template || !template.content) {
    showContainerError(container, t("ui.sessionTurn.surface.error.notFound", { formId: fid }))
    return
  }

  // 2. merge data（payload.data 可能早于 tool input 到达）
  const initialData = resolveToolInitialData()
  const merged = A2uiRender.mergeFormData(template.content, initialData)

  // 3. setup DOM attrs for renderContainer
  const escapedData = JSON.stringify(merged)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
  container.setAttribute("data-a2ui-data", escapedData)
  container.setAttribute("data-a2ui-id", fid)
  container.setAttribute("data-a2ui-form-id", fid)
  container.setAttribute("data-a2ui-template-mode", "remote-form")
  container.classList.add("markdown-a2ui-container")

  // 4. resolve surfaceId for the container
  const tmplSurfaceId = typeof (template.content as any)?.surfaceId === "string"
    ? (template.content as any).surfaceId.trim()
    : ""
  if (tmplSurfaceId) {
    container.setAttribute("data-a2ui-surface-id", tmplSurfaceId)
  } else {
    const sid =
      (props.input?.surfaceId as string) ??
      (props.metadata?.resolvedSurfaceId as string) ??
      pendingRequest.value?.surfaceId ??
      fid
    container.setAttribute("data-a2ui-surface-id", sid)
  }

  // 5. setup sessionCtx + businessParams (same as expandFormContainer)
  const sessionCtxParamEntries = A2uiRender.extractSessionCtxParams(template.content)
  const inputParams = A2uiRender.extractInputParams(template.content)
  const hasSessionCtxParams = Boolean(sessionCtxParamEntries && sessionCtxParamEntries.length > 0)
  const hasInputParams = Boolean(inputParams && inputParams.length > 0)
  if (hasSessionCtxParams || hasInputParams) {
    ;(container as any).__a2ui_raw_template = template.content
    ;(container as any).__a2ui_session_ctx = A2uiRender.buildSessionCtxFromAgentrt(sessionCtxParamEntries)
    ;(container as any).__a2ui_business_params = {}
    if (hasInputParams && inputParams) {
      try {
        ;(container as any).__a2ui_business_params = await A2uiRender.buildBusinessParamsViaReasoning(
          inputParams,
          fid,
        )
      } catch (err) {
        console.warn(`[A2UI] businessParams reasoning failed for form '${fid}': ${(err as Error).message}`)
        ;(container as any).__a2ui_business_params = {}
      }
    }
  } else {
    ;(container as any).__a2ui_raw_template = template.content
    ;(container as any).__a2ui_session_ctx = {}
    ;(container as any).__a2ui_business_params = {}
  }

  // 5a. 将工具 input.data / interact payload 中与 sessionCtxParams 同名的值补充进 sessionCtx
  const toolData = resolveToolInitialData()
  const sessionCtx = (container as any).__a2ui_session_ctx as Record<string, unknown>
  if (toolData && sessionCtx) {
    for (const [k, v] of Object.entries(toolData)) {
      // 仅补充 sessionCtx 中为 null/undefined/空字符串 的字段，不覆盖已有有效值
      const current = sessionCtx[k]
      if (v != null && String(v).trim() && (current == null || String(current).trim() === "")) {
        sessionCtx[k] = v
      }
    }
    ;(container as any).__a2ui_session_ctx = sessionCtx
  }

  // 6. add loading spinner
  A2uiDom.ensureLoadingSpinner(container)

  // 6.5. 存储 a2uiParams 和 agentData 到 container，供 renderContainer 内部 onSurfaceCreated/onSurfaceUpdated 回调使用
  const a2uiParamsListPreRender = A2uiRender.extractA2uiParams(template.content)
  const a2uiParamsFromInteractPayloadPreRender = (pendingRequest.value?.payload?.a2uiParams ?? []) as A2uiParamEntry[]
  const a2uiParamsFromToolInputPreRender = (props.input?.a2uiParams ?? []) as A2uiParamEntry[]
  const a2uiParamsFromPayloadPreRender = a2uiParamsFromInteractPayloadPreRender.length > 0 ? a2uiParamsFromInteractPayloadPreRender : a2uiParamsFromToolInputPreRender
  const mergedA2uiParamsPreRender = (a2uiParamsListPreRender && a2uiParamsListPreRender.length > 0) ? a2uiParamsListPreRender : a2uiParamsFromPayloadPreRender
  const agentDataPreRender = resolveToolInitialData()
  ;(container as any).__a2ui_agent_data = agentDataPreRender
  ;(container as any).__a2ui_payload_a2uiParams = a2uiParamsFromPayloadPreRender

  // 7. render
  await A2uiRender.renderContainer(container)

  // 7a. a2uiParams 推理填充 — 需在 loadEventHandler 数据加载后写入才能不被覆盖
  // await_surface 的 loadEventHandler 由模板内部异步处理，用 setTimeout 确保后写入
  if (mergedA2uiParamsPreRender.length > 0) {
    const sid = container.getAttribute("data-a2ui-surface-id") ?? ""
    const processor = (container as any).__a2ui_processor
    if (sid && processor?.processMessages) {
      // 首次立即尝试（surface 可能已创建）
      A2uiRender.applyA2uiParamsFromAgentData(processor, sid, mergedA2uiParamsPreRender, agentDataPreRender)
      // 延迟重试：loadEventHandler 数据异步加载后会覆盖数组，需重新写入 a2uiParams 子字段
      setTimeout(() => {
        if (processor?.processMessages) {
          A2uiRender.applyA2uiParamsFromAgentData(processor, sid, mergedA2uiParamsPreRender, agentDataPreRender)
        }
      }, 2000)
    }
  }

  // 8. track Vue app for cleanup
  a2uiApp = (container as any).__a2ui_app
}

function cleanupA2ui() {
  if (a2uiApp) {
    try {
      a2uiApp.unmount()
    } catch {
      // ignore
    }
    a2uiApp = null
  }
  const container = a2uiContainerRef.value
  if (container) {
    ;(container as any).__a2ui_app = null
    ;(container as any).__a2ui_processor = null
  }
}

function cleanupDisplayA2ui() {
  if (displayA2uiApp) {
    try {
      displayA2uiApp.unmount()
    } catch {
      // ignore
    }
    displayA2uiApp = null
  }
  const container = displayA2uiContainerRef.value
  if (container) {
    ;(container as any).__a2ui_app = null
    ;(container as any).__a2ui_processor = null
  }
}

// ── display_surface A2UI 渲染逻辑 ──

async function renderDisplayA2uiForm() {
  const container = displayA2uiContainerRef.value
  if (!container) return

  displaySurfaceErrorMessage.value = ""

  const syncErr = formatSurfaceFormIdError()
  if (syncErr) {
    setDisplaySurfaceError(syncErr)
    return
  }

  const fid = formId.value
  if (!fid) return

  // 1. fetch template
  let template: { formId: string; bundleId: string | null; content: any } | null = null
  try {
    template = await A2uiRender.fetchFormTemplate(fid, templateFetchOptions())
  } catch (err) {
    setDisplaySurfaceError(
      t("ui.sessionTurn.surface.error.fetchFailed", {
        formId: fid,
        detail: (err as Error).message,
      }),
    )
    return
  }
  if (!template || !template.content) {
    setDisplaySurfaceError(t("ui.sessionTurn.surface.error.notFound", { formId: fid }))
    return
  }

  // 2. merge data
  const initialData = (props.input?.data ?? {}) as Record<string, unknown>
  const merged = A2uiRender.mergeFormData(template.content, initialData)

  // 3. setup DOM attrs
  const escapedData = JSON.stringify(merged)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
  container.setAttribute("data-a2ui-data", escapedData)
  container.setAttribute("data-a2ui-id", fid)
  container.setAttribute("data-a2ui-form-id", fid)
  container.setAttribute("data-a2ui-template-mode", "remote-form")
  container.classList.add("markdown-a2ui-container")

  // 4. resolve surfaceId
  const tmplSurfaceId = typeof (template.content as any)?.surfaceId === "string"
    ? (template.content as any).surfaceId.trim()
    : ""
  if (tmplSurfaceId) {
    container.setAttribute("data-a2ui-surface-id", tmplSurfaceId)
  } else {
    const sid = (props.input?.surfaceId as string) ?? fid
    container.setAttribute("data-a2ui-surface-id", sid)
  }

  // 5. setup sessionCtx + businessParams
  const sessionCtxParamEntries = A2uiRender.extractSessionCtxParams(template.content)
  const inputParams = A2uiRender.extractInputParams(template.content)
  const hasSessionCtxParams = Boolean(sessionCtxParamEntries && sessionCtxParamEntries.length > 0)
  const hasInputParams = Boolean(inputParams && inputParams.length > 0)
  if (hasSessionCtxParams || hasInputParams) {
    ;(container as any).__a2ui_raw_template = template.content
    ;(container as any).__a2ui_session_ctx = A2uiRender.buildSessionCtxFromAgentrt(sessionCtxParamEntries)
    ;(container as any).__a2ui_business_params = {}
    if (hasInputParams && inputParams) {
      try {
        ;(container as any).__a2ui_business_params = await A2uiRender.buildBusinessParamsViaReasoning(
          inputParams,
          fid,
        )
      } catch (err) {
        console.warn(`[A2UI] businessParams reasoning failed for form '${fid}': ${(err as Error).message}`)
        ;(container as any).__a2ui_business_params = {}
      }
    }
  } else {
    ;(container as any).__a2ui_raw_template = template.content
    ;(container as any).__a2ui_session_ctx = {}
    ;(container as any).__a2ui_business_params = {}
  }

  // 5b. loadEventHandler.url 数据加载
  const loadUrl = A2uiRender.extractLoadEventUrl(template.content)
  if (loadUrl && !hasInputParams) {
    const sessionCtx = (container as any).__a2ui_session_ctx ?? {}
    try {
      ;(container as any).__a2ui_load_event_data = await A2uiRender.fetchLoadEventData(loadUrl, sessionCtx)
    } catch (err) {
      console.warn(`[A2UI] loadEventHandler fetch failed for form '${fid}': ${(err as Error).message}`)
    }
  }

  // 6. add loading spinner
  A2uiDom.ensureLoadingSpinner(container)

  // 6.5. 存储 a2uiParams 和 agentData 到 container，供 renderContainer 内部 onSurfaceCreated/onSurfaceUpdated 回调使用
  const a2uiParamsListPreRender = A2uiRender.extractA2uiParams(template.content)
  const a2uiParamsFromToolInputPreRender = (props.input?.a2uiParams ?? []) as A2uiParamEntry[]
  const a2uiParamsFromPayloadPreRender = a2uiParamsFromToolInputPreRender
  const mergedA2uiParamsPreRender = (a2uiParamsListPreRender && a2uiParamsListPreRender.length > 0) ? a2uiParamsListPreRender : a2uiParamsFromPayloadPreRender
  const agentDataPreRender = (props.input?.data ?? {}) as Record<string, unknown>
  ;(container as any).__a2ui_agent_data = agentDataPreRender
  ;(container as any).__a2ui_payload_a2uiParams = a2uiParamsFromPayloadPreRender

  // 7. render (display_surface)
  await A2uiRender.renderContainer(container)

  // 7b. 将 loadEventHandler 加载的数据写入 data model
  const loadEventData = (container as any).__a2ui_load_event_data
  if (loadEventData?.data && typeof loadEventData.data === "object") {
    const surfaceId = container.getAttribute("data-a2ui-surface-id") ?? ""
    if (surfaceId && loadEventData.code === 20000) {
      try {
        const processor = (container as any).__a2ui_processor
        if (processor?.processMessages) {
          for (const [path, value] of Object.entries(loadEventData.data as Record<string, unknown>)) {
            processor.processMessages([{ version: "v0.9", updateDataModel: { surfaceId, path, value } }])
          }
        }
      } catch {
        // 更新失败不影响主流程
      }
    }
  }

  // 7c. a2uiParams 推理填充（直接调用，onSurfaceCreated 回调由 renderContainer 内部处理）
  if (mergedA2uiParamsPreRender.length > 0) {
    const sid = container.getAttribute("data-a2ui-surface-id") ?? ""
    const processor = (container as any).__a2ui_processor
    if (sid && processor?.processMessages) {
      A2uiRender.applyA2uiParamsFromAgentData(processor, sid, mergedA2uiParamsPreRender, agentDataPreRender)
    }
  }

  // 8. track Vue app for cleanup
  displayA2uiApp = (container as any).__a2ui_app
}

onMounted(() => {
  if (isPending.value) {
    nextTick(() => renderA2uiForm())
  }
  if (isDisplaySurfaceCompleted.value) {
    nextTick(() => renderDisplayA2uiForm())
  }
})

watch([isPending, formId], ([pending]) => {
  if (pending) {
    cleanupA2ui()
    nextTick(() => renderA2uiForm())
  } else {
    cleanupA2ui()
  }
})

watch(isDisplaySurfaceCompleted, (completed) => {
  if (completed) {
    displaySurfaceErrorMessage.value = ""
    nextTick(() => renderDisplayA2uiForm())
  }
})

onUnmounted(() => {
  if (processPartId.value && processPartErrors) {
    processPartErrors.unregisterPartError(processPartId.value)
  }
  cleanupA2ui()
  cleanupDisplayA2ui()
})
</script>

<style scoped>
.surface-tool-a2ui {
  min-height: 150px;
}

.interact-form-expired {
  position: relative;
  opacity: 0.5;
  pointer-events: none;
  user-select: none;
}
</style>