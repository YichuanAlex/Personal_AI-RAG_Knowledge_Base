<template>
  <div
    data-component="write-begin-chip"
    class="write-begin-chip"
    :data-status="props.status ?? 'pending'"
    :data-shimmer="waitingForPath ? '' : undefined"
  >
    <span data-slot="write-begin-icon" class="write-begin-chip__icon" aria-hidden="true">
      <Icon name="code-lines" size="small" />
    </span>
    <span data-slot="write-begin-label" class="write-begin-chip__label">{{ statusLabel }}</span>
    <span
      v-if="fileName"
      data-slot="write-begin-filename"
      class="write-begin-chip__filename"
      :class="{ 'write-begin-chip__filename--clickable': fileClickable }"
      :role="fileClickable ? 'button' : undefined"
      :tabindex="fileClickable ? 0 : undefined"
      :title="fileClickable ? t('ui.messagePart.writeBegin.openFileHint') : undefined"
      @click="onFilenameClick"
      @keydown.enter.prevent="onFilenameClick"
    >{{ fileName }}</span>
    <span v-else data-slot="write-begin-filename-placeholder" class="write-begin-chip__filename write-begin-chip__filename--muted">
      {{ t("ui.messagePart.writeBegin.waitingPath") }}
    </span>
  </div>
</template>

<script setup lang="ts">
import { computed, inject, ref, watch } from "vue"
import { PathUtil } from "../../../shared/agutils/PathUtil"
import Icon from "../../../widget/icon/Icon.vue"
import { useI18n } from "../../../widget/context"
import type { ToolProps } from "../../registry/ToolRegistry"
import { extractPartialJsonStringField } from "../../../sesturn/fileWriteActivity"
import { ChatmsgToolEventsKey } from "../toolEvents"

const props = defineProps<ToolProps>()
const { t } = useI18n()

const toolEvents = inject(ChatmsgToolEventsKey, undefined)

function extractOutputPath(output?: string): string | null {
  if (!output?.trim()) return null
  try {
    const parsed = JSON.parse(output) as { path?: unknown }
    if (typeof parsed.path === "string" && parsed.path.trim()) {
      return parsed.path.trim()
    }
  } catch {
    const fromPartial = extractPartialJsonStringField(output, "path")
    if (fromPartial) return fromPartial
  }
  return null
}

const filePath = computed(() => {
  const resolved = extractOutputPath(props.output)
  if (resolved) return resolved

  const input = props.input ?? {}
  const raw = props.raw ?? ""
  const path =
    (typeof input.filePath === "string" && input.filePath.trim())
    || (typeof input.path === "string" && input.path.trim())
    || extractPartialJsonStringField(raw, "filePath")
    || extractPartialJsonStringField(raw, "path")
  return path
})

const fileName = computed(() => PathUtil.getFilename(filePath.value))
const isRunning = computed(() => props.status === "running" || props.status === "pending")
const waitingForPath = computed(() => isRunning.value && !fileName.value)

/** 已创建：非 running/pending 且非 error，且文件名已就绪 */
const fileCreated = computed(() => !isRunning.value && props.status !== "error" && !!fileName.value)

/** 可点击：有文件名且非 error（running 中文件已创建可点；error 不可点） */
const fileClickable = computed(() => !!fileName.value && props.status !== "error")

const statusLabel = computed(() => {
  if (isRunning.value) return t("ui.messagePart.writeBegin.creating")
  if (props.status === "error") return t("ui.messagePart.writeBegin.failed")
  return t("ui.messagePart.writeBegin.created")
})

// running → created 切换时触发一次「文件已创建」回调（历史消息回放不触发）。
// 用 firedPath 防止同一文件因状态抖动重复触发。
const firedPath = ref<string | null>(null)
watch(fileCreated, (created) => {
  if (!created) return
  const path = filePath.value
  if (!path || firedPath.value === path) return
  firedPath.value = path
  toolEvents?.onWriteFileCreated?.({ path, fileName: fileName.value })
})

function onFilenameClick() {
  if (!fileClickable.value) return
  const path = filePath.value
  if (!path) return
  toolEvents?.onWriteFileOpen?.({ path, fileName: fileName.value })
}
</script>

<style scoped>
.write-begin-chip {
  display: flex;
  align-items: center;
  gap: 0.375rem;
  min-width: 0;
  padding: 0.125rem 0;
  font-size: var(--font-size-base);
  line-height: 1.35;
}

.write-begin-chip__icon {
  display: inline-flex;
  flex-shrink: 0;
  color: rgb(113 113 122);
}

.write-begin-chip__label {
  flex-shrink: 0;
  color: rgb(113 113 122);
}

.write-begin-chip__filename {
  min-width: 0;
  font-weight: 500;
  color: rgb(37 99 235);
  word-break: break-all;
}

.write-begin-chip__filename--muted {
  font-weight: 400;
  color: rgb(161 161 170);
}

.write-begin-chip__filename--clickable {
  cursor: pointer;
  border-radius: 4px;
  transition: color 0.15s ease, background-color 0.15s ease;
}

.write-begin-chip__filename--clickable:hover {
  color: rgb(29 78 216);
  background-color: rgb(37 99 235 / 0.08);
}

.write-begin-chip__filename--clickable:focus-visible {
  outline: 2px solid rgb(37 99 235 / 0.4);
  outline-offset: 1px;
}

.write-begin-chip[data-status="error"] .write-begin-chip__filename {
  color: rgb(220 38 38);
}
</style>
