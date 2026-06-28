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
    >{{ fileName }}</span>
    <span v-else data-slot="write-begin-filename-placeholder" class="write-begin-chip__filename write-begin-chip__filename--muted">
      {{ t("ui.messagePart.writeBegin.waitingPath") }}
    </span>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { PathUtil } from "../../../shared/agutils/PathUtil"
import Icon from "../../../widget/icon/Icon.vue"
import { useI18n } from "../../../widget/context"
import type { ToolProps } from "../../registry/ToolRegistry"
import { extractPartialJsonStringField } from "../../../sesturn/fileWriteActivity"

const props = defineProps<ToolProps>()
const { t } = useI18n()

const filePath = computed(() => {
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

const statusLabel = computed(() => {
  if (isRunning.value) return t("ui.messagePart.writeBegin.creating")
  if (props.status === "error") return t("ui.messagePart.writeBegin.failed")
  return t("ui.messagePart.writeBegin.created")
})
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

.write-begin-chip[data-status="error"] .write-begin-chip__filename {
  color: rgb(220 38 38);
}
</style>
