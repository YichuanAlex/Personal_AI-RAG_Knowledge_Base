<template>
  <BasicTool
    :status="props.status"
    :output="props.output"
    :error-message="props.errorMessage"
    icon="code-lines"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="showFlyfishPreview"
    :hide-collapse-icon="showCompletedBody"
    :trigger-shimmer="waitingForContent"
  >
    <template #trigger>
      <div data-component="write-trigger" class="min-w-0 text-left text-sm">
        <div data-slot="message-part-title-area">
          <div data-slot="message-part-title">
            <span
              data-slot="message-part-title-text"
              :data-shimmer="isRunning ? '' : undefined"
            >{{ titleText }}</span>
            <span v-if="!isRunning" data-slot="message-part-title-filename">{{ fileName }}</span>
          </div>
          <div v-if="filePathHasSlash && !isRunning" data-slot="message-part-path" class="text-xs text-zinc-500">
            <span data-slot="message-part-directory">{{ subdir }}</span>
          </div>
        </div>
      </div>
    </template>
    <template v-if="showFlyfishPreview" #action>
      <FilePreviewToolbar
        @enlarge="previewRef?.openFullscreen()"
        @export="previewRef?.exportFile()"
      />
    </template>
    <template v-if="showStreamingPreview" #streaming-preview>
      <FileToolStreamingPreview :text="contentText" />
    </template>
    <template v-if="showCompletedBody" #persistent>
      <ReportFilePreview
        v-if="showFlyfishPreview"
        ref="previewRef"
        :file-path="inp.filePath"
        :content="contentText"
      />
      <div v-else-if="showRawFallback" data-component="write-content">
        <component v-if="CodeC" :is="CodeC" :file="codeFile" overflow="scroll" />
        <pre v-else class="max-h-64 overflow-auto rounded border border-zinc-200 p-2 text-xs">{{ contentText }}</pre>
      </div>
      <DiagnosticsDisplay :diagnostics="diags" :t="t" />
    </template>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed, inject, ref, type Component } from "vue"
import { PathUtil } from "../../../shared/agutils/PathUtil"
import { Encode } from "../../../shared/agutils/Encode"
import { SessionDataContext } from "../../../session/SessionDataContext"
import { CodeComponentKey } from "../../../widget/context/render-keys"
import BasicTool from "../shared/BasicTool.vue"
import { useI18n } from "../../../widget/context"
import { PartDiagnostics } from "../../core/PartDiagnostics"
import DiagnosticsDisplay from "../../core/DiagnosticsDisplay.vue"
import { PartText } from "../../core/PartText"
import type { ToolProps } from "../../registry/ToolRegistry"
import ReportFilePreview from "./ReportFilePreview.vue"
import FilePreviewToolbar from "./FilePreviewToolbar.vue"
import FileToolStreamingPreview from "./FileToolStreamingPreview.vue"

const props = defineProps<ToolProps>()
const previewRef = ref<InstanceType<typeof ReportFilePreview> | null>(null)

const data = SessionDataContext.use()
const { t } = useI18n()

const CodeC = inject<Component | undefined>(CodeComponentKey, undefined)

const inp = computed(() => {
  const raw = props.input as { filePath?: string; path?: string; content?: string }
  return { ...raw, filePath: raw.filePath ?? raw.path }
})
const fileName = computed(() => PathUtil.getFilename(inp.value.filePath ?? ""))
const filePathHasSlash = computed(() => (inp.value.filePath ?? "").includes("/"))
const subdir = computed(() =>
  PartText.getDirectory(inp.value.filePath || "", (data as { directory?: string }).directory || ""),
)
const contentText = computed(() => inp.value.content ?? "")
const hasContent = computed(() => Boolean(contentText.value.trim()))
const isRunning = computed(() => props.status === "running" || props.status === "pending")
const isCompleted = computed(() => props.status === "completed")

/** 尚无内容：整卡 shimmer；有内容流式写入：下方 3 行预览 */
const waitingForContent = computed(() => isRunning.value && !hasContent.value)
const showStreamingPreview = computed(() => isRunning.value && hasContent.value)

const showFlyfishPreview = computed(() => {
  if (!isCompleted.value || !hasContent.value) return false
  const lower = fileName.value.toLowerCase()
  return lower.endsWith(".md") || lower.endsWith(".markdown") || lower.endsWith(".pdf")
})
const showRawFallback = computed(() => isCompleted.value && hasContent.value && !showFlyfishPreview.value)
/** 完成后常驻展示区（Flyfish 或源码），与思考区「完成后自动折叠」不同 */
const showCompletedBody = computed(() => showFlyfishPreview.value || showRawFallback.value)

const titleText = computed(() => {
  if (isRunning.value && fileName.value) {
    return t("ui.messagePart.write.running", { file: fileName.value })
  }
  if (isCompleted.value && fileName.value) {
    return t("ui.messagePart.write.completed", { file: fileName.value })
  }
  return t("ui.messagePart.title.write")
})

const codeFile = computed(() => ({
  name: inp.value.filePath,
  contents: inp.value.content,
  cacheKey: Encode.checksum(inp.value.content ?? ""),
}))
const diags = computed(() =>
  PartDiagnostics.collect(
    (props.metadata as { diagnostics?: Record<string, any[]> } | undefined)?.diagnostics,
    inp.value.filePath,
  ),
)
</script>
