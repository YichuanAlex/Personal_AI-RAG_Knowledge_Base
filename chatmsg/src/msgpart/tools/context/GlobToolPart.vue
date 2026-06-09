<template>
  <BasicTool
    :status="props.status"
    :output="props.output"
    :error-message="props.errorMessage"
    icon="magnifying-glass-menu"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :trigger="{
      title: t('ui.tool.glob'),
      subtitle: globSub,
      args: globArgs,
    }"
  >
    <div v-if="props.output" data-component="tool-output" class="max-h-80 overflow-y-auto" data-scrollable>
      <MarkdownView :text="props.output" />
    </div>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { SessionDataContext } from "../../../session/SessionDataContext"
import BasicTool from "../shared/BasicTool.vue"
import MarkdownView from "../../../markdown/core/MarkdownView.vue"
import { useI18n } from "../../../widget/context"
import { PartText } from "../../core/PartText"
import type { ToolProps } from "../../registry/ToolRegistry"

const props = defineProps<ToolProps>()

const data = SessionDataContext.use()
const { t } = useI18n()

const globSub = computed(() =>
  PartText.getDirectory(
    (props.input as { path?: string }).path || "/",
    (data as { directory?: string }).directory || "",
  ),
)
const globArgs = computed(() => {
  const p = (props.input as { pattern?: string }).pattern
  return p ? [`pattern=${p}`] : []
})
</script>
