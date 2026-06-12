<template>
  <div
    v-if="model"
    data-component="write-file-activity-card"
    :data-state="visualState"
    :data-mode="model.mode"
  >
    <div data-slot="write-file-activity-header" class="write-file-activity-header">
      <span data-slot="write-file-activity-icon" aria-hidden="true">
        <Icon name="code-lines" size="small" />
      </span>
      <span
        data-slot="write-file-activity-title"
        class="write-file-activity-title"
        :data-shimmer="model.mode === 'waiting' && props.working ? '' : undefined"
      >{{ titleText }}</span>
      <FilePreviewToolbar
        v-if="model.mode === 'flyfish'"
        class="write-file-activity-toolbar"
        @enlarge="previewRef?.openFullscreen()"
        @export="previewRef?.exportFile()"
      />
    </div>

    <FileToolStreamingPreview
      v-if="model.mode === 'streaming'"
      :text="model.content"
    />

    <div v-if="model.mode === 'flyfish'" data-slot="write-file-activity-body">
      <ReportFilePreview
        ref="previewRef"
        :file-path="model.filePath"
        :content="model.content"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from "vue"
import type { AssistantMessage, ToolPart } from "../shared/sdk/client"
import Icon from "../widget/icon/Icon.vue"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import FileToolStreamingPreview from "../msgpart/tools/edit/FileToolStreamingPreview.vue"
import ReportFilePreview from "../msgpart/tools/edit/ReportFilePreview.vue"
import FilePreviewToolbar from "../msgpart/tools/edit/FilePreviewToolbar.vue"
import { resolveFileWriteActivity, type FileWriteActivityModel } from "./fileWriteActivity"

const props = defineProps<{
  part: ToolPart
  message: AssistantMessage
  working: boolean
  allowFirstSeenHold: boolean
}>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)

const previewRef = ref<InstanceType<typeof ReportFilePreview> | null>(null)

const resolvedModel = computed(() => resolveFileWriteActivity(props.part))
const model = ref<FileWriteActivityModel | null>(null)
const STREAMING_HOLD_MS = 1200
let holdTimer: ReturnType<typeof setTimeout> | undefined

function clearHoldTimer() {
  if (holdTimer) {
    clearTimeout(holdTimer)
    holdTimer = undefined
  }
}

watch(
  resolvedModel,
  (next, prev) => {
    clearHoldTimer()
    if (!next) {
      model.value = null
      return
    }
    if (!props.working) {
      model.value = settleFileWriteModelOnStop(next)
      return
    }
    // 正在写入时始终优先展示流式态
    if (next.mode === "streaming" || next.mode === "waiting") {
      model.value = next
      return
    }
    // completed 到达过快时，短暂保留流式态，避免用户完全看不到写入过程
    if (next.mode === "flyfish"
      && ((prev && (prev.mode === "streaming" || prev.mode === "waiting"))
        || (!prev && props.allowFirstSeenHold))) {
      model.value = {
        ...next,
        mode: "streaming",
      }
      holdTimer = setTimeout(() => {
        model.value = next
        holdTimer = undefined
      }, STREAMING_HOLD_MS)
      return
    }
    model.value = next
  },
  { immediate: true },
)

watch(
  () => props.working,
  (active) => {
    if (active) return
    clearHoldTimer()
    const next = resolvedModel.value
    model.value = next ? settleFileWriteModelOnStop(next) : null
  },
)

onUnmounted(() => {
  clearHoldTimer()
})

const visualState = computed(() => {
  if (!model.value) return "hidden"
  if (!props.working && model.value.mode !== "flyfish") {
    return model.value.content.trim() ? "completed" : "waiting"
  }
  if (model.value.mode === "flyfish") return "completed"
  if (model.value.mode === "streaming") return "streaming"
  return "waiting"
})

/** 用户停止后：结束流式/等待动画，有内容则落成已完成预览 */
function settleFileWriteModelOnStop(next: FileWriteActivityModel): FileWriteActivityModel {
  if (next.mode === "flyfish") return next
  if (next.content.trim()) return { ...next, mode: "flyfish" }
  return { ...next, mode: "waiting" }
}

const titleText = computed(() => {
  const m = model.value
  if (!m) return ""
  const file = m.fileName || m.filePath || "文件"
  if (m.mode === "flyfish") {
    return m.tool === "write"
      ? t("ui.messagePart.write.completed", { file })
      : t("ui.messagePart.edit.completed", { file })
  }
  if (m.tool === "write") {
    return t("ui.messagePart.write.running", { file })
  }
  return t("ui.messagePart.edit.running", { file })
})
</script>
