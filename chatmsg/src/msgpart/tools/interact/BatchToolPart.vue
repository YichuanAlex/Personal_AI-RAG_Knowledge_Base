<template>
  <BasicTool
    :status="props.status"
    :output="props.output"
    :error-message="props.errorMessage"
    icon="mcp"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :trigger="batchTrigger"
  >
    <div v-if="items.length" class="space-y-1">
      <div
        v-for="item in items"
        :key="item.id"
        data-component="batch-child-tool"
        class="rounded-md bg-white/70 px-0 py-0"
      >
        <component :is="resolveRender(item.tool)" v-bind="buildChildProps(item)" />
      </div>
    </div>
    <div v-else data-component="batch-raw-output" class="max-h-64 overflow-y-auto" data-scrollable>
      <MarkdownView :text="fallbackMarkdown" />
    </div>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed } from "vue"
import MarkdownView from "../../../markdown/core/MarkdownView.vue"
import { useI18n } from "../../../widget/context"
import { ToolRegistry, type ToolProps } from "../../registry/ToolRegistry"
import type { ToolComponent } from "../../registry/PartRenderer"
import GenericTool from "../shared/GenericTool.vue"
import BasicTool from "../shared/BasicTool.vue"

const { t } = useI18n()

type BatchCall = {
  tool?: string
  name?: string
  parameters?: Record<string, any>
  args?: Record<string, any>
}

type BatchResult = {
  tool?: string
  status?: string
  result?: unknown
  error?: unknown
}

type BatchItem = {
  id: string
  tool: string
  status: "completed" | "error" | "running"
  input: Record<string, any>
  output: string
}

const props = defineProps<ToolProps>()

function safeParseJson(value: unknown): any {
  if (typeof value !== "string") return value
  const trimmed = value.trim()
  if (!trimmed || (!trimmed.startsWith("{") && !trimmed.startsWith("["))) return value
  try {
    return JSON.parse(trimmed)
  } catch {
    return value
  }
}

function normalizeBatchCalls(input: Record<string, any> | undefined): BatchCall[] {
  if (!input) return []
  let calls: unknown = input.tool_calls ?? input.calls ?? input
  if (calls && typeof calls === "object" && !Array.isArray(calls)) {
    const wrapped = calls as Record<string, unknown>
    calls = wrapped.tool_calls ?? wrapped.calls ?? calls
  }
  return Array.isArray(calls) ? (calls as BatchCall[]) : []
}

function normalizeBatchResults(rawOutput: string | undefined): BatchResult[] {
  const parsed = safeParseJson(rawOutput ?? "")
  if (!parsed || typeof parsed !== "object") return []
  const obj = parsed as Record<string, unknown>
  const results = obj.results
  return Array.isArray(results) ? (results as BatchResult[]) : []
}

function normalizeStatus(raw: unknown): "completed" | "error" | "running" {
  const text = String(raw ?? "").toLowerCase()
  if (text === "success" || text === "completed") return "completed"
  if (text === "running" || text === "pending") return "running"
  return "error"
}

function toDisplayOutput(rawResult: unknown, rawError: unknown): string {
  if (rawError != null && String(rawError).trim()) return String(rawError)
  const parsed = safeParseJson(rawResult)
  if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
    const obj = parsed as Record<string, unknown>
    const stdout = typeof obj.stdout === "string" ? obj.stdout.trim() : ""
    const stderr = typeof obj.stderr === "string" ? obj.stderr.trim() : ""
    if (stdout || stderr) return [stdout, stderr].filter(Boolean).join("\n")
    if (typeof obj.output === "string" && obj.output.trim()) return obj.output
    if (typeof obj.message === "string" && obj.message.trim()) return obj.message
    try {
      return JSON.stringify(obj, null, 2)
    } catch {
      return String(rawResult ?? "")
    }
  }
  return String(rawResult ?? "")
}

const inputCalls = computed(() => normalizeBatchCalls(props.input))
const outputResults = computed(() => normalizeBatchResults(props.output))

const items = computed<BatchItem[]>(() => {
  const maxLen = Math.max(inputCalls.value.length, outputResults.value.length)
  const built: BatchItem[] = []
  for (let i = 0; i < maxLen; i++) {
    const call = inputCalls.value[i] ?? {}
    const result = outputResults.value[i] ?? {}
    const tool = result.tool ?? call.tool ?? call.name ?? "unknown"
    const input = call.parameters ?? call.args ?? {}
    const status = normalizeStatus(result.status ?? (result.error ? "error" : "success"))
    built.push({
      id: `${tool}-${i}`,
      tool,
      input,
      status,
      output: toDisplayOutput(result.result, result.error),
    })
  }
  return built
})

const batchCount = computed(() => items.value.length)
const successCount = computed(() => items.value.filter((it) => it.status === "completed").length)
const failCount = computed(() => items.value.filter((it) => it.status === "error").length)
const summaryText = computed(() =>
  t("ui.tool.batch.summary", { success: successCount.value, fail: failCount.value }),
)

const batchTrigger = computed(() => ({
  title: t("ui.tool.batch"),
  subtitle: t("ui.tool.batch.subtitle", { count: batchCount.value }),
  args: [summaryText.value],
}))

const fallbackMarkdown = computed(() => {
  const text = props.output?.trim() || "(empty)"
  return `\`\`\`json\n${text}\n\`\`\``
})

function resolveRender(tool: string): ToolComponent {
  return (ToolRegistry.render(tool) ?? (GenericTool as unknown as ToolComponent)) as ToolComponent
}

function buildChildProps(item: BatchItem): ToolProps {
  return {
    tool: item.tool,
    input: item.input,
    metadata: { fromBatch: true },
    output: item.output,
    status: item.status,
    errorMessage: item.status === "error" ? item.output : undefined,
    hideDetails: false,
    defaultOpen: item.status !== "completed",
    forceOpen: props.forceOpen,
    locked: false,
  }
}
</script>

<style scoped>
[data-component="batch-child-tool"] :deep([data-component="basic-tool"].basic-tool-root:not([data-has-error])) {
  border: none;
  box-shadow: none;
  background: transparent;
}

[data-component="batch-child-tool"] :deep(.basic-tool-content) {
  border-top: none;
}
</style>
