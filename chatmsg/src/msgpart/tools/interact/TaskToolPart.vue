<template>
  <div
    class="space-y-2"
    data-component="tool-part-wrapper"
    :data-permission="!!childPermission"
  >
    <template v-if="childPermission">
      <template v-if="childToolData">
        <component
          :is="childRender"
          v-bind="childBind"
        />
      </template>
      <BasicTool
        v-else
        :status="props.status"
        :output="props.output"
        :error-message="props.errorMessage"
        icon="task"
        :default-open="false"
        :loading="isRunning"
        :trigger="taskTrigger"
        :on-subtitle-click="handleSubtitleClick"
      />
      <div data-component="permission-prompt" class="mt-2">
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
    </template>
    <BasicTool
      v-else
      :status="props.status"
      :output="props.output"
      :error-message="props.errorMessage"
      icon="task"
      :default-open="false"
      :loading="isRunning"
      :trigger="taskTrigger"
      :on-subtitle-click="handleSubtitleClick"
    >
      <div
        ref="scrollRef"
        class="max-h-64 overflow-y-auto"
        data-component="tool-output"
        data-scrollable
        @scroll="onScroll"
      >
        <div v-if="finalText" data-slot="task-final-text" class="mb-2 rounded bg-zinc-50 p-2 text-sm text-zinc-800">
          <div class="mb-1 text-xs font-medium text-zinc-500">子代理结论</div>
          <pre class="whitespace-pre-wrap break-words font-sans">{{ finalText }}</pre>
        </div>
        <div ref="contentRef" data-component="task-tools" class="space-y-1">
          <div v-for="(item, i) in summary" :key="i" data-slot="task-tool-item" class="flex items-center gap-1 text-sm">
            <span class="text-zinc-500">{{ getToolInfo(item.tool).icon }}</span>
            <span data-slot="task-tool-title">{{ getToolInfo(item.tool).title }}</span>
            <span v-if="item.state?.title" data-slot="task-tool-subtitle" class="text-xs text-zinc-500">{{
              item.state.title
            }}</span>
          </div>
        </div>
      </div>
    </BasicTool>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, ref, watch } from "vue"
import { ArrayUtil } from "../../../shared/agutils/ArrayUtil"
import type { Message, ToolPart } from "../../../shared/sdk"
import { SessionDataContext } from "../../../session/SessionDataContext"
import GenericTool from "../shared/GenericTool.vue"
import BasicTool from "../shared/BasicTool.vue"
import { useLanguage, languageToI18n } from "../../../runtime/i18n/LanguageContext"
import { Part } from "../../core/PartFacade"
import { ToolRegistry, type ToolProps } from "../../registry/ToolRegistry"
import type { ToolComponent } from "../../registry/PartRenderer"

const props = defineProps<ToolProps>()

const data = SessionDataContext.use()
const lang = useLanguage()
const i18n = languageToI18n(lang)
const t = i18n.t

const toolProps = props
const tool = computed(() => toolProps.tool)
const input = computed(() => toolProps.input as {
  subagent_type?: string
  subagentType?: string
  description?: string
  execution_mode?: string
  executionMode?: string
  parallel_group_id?: string
  parallelGroupId?: string
  run_in_background?: boolean
  runInBackground?: boolean
})

const subagentTypeLabel = computed(() => {
  const raw = input.value.subagent_type || input.value.subagentType || tool.value
  return typeof raw === "string" && raw.trim().length > 0 ? raw.trim() : "general"
})
const executionModeLabel = computed(() => {
  const raw = input.value.execution_mode ?? input.value.executionMode ?? toolProps.metadata?.executionMode
  const mode = typeof raw === "string" ? raw.trim().toLowerCase() : ""
  if (mode === "parallel") return "并行"
  if (mode === "serial") return "串行"
  return ""
})
const taskSubtitle = computed(() => {
  const desc = typeof input.value.description === "string" ? input.value.description.trim() : ""
  if (!executionModeLabel.value) return desc
  return desc ? `${desc} · ${executionModeLabel.value}` : executionModeLabel.value
})

const taskTrigger = computed(() => ({
  title: `智能体（${subagentTypeLabel.value}）`,
  titleClass: "capitalize",
  subtitle: taskSubtitle.value,
}))

const summary = computed(
  () => (toolProps.metadata?.summary ?? []) as { id: string; tool: string; state: { status: string; title?: string } }[],
)
const isRunning = computed(() => toolProps.status === "running" || toolProps.status === "pending")
const finalText = computed(() => {
  const fromMetadata = toolProps.metadata?.finalText
  if (typeof fromMetadata === "string" && fromMetadata.trim().length > 0) return fromMetadata.trim()
  if (typeof toolProps.output === "string" && toolProps.output.trim().length > 0) return toolProps.output.trim()
  return ""
})

const childSessionId = computed(() => toolProps.metadata?.sessionId as string | undefined)

const childPermission = computed(() => {
  const sessionId = childSessionId.value
  if (!sessionId) return undefined
  return data.store.permission?.[sessionId]?.[0]
})

const childToolData = computed(() => {
  const perm = childPermission.value
  if (!perm?.tool) return undefined
  const sessionId = childSessionId.value
  if (!sessionId) return undefined
  const messages = data.store.message[sessionId] ?? []
  const message = ArrayUtil.findLast(
    messages as Message[],
    (m: Message) => m.id === perm.tool!.messageID,
  )
  if (!message) return undefined
  const parts = data.store.part[message.id] ?? []
  for (const p of parts) {
    if (p.type === "tool" && (p as ToolPart).callID === perm.tool!.callID) {
      return { part: p as ToolPart, message }
    }
  }
  return undefined
})

const childRender = computed((): ToolComponent | undefined => {
  const d = childToolData.value
  if (!d) return undefined
  return ToolRegistry.render(d.part.tool) ?? (GenericTool as unknown as ToolComponent)
})

const childBind = computed(() => {
  const d = childToolData.value
  if (!d) return {}
  const part = d.part
  const m = (part.state as { metadata?: Record<string, any>; input?: Record<string, any>; output?: string; status?: string })
  .metadata ?? {}
  const input = (part.state as { input?: Record<string, any> }).input ?? {}
  return {
    input,
    tool: part.tool,
    metadata: m,
    output: (part.state as { output?: string }).output,
    status: (part.state as { status?: string }).status,
    defaultOpen: true,
  }
})

function respond(response: "once" | "always" | "reject") {
  const p = childPermission.value
  if (!p || !data.respondToPermission) return
  data.respondToPermission({ sessionID: p.sessionID, permissionID: p.id, response })
}

function handleSubtitleClick() {
  openChildOverlay()
}

function openChildOverlay() {
  const id = childSessionId.value
  if (!id) return
  if (data.openChildSessionOverlay) {
    data.openChildSessionOverlay(id)
    return
  }
  if (data.navigateToSession) data.navigateToSession(id)
}

function getToolInfo(tname: string) {
  return Part.getToolInfo(tname, {}, i18n)
}

const scrollRef = ref<HTMLDivElement | null>(null)
let userScroll = false
function onScroll() {
  const el = scrollRef.value
  if (!el) return
  const atBottom = el.scrollHeight - el.scrollTop - el.clientHeight < 50
  userScroll = !atBottom
}
function scrollToBottom() {
  const el = scrollRef.value
  if (!el || userScroll) return
  el.scrollTop = el.scrollHeight
}
watch(
  () => [summary.value, finalText.value],
  () => {
    nextTick(() => {
      requestAnimationFrame(scrollToBottom)
    })
  },
  { deep: true },
)
</script>
