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
    :trigger="{
      title: t('ui.tool.multiedit'),
      subtitle: multiSubtitle,
      args: multiArgs,
    }"
  >
    <div v-if="props.output" data-component="tool-output" class="max-h-80 overflow-y-auto" data-scrollable>
      <MarkdownView :text="props.output" />
    </div>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed } from "vue"
import BasicTool from "../shared/BasicTool.vue"
import MarkdownView from "../../../markdown/core/MarkdownView.vue"
import { useI18n } from "../../../widget/context"
import type { ToolProps } from "../../registry/ToolRegistry"

const props = defineProps<ToolProps>()
const { t } = useI18n()

interface EditEntry {
  filePath?: string
  oldString?: string
  newString?: string
}

const edits = computed(() => {
  const e = (props.input as { edits?: EditEntry[] }).edits
  return Array.isArray(e) ? e : []
})

const multiSubtitle = computed(() => {
  if (!edits.value.length) return ""
  const first = edits.value[0]
  const name = first.filePath?.split("/").pop() ?? ""
  const count = edits.value.length
  if (count === 1) return name
  return `${name} 等 ${count} 个文件`
})

const multiArgs = computed(() => {
  if (edits.value.length <= 1) return []
  const names = edits.value
    .slice(1, 4)
    .map(e => e.filePath?.split("/").pop() ?? "")
    .filter(Boolean)
  return names
})
</script>