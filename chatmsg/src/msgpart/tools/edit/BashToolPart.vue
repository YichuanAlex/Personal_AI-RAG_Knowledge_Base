<template>
  <BasicTool
    :status="props.status"
    :output="props.output"
    :error-message="props.errorMessage"
    icon="console"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :trigger="{
      title: t('ui.tool.shell'),
      subtitle: shellSubtitle,
    }"
  >
    <div data-component="tool-output" class="max-h-80 overflow-y-auto" data-scrollable>
      <MarkdownView :text="bashMd" />
    </div>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { SessionDataContext } from "../../../session/SessionDataContext"
import { stripAnsi } from "../../../shared/utils/stripAnsi"
import BasicTool from "../shared/BasicTool.vue"
import MarkdownView from "../../../markdown/core/MarkdownView.vue"
import { useI18n } from "../../../widget/context"
import type { ToolProps } from "../../registry/ToolRegistry"

const props = defineProps<ToolProps>()

const { t } = useI18n()

const shellSubtitle = computed(() => {
  const cmd = (props.input as { command?: string }).command ?? ""
  if (cmd) return cmd.length > 60 ? cmd.slice(0, 60) + "…" : cmd
  return (props.input as { description?: string }).description ?? ""
})

const bashMd = computed(() => {
  const cmd = props.input.command ?? (props.metadata as { command?: string }).command ?? ""
  const out = props.output || (props.metadata as { output?: string }).output
  const normalizedOut = out ? stripAnsi(String(out)).replace(/\s+$/, "") : ""
  const body = normalizedOut ? "\n" + normalizedOut : ""
  return `\`\`\`command\n$ ${cmd}${body}\n\`\`\``
})
</script>
