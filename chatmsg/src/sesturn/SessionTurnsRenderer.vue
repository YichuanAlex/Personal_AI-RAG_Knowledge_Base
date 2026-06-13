<script setup lang="ts">
import TurnView from "./TurnView.vue"
import type { SessionTurnsRendererProps } from "./SessionTurnsRenderer.types"

const props = defineProps<SessionTurnsRendererProps>()

function wrapClass(messageId: string) {
  return props.wrapperClassList?.(messageId) ?? { "min-w-0 w-full max-w-full": true }
}
</script>

<template>
  <!-- 单组件包裹多轮：上一轮助手输出与下一轮用户气泡之间的间距（追问场景），统一 30px -->
  <div
    data-component="conversation-turns-content"
    class="flex min-w-0 w-full flex-col gap-[30px]"
  >
    <div
      v-for="message in props.messages"
      :key="message.id"
      :id="props.anchorFn?.(message.id)"
      :data-message-id="message.id"
      :class="wrapClass(message.id)"
      class="min-w-0 w-full"
    >
      <TurnView
        :sessionID="props.sessionID"
        :sessionTitle="props.sessionTitle"
        :messageID="message.id"
        :lastUserMessageID="props.lastUserMessageID"
        :responseText="props.responseTextMap?.[message.id]"
        :classes="props.turnClasses"
        :variant="props.variant"
        :botName="props.botName"
        :botAvatar="props.botAvatar"
        :userAvatar="props.userAvatar"
        :userName="props.userName"
        :onExportDocx="props.onExportDocx"
        :onExportPdf="props.onExportPdf"
        :onShare="props.onShare"
        :onSaveLocal="props.onSaveLocal"
        :onExtractSql="props.onExtractSql"
        :onThumbsUp="props.onThumbsUp"
        :onThumbsDown="props.onThumbsDown"
        :showTurnActions="props.showTurnActions"
        :showDiffs="props.showDiffs"
        :reasoningDisplay="props.reasoningDisplay"
      />
    </div>
  </div>
</template>
