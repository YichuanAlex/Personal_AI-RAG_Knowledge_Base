<template>
  <BasicTool
    :status="props.status"
    :output="props.output"
    :error-message="props.errorMessage"
    icon="window-cursor"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :trigger="{
      title: t('ui.tool.webfetch'),
      subtitle: webSub,
      args: webArgs,
    }"
  >
    <template #action>
      <span class="text-zinc-500" aria-hidden="true" title="open">↗</span>
    </template>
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
import type { ToolProps } from "../../registry/ToolRegistry"

const props = defineProps<ToolProps>()

const { t } = useI18n()
const webSub = computed(() => (props.input as { url?: string }).url || "")
const webArgs = computed(() => {
  const fmt = (props.input as { format?: string }).format
  return fmt ? ["format=" + fmt] : []
})
</script>
