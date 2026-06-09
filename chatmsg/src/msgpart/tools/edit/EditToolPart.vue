<template>
  <BasicTool
    :status="props.status"
    :output="props.output"
    :error-message="props.errorMessage"
    icon="code-lines"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :trigger-shimmer="waitingForContent"
  >
    <template #trigger>
      <div data-component="edit-trigger" class="min-w-0 text-left text-sm">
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
        <div v-if="metaFilediff && isCompleted" data-slot="message-part-actions" class="mt-1 text-xs text-zinc-600">
          <component :is="DiffChanges" v-if="DiffChanges" :changes="metaFilediff" />
          <span v-else>diff</span>
        </div>
      </div>
    </template>
    <template v-if="showStreamingPreview" #streaming-preview>
      <FileToolStreamingPreview :text="streamingText" />
    </template>
    <div v-if="showFullContent" data-component="edit-content">
      <component v-if="DiffC" :is="DiffC" :before="diffBefore" :after="diffAfter" />
      <pre v-else class="max-h-64 overflow-auto rounded border border-zinc-200 p-2 text-xs">[diff: inject DiffComponent to enable]</pre>
    </div>
    <DiagnosticsDisplay :diagnostics="diags" :t="t" />
  </BasicTool>
</template>

<script setup lang="ts">
import { computed, inject, type Component } from "vue"
import { PathUtil } from "../../../shared/agutils/PathUtil"
import { SessionDataContext } from "../../../session/SessionDataContext"
import { DiffChangesKey, DiffComponentKey } from "../../../widget/context/render-keys"
import BasicTool from "../shared/BasicTool.vue"
import { useI18n } from "../../../widget/context"
import { PartDiagnostics } from "../../core/PartDiagnostics"
import DiagnosticsDisplay from "../../core/DiagnosticsDisplay.vue"
import { PartText } from "../../core/PartText"
import type { ToolProps } from "../../registry/ToolRegistry"
import FileToolStreamingPreview from "./FileToolStreamingPreview.vue"

const props = defineProps<ToolProps>()

const data = SessionDataContext.use()
const { t } = useI18n()

const DiffC = inject<Component | undefined>(DiffComponentKey, undefined)
const DiffChanges = inject<Component | undefined>(DiffChangesKey, undefined)

const inp = computed(() => {
  const raw = props.input as { filePath?: string; path?: string; oldString?: string; newString?: string }
  return { ...raw, filePath: raw.filePath ?? raw.path }
})
const meta = computed(() => props.metadata as { filediff?: { file: string; before: string; after: string }; diagnostics?: Record<string, any[]> } | undefined)
const metaFilediff = computed(() => meta.value?.filediff)
const fileName = computed(() => PathUtil.getFilename(inp.value.filePath ?? ""))
const filePathHasSlash = computed(() => (inp.value.filePath ?? "").includes("/"))
const subdir = computed(() =>
  PartText.getDirectory(inp.value.filePath || "", (data as { directory?: string }).directory || ""),
)

const isRunning = computed(() => props.status === "running" || props.status === "pending")
const isCompleted = computed(() => props.status === "completed")

const streamingText = computed(() => {
  const after = metaFilediff.value?.after ?? inp.value.newString ?? ""
  return typeof after === "string" ? after : ""
})
const hasStreamingText = computed(() => Boolean(streamingText.value.trim()))
const hasEditBlock = computed(() => Boolean(metaFilediff.value?.file || inp.value.filePath))

const waitingForContent = computed(() => isRunning.value && !hasStreamingText.value && !metaFilediff.value?.file)
const showStreamingPreview = computed(() => isRunning.value && hasStreamingText.value)
const showFullContent = computed(() => isCompleted.value && hasEditBlock.value)

const titleText = computed(() => {
  if (isRunning.value && fileName.value) {
    return t("ui.messagePart.edit.running", { file: fileName.value })
  }
  return t("ui.messagePart.title.edit")
})

const diffBefore = computed(() => ({
  name: metaFilediff.value?.file || inp.value.filePath,
  contents: metaFilediff.value?.before ?? inp.value.oldString,
}))
const diffAfter = computed(() => ({
  name: metaFilediff.value?.file || inp.value.filePath,
  contents: metaFilediff.value?.after ?? inp.value.newString,
}))
const diags = computed(() => PartDiagnostics.collect(meta.value?.diagnostics, inp.value.filePath))
</script>
