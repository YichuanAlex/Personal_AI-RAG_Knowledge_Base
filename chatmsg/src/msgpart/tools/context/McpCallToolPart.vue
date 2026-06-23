<template>
  <BasicTool
    icon="mcp"
    :hide-details="props.hideDetails"
    :default-open="props.defaultOpen"
    :force-open="props.forceOpen"
    :locked="props.locked"
    :loading="isLoading"
    :trigger-shimmer="isLoading"
    :collapsible="true"
    :duration-seconds="props.durationSeconds"
    :trigger="callTrigger"
  >
    <div data-component="tool-output" class="mcp-call-detail-wrap">
      <McpCallDetailPanel
        :tool-key="toolKey"
        :server="server"
        :parsed-arguments="parsedArguments"
        :raw-arguments="rawArguments"
        :output="props.output"
        :empty-text="emptyDetailText"
      />
    </div>
  </BasicTool>
</template>

<script setup lang="ts">
import { computed } from "vue"
import BasicTool from "../shared/BasicTool.vue"
import McpCallDetailPanel from "./McpCallDetailPanel.vue"
import { useI18n } from "../../../widget/context"
import type { ToolProps } from "../../registry/ToolRegistry"
import {
  buildMcpCallArgSummary,
  parseMcpCallArguments,
  resolveServerFromToolKey,
  shortToolNameFromKey,
} from "./mcpCallDisplay"

const props = defineProps<ToolProps>()
const { t } = useI18n()

const toolKey = computed(() => {
  const k = props.input?.tool_key
  return typeof k === "string" ? k.trim() : ""
})

const rawArguments = computed(() => props.input?.arguments)

const parsedArguments = computed(() => parseMcpCallArguments(rawArguments.value))

const isLoading = computed(
  () => props.status === "running" || props.status === "pending",
)

const server = computed(() => resolveServerFromToolKey(toolKey.value))

const emptyDetailText = computed(() =>
  isLoading.value ? t("ui.tool.detailLoading") : t("ui.tool.detailEmpty"),
)

const callTrigger = computed(() => {
  const key = toolKey.value
  const shortName = shortToolNameFromKey(key)
  const argSummary = buildMcpCallArgSummary(parsedArguments.value, rawArguments.value)
  const subtitleParts: string[] = []
  if (server.value) subtitleParts.push(server.value)
  if (argSummary) subtitleParts.push(argSummary)
  return {
    title: shortName,
    titleClass: "basic-tool-tool-title--compact",
    subtitle: subtitleParts.length > 0 ? subtitleParts.join(" · ") : undefined,
  }
})
</script>

<style scoped>
.mcp-call-detail-wrap {
  width: 100%;
  min-width: 0;
  align-items: stretch;
  align-self: stretch;
  padding: 0;
  height: auto;
}
</style>
