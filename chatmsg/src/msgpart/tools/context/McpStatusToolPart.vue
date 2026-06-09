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
      title: t('ui.tool.mcpStatus'),
      subtitle: statusSubtitle,
      args: statusArgs,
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

interface McpServerInfo {
  name?: string
  status?: string
  url?: string
  type?: string
}

interface McpStatusResult {
  code?: number
  servers?: McpServerInfo[]
  count?: number
}

function parseOutput(output?: string): McpStatusResult | null {
  if (!output) return null
  try {
    return JSON.parse(output) as McpStatusResult
  } catch {
    return null
  }
}

const parsed = computed(() => parseOutput(props.output))

const statusSubtitle = computed(() => {
  const data = parsed.value
  if (!data?.servers?.length) return ""
  const first = data.servers[0]
  const parts: string[] = []
  if (first.url) parts.push(first.url)
  if (first.status) parts.push(first.status === "connected" ? "✅ connected" : first.status === "reconnecting" ? "🔄 reconnecting" : first.status)
  return parts.join(" · ") || `${data.count ?? data.servers.length} servers`
})

const statusArgs = computed(() => {
  const data = parsed.value
  if (!data?.servers?.length) return []
  const args: string[] = []
  for (const srv of data.servers) {
    if (srv.name) args.push(srv.name)
    if (srv.type && srv.type !== "remote") args.push(`type=${srv.type}`)
  }
  return args.slice(0, 3)
})
</script>