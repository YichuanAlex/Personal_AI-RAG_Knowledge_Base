<template>
  <ContextToolGroupView
    v-if="entry.kind === 'context'"
    :parts="entry.parts"
    :busy="toolGroupBusy"
    :default-expanded="toolGroupDefaultExpanded"
  />
  <McpToolGroupView
    v-else-if="entry.kind === 'mcp'"
    :parts="entry.parts"
    :server="entry.server"
    :busy="toolGroupBusy"
    :default-expanded="toolGroupDefaultExpanded"
  />
  <div
    v-else
    :data-slot="actionViewport ? 'turn-action-entry' : undefined"
    :data-process-step-busy="processViewport && processPartBusy ? '' : undefined"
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
        :promote-as-sole-reply="false"
        :compact="compactReasoning"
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
        :hide-details="processViewport"
        :compact-tool-error="!processViewport"
        :default-open="processViewport ? false : toolDefaultOpen"
      />
  </div>
</template>

<script setup lang="ts">
import {
  type Part as PartType,
  type ReasoningPart,
  type ToolPart,
} from "../shared/sdk/client"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import ContextToolGroupView from "./ContextToolGroupView.vue"
import McpToolGroupView from "./McpToolGroupView.vue"
import ReasoningCardView from "./ReasoningCardView.vue"
import WriteFileActivityView from "./WriteFileActivityView.vue"
import { isFileWriteActivityTool } from "./fileWriteActivity"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"

const props = defineProps<{
  entry: TimelineGroupEntry
  finalTextPartID?: string
  working: boolean
  latestAssistantMessageID: string
  toolDefaultOpen?: boolean
  toolGroupBusy?: boolean
  toolGroupDefaultExpanded?: boolean
  compactReasoning?: boolean
  processViewport?: boolean
  actionViewport?: boolean
  processPartBusy?: boolean
}>()

function isFileWriteTimelinePart(part: PartType): boolean {
  return isFileWriteActivityTool(part)
}
</script>
