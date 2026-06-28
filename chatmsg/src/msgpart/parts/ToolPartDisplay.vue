<template>
  <div
    v-if="showToolWrapper"
    data-component="tool-part-wrapper"
    :data-tool="getPart().tool"
    :data-permission="showPermission"
    :data-surface="showAwaitSurface"
    :data-question="showAskQuestion"
    :data-process-part-error="isProcessCompactError ? '' : undefined"
  >
    <div v-if="isProcessCompactError" data-slot="process-tool-error-row">
      <div data-slot="process-tool-error-row-tool">
        <component
          :is="render"
          v-bind="toolBind"
        />
        <div v-if="toolAttachments.length" data-slot="tool-attachments" class="mt-2 flex flex-wrap gap-2">
          <a
            v-for="att in toolAttachments"
            :key="att.id"
            :href="downloadUrl(att)"
            :download="att.filename"
            class="inline-flex items-center gap-1 rounded border border-zinc-200 bg-white px-2 py-1 text-xs text-zinc-700 hover:bg-zinc-50 hover:text-blue-600 transition-colors"
          >
            <Icon name="download" size="small" />
            <span>{{ att.filename || 'Download' }}</span>
          </a>
        </div>
      </div>
      <ProcessToolErrorTip
        v-if="processErrorDetail"
        :text="processErrorDetail"
        :tip-id="errorTipId"
      >
        <button
          type="button"
          data-slot="tool-error-inline-dot"
          :aria-label="t('ui.error.detailTitle')"
        >
          <span data-slot="tool-error-inline-dot-visual" aria-hidden="true" />
        </button>
      </ProcessToolErrorTip>
    </div>
    <ProcessToolErrorTip
      v-else-if="showInlineErrorCard"
      :text="errorCard!.detail"
      :tip-id="errorTipId"
    >
      <div
        data-component="tool-error-card"
        :class="errorCard!.isDismiss ? 'tool-error-box-dismiss' : 'tool-error-box-error'"
      >
        <div
          :data-component="errorCard!.isDismiss ? 'surface-dismissed' : 'tool-error'"
          class="tool-error-inner"
          :data-has-error-detail="errorCard!.detail ? '' : undefined"
        >
          <Icon
            :name="errorCard!.isDismiss ? 'circle-ban-sign' : 'circle-x'"
            size="small"
            data-slot="tool-error-status-icon"
          />
          <span data-slot="message-part-error-text">{{ errorCard!.body }}</span>
        </div>
      </div>
    </ProcessToolErrorTip>
    <template v-else>
      <component
        :is="render"
        v-bind="toolBind"
      />
      <div v-if="toolAttachments.length" data-slot="tool-attachments" class="mt-2 flex flex-wrap gap-2">
        <a
          v-for="att in toolAttachments"
          :key="att.id"
          :href="downloadUrl(att)"
          :download="att.filename"
          class="inline-flex items-center gap-1 rounded border border-zinc-200 bg-white px-2 py-1 text-xs text-zinc-700 hover:bg-zinc-50 hover:text-blue-600 transition-colors"
        >
          <Icon name="download" size="small" />
          <span>{{ att.filename || 'Download' }}</span>
        </a>
      </div>
    </template>
    <div v-if="showPermission && perm" data-component="permission-prompt" class="mt-2">
      <div data-slot="permission-actions" class="flex flex-wrap gap-2">
        <button type="button" class="rounded border border-zinc-200 px-2 py-0.5 text-xs" @click="respond('reject')">
          {{ t("ui.permission.deny") }}
        </button>
        <button type="button" class="rounded border border-zinc-200 px-2 py-0.5 text-xs" @click="respond('always')">
          {{ t("ui.permission.allowAlways") }}
        </button>
        <button type="button" class="rounded bg-zinc-900 px-2 py-0.5 text-xs text-white" @click="respond('once')">
          {{ t("ui.permission.allowOnce") }}
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from "vue"
import { SessionDataContext } from "../../session/SessionDataContext"
import { shouldShowTodosToolPart, isBatchExecutionActive } from "../../session/sessionTodoUiState"
import type { ToolPart } from "../../shared/sdk"
import GenericTool from "../tools/shared/GenericTool.vue"
import Icon from "../../widget/icon/Icon.vue"
import type { UiI18nKey, UiI18nParams } from "../../shared/types/i18n"
import { useLanguage } from "../../runtime/i18n/LanguageContext"
import { ToolRegistry } from "../registry/ToolRegistry"
import ProcessToolErrorTip from "../../sesturn/ProcessToolErrorTip.vue"
import { injectProcessPartErrors } from "../../sesturn/injectProcessPartErrors"
import { resolveToolPartProcessError } from "../../sesturn/turnProcessToolErrors"
import { resolveToolDurationSeconds } from "../../sesturn/turnPhaseStats"
import type { MessagePartProps, ToolComponent } from "../registry/PartRenderer"
import { BackendUrl } from "../../shared/utils/BackendUrl"

const props = defineProps<MessagePartProps>()

const data = SessionDataContext.use()
const processPartErrors = injectProcessPartErrors()
const lang = useLanguage()
const t = (k: UiI18nKey, params?: UiI18nParams) => lang.t(k, params)

// Use a getter to preserve Vue reactivity for props.part
const getPart = () => props.part as ToolPart
const showPermission = ref(false)
const showAwaitSurface = ref(false)
const showAskQuestion = ref(false)
const forceOpen = ref(false)
let tPerm: ReturnType<typeof setTimeout> | undefined
let tSurface: ReturnType<typeof setTimeout> | undefined
let tQuestion: ReturnType<typeof setTimeout> | undefined

const permission = computed(() => {
  const next = data.store.permission?.[props.message.sessionID]?.[0]
  if (!next?.tool) return undefined
  if (next.tool.callID !== getPart().callID) return undefined
  return next
})

// 检测 await_surface tool 是否处于 pending 状态
const surfaceRequest = computed(() => {
  const list = data.store.surface?.[props.message.sessionID]
  if (!list) return undefined
  for (const next of list) {
    if (!next?.tool) continue
    if (next.tool.callID === getPart().callID) return next
  }
  return undefined
})

// 检测 ask_question tool 是否处于 pending 状态
const questionRequest = computed(() => {
  const list = data.store.question?.[props.message.sessionID] ?? []
  for (const next of list) {
    if (!next?.tool) continue
    if (next.tool.callID === getPart().callID) return next
  }
  return undefined
})

watch(permission, (perm) => {
  if (tPerm) clearTimeout(tPerm)
  if (perm) tPerm = setTimeout(() => { showPermission.value = true }, 50)
  else showPermission.value = false
}, { immediate: true })

watch(surfaceRequest, (s) => {
  if (tSurface) clearTimeout(tSurface)
  if (s) tSurface = setTimeout(() => { showAwaitSurface.value = true }, 50)
  else showAwaitSurface.value = false
}, { immediate: true })

watch(questionRequest, (q) => {
  if (tQuestion) clearTimeout(tQuestion)
  if (q) tQuestion = setTimeout(() => { showAskQuestion.value = true }, 50)
  else showAskQuestion.value = false
}, { immediate: true })

watch(
  [permission, surfaceRequest, questionRequest],
  () => {
    if (permission.value || surfaceRequest.value || questionRequest.value) forceOpen.value = true
  },
  { immediate: true },
)

onUnmounted(() => {
  if (tPerm) clearTimeout(tPerm)
  if (tSurface) clearTimeout(tSurface)
  if (tQuestion) clearTimeout(tQuestion)
  })

const perm = permission

function respond(response: "once" | "always" | "reject") {
  const p = permission.value
  if (!p || !data.respondToPermission) return
  data.respondToPermission({ sessionID: p.sessionID, permissionID: p.id, response })
}

const input = () => getPart().state?.input ?? {}
const partMetadata = () => (getPart().state as { metadata?: Record<string, any> } | undefined)?.metadata ?? {}
const metadata = () => {
  const p = permission.value
  const base = p?.metadata ? { ...p.metadata, ...partMetadata() } : partMetadata()
  return {
    ...base,
    callID: getPart().callID,
    sessionID: props.message.sessionID,
    messageID: props.message.id,
    partID: getPart().id,
    agent: (props.message as { info?: { agent?: string } }).info?.agent ?? (props.message as { agent?: string }).agent,
  }
}

const render = computed((): ToolComponent | undefined => {
  const c = ToolRegistry.render(getPart().tool)
  return c ?? (GenericTool as unknown as ToolComponent)
})

/** 消息级 error.data.message，优先作为翻译上下文（比 tool part 级 error 更准确） */
const messageError = computed(() => {
  const msg = props.message as { error?: { data?: { message?: string }; name?: string } }
  return msg.error?.data?.message as string | undefined
})

const resolvedToolError = computed((): string | undefined => {
  const p = getPart()
  const fromResolver = resolveToolPartProcessError(p, data.store, t)
  if (fromResolver?.trim()) return fromResolver.trim()
  const injected = processPartErrors?.partErrors.value[p.id]
  return injected?.trim() || undefined
})

const errorCard = computed(() => {
  const p = getPart()
  const toolName = getPart().tool || ""
  const errorStr = resolvedToolError.value
  if (!errorStr) return null

  const isDismiss = errorStr.startsWith("SurfaceRejected") || errorStr.startsWith("QuestionRejected")
  if (isDismiss) {
    return { body: t("ui.surface.dismissed"), isDismiss: true as const }
  }

  const ctx = messageError.value ?? errorStr
  if (ctx.includes("Stream chunk timed out")) {
    return { body: t("ui.error.streamTimeout", { tool: toolName }), detail: errorStr, isDismiss: false as const }
  }
  if (ctx.includes("rate limit") || ctx.includes("RateLimitError")) {
    return { body: t("ui.error.rateLimit", { tool: toolName }), detail: errorStr, isDismiss: false as const }
  }
  if (ctx.includes("connection") || ctx.includes("network") || ctx.includes("NetworkError")) {
    return { body: t("ui.error.networkError", { tool: toolName }), detail: errorStr, isDismiss: false as const }
  }
  if (errorStr.includes("AbortError") || errorStr.includes("aborted")) {
    return { body: t("ui.error.operationCancelled"), detail: errorStr, isDismiss: false as const }
  }

  if (props.hideDetails) {
    return {
      body: "",
      detail: errorStr,
      isDismiss: false as const,
    }
  }

  const [title, ...rest] = errorStr.split(": ")
  if (title && title.length < 30 && rest.length > 0) {
    return { body: errorStr, isDismiss: false as const }
  }
  if (ctx.trim()) return { body: ctx.trim(), isDismiss: false as const }
  return { body: t("ui.error.toolUnavailable", { tool: toolName }), isDismiss: false as const }
})

const errorTipId = computed(() => `tool-part-error-${getPart().id}`)

const showInlineErrorCard = computed(
  () => Boolean(errorCard.value && !isProcessCompactError.value),
)

const isProcessCompactError = computed(
  () =>
    Boolean(
      errorCard.value &&
        !errorCard.value.isDismiss &&
        (props.hideDetails || props.compactToolError),
    ),
)

const processErrorDetail = computed(() =>
  isProcessCompactError.value ? errorCard.value?.detail : undefined,
)

interface FileAtt {
  id?: string
  type: "file"
  mime: string
  filename?: string
  url: string
}

const toolAttachments = computed(() => {
  const p = getPart()
  if (p.state.status !== "completed") return []
  const state = p.state as { attachments?: FileAtt[] }
  return state.attachments ?? []
})

function downloadUrl(att: FileAtt): string {
  const href = BackendUrl.join(BackendUrl.fromWindow(), att.url)
  // GET /file/download 须带 directory（或 X-Agentrt-Directory），否则服务端回退 process.cwd()，
  // containsPath 会拒绝会话工作区内的绝对路径，导致 403 / 无法落盘下载。
  const dir = data.directory?.trim()
  if (!dir) return href
  const joiner = href.includes("?") ? "&" : "?"
  return `${href}${joiner}directory=${encodeURIComponent(dir)}`
}

/** 隐藏的 / 空 todo_add 不渲染外层 wrapper，避免出现空白细条占位；执行中也不渲染 */
const showToolWrapper = computed(() => {
  const p = getPart()
  if (isProcessCompactError.value) return true
  if (errorCard.value) return true
  if (permission.value || surfaceRequest.value || questionRequest.value) return true
  if (toolAttachments.value.length > 0) return true
  // 待办执行中：隐藏 wrapper，Dock 承担进度展示
  const sid = props.message.sessionID
  if (p.tool === "todo_add" && isBatchExecutionActive(data.store, sid)) return false
  return shouldShowTodosToolPart(data.store, props.message.sessionID, props.message.id, p)
})

const toolDurationTick = ref(0)
watch(
  () => getPart().state?.status,
  (status, _, onCleanup) => {
    if (status !== "running" && status !== "pending") return
    const id = window.setInterval(() => {
      toolDurationTick.value++
    }, 1000)
    onCleanup(() => window.clearInterval(id))
  },
  { immediate: true },
)

const toolDurationSeconds = computed(() => {
  void toolDurationTick.value
  const status = getPart().state?.status
  const running = status === "running" || status === "pending"
  return resolveToolDurationSeconds(getPart(), { useNowIfIncomplete: running })
})

const toolBind = computed(() => ({
  input: input(),
  tool: getPart().tool,
  metadata: metadata(),
  output: (getPart().state as { output?: string }).output,
  status: getPart().state.status,
  raw: (getPart().state as { raw?: string }).raw,
  errorMessage: isProcessCompactError.value ? undefined : errorCard.value?.body,
  hideDetails: props.hideDetails,
  forceOpen: forceOpen.value,
  locked: showPermission.value || showAwaitSurface.value || showAskQuestion.value,
  defaultOpen: props.defaultOpen,
  durationSeconds: toolDurationSeconds.value,
}))
</script>

<style scoped>
.tool-error-box-error {
  width: 100%;
  margin: 0;
  border-radius: 8px;
  border: 1px solid rgb(254 202 202);
  background-color: rgb(254 242 242 / 0.9);
  overflow: clip;
}
.tool-error-box-dismiss {
  width: 100%;
  margin: 0;
  border-radius: 8px;
  border: 1px solid rgb(228 228 228);
  background-color: rgb(250 250 250);
  overflow: clip;
}
.tool-error-inner {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px;
  font-size: var(--font-size-base);
  line-height: 150%;
}
.tool-error-inner[data-has-error-detail] {
  cursor: help;
}
</style>