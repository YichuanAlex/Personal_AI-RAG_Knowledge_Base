<template>
  <div
    data-component="mcp-tool-group"
    :data-busy="props.busy ? '' : undefined"
    :data-expanded="expanded ? '' : undefined"
  >
    <button
      type="button"
      data-slot="mcp-tool-group-trigger"
      class="flex w-full cursor-pointer items-center gap-2"
      :aria-expanded="expanded"
      @click.stop="toggleExpanded"
    >
      <span data-slot="mcp-tool-group-summary" class="flex min-w-0 flex-grow items-center gap-2">
        <span data-slot="mcp-tool-group-icon" style="display: flex"><Icon name="mcp" size="small" /></span>
        <span
          data-slot="mcp-tool-group-summary-text"
          :data-shimmer="props.busy ? '' : undefined"
        >{{ summaryText }}</span>
      </span>
      <span data-slot="mcp-tool-group-chevron" aria-hidden="true">
        <Icon name="chevron-down" size="small" />
      </span>
    </button>
    <div v-if="expanded" data-slot="mcp-tool-group-content" class="space-y-1">
      <PartRendererView
        v-for="x in props.parts"
        :key="x.part.id"
        :part="x.part"
        :message="(x.message as any)"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, inject, ref, watch } from "vue"
import { type AssistantMessage } from "../shared/sdk/client"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import Icon from "../widget/icon/Icon.vue"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import type { ContextToolPart } from "./PartUtils"
import { turnProcessPinScrollKey } from "./turnProcessViewportContext"

/**
 * 路线 1：连续同一 MCP server 工具调用的折叠摘要
 *
 * 摘要文案：「调用 {{server}} {{count}} 次」（点开后逐项渲染各 tool part）。
 * 与 ContextToolGroupView 的区别：
 * - ContextToolGroup 处理本地文件读取类工具（read/glob/grep/list），按工具种类聚合；
 * - McpToolGroup 处理外部 MCP 服务器调用，按 server 聚合。
 */
const props = defineProps<{
  /** 同一 server 的连续 MCP tool parts */
  parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]
  /** MCP server 名（来自 part.metadata.mcpServer） */
  server: string
  busy?: boolean
  defaultExpanded?: boolean
}>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)
const pinProcessScroll = inject(turnProcessPinScrollKey, undefined)

const expanded = ref(props.defaultExpanded ?? false)

function toggleExpanded() {
  pinProcessScroll?.()
  expanded.value = !expanded.value
}

watch(
  () => props.defaultExpanded,
  (open) => {
    if (open) expanded.value = true
  },
)

const summaryText = computed(() =>
  t("ui.sessionTurn.mcpGroup.calledServer", {
    server: props.server,
    count: props.parts.length,
  }),
)
</script>
