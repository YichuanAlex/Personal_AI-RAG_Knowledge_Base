<template>
  <template v-for="entry in entries" :key="entry.key">
    <ContextToolGroupView
      v-if="entry.kind === 'context'"
      :parts="entry.parts"
      :busy="isToolGroupBusy(entry)"
      :detail-only="detailOnly"
    />
    <McpToolGroupView
      v-else-if="entry.kind === 'mcp'"
      :parts="entry.parts"
      :server="entry.server"
      :busy="isToolGroupBusy(entry)"
      :detail-only="detailOnly"
    />
    <div
      v-else
      :data-message-id="entry.messageID"
      :data-part-id="entry.part.id"
      :data-part-type="entry.part.type"
      :data-final-text="entry.part.id === finalTextPartID ? '' : undefined"
      :data-text-segment="entry.part.type === 'text' ? entry.textSegment : undefined"
    >
      <ReasoningCardView
        v-if="entry.part.type === 'reasoning'"
        :part="(entry.part as ReasoningPart)"
        :message="entry.message"
        :working="working"
        :content-after="entry.contentAfterReasoning ?? false"
      />
      <WriteFileActivityView
        v-else-if="isFileWriteTimelinePart(entry.part)"
        :part="(entry.part as ToolPart)"
        :message="entry.message"
        :working="working"
        :allow-first-seen-hold="entry.messageID === latestAssistantMessageID"
      />
      <PartRendererView
        v-else
        :part="entry.part"
        :message="(entry.message as any)"
        :default-open="toolDefaultOpen(entry.part)"
      />
    </div>
  </template>
</template>

<script setup lang="ts">
import type { AssistantMessage, Part as PartType, ReasoningPart, ToolPart } from "../shared/sdk/client"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import ContextToolGroupView from "./ContextToolGroupView.vue"
import McpToolGroupView from "./McpToolGroupView.vue"
import ReasoningCardView from "./ReasoningCardView.vue"
import WriteFileActivityView from "./WriteFileActivityView.vue"
import { isFileWriteActivityTool } from "./fileWriteActivity"
import type { ContextToolPart } from "./PartUtils"

export type TimelineGroupEntry =
  | {
      kind: "part"
      key: string
      messageID: string
      message: AssistantMessage
      part: PartType
      textSegment?: "transition" | "final"
      contentAfterReasoning?: boolean
    }
  | {
      kind: "context"
      key: string
      parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]
    }
  | {
      kind: "mcp"
      key: string
      server: string
      parts: { messageID: string; message: AssistantMessage; part: ContextToolPart }[]
    }

defineProps<{
  entries: TimelineGroupEntry[]
  working: boolean
  finalTextPartID: string | undefined
  latestAssistantMessageID: string
  isToolGroupBusy: (entry: TimelineGroupEntry) => boolean
  toolDefaultOpen: (part: PartType) => boolean
  /** 嵌在活动带内：context/mcp 组只展示明细，不重复摘要行 */
  detailOnly?: boolean
}>()

function isFileWriteTimelinePart(part: PartType): boolean {
  return isFileWriteActivityTool(part)
}
</script>
