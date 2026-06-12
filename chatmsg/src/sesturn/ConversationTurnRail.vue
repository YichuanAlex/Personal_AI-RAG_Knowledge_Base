<template>
  <aside
    v-if="messages.length > 0"
    data-component="conversation-turn-rail-sidebar"
    aria-label="Conversation turns"
  >
    <div data-slot="conversation-turn-rail-track">
      <ConversationTurnRailNode
        v-for="(message, index) in messages"
        :key="message.id"
        :message-i-d="message.id"
        :is-first="index === 0"
        :is-last="index === messages.length - 1"
        :active="activeMessageID === message.id"
        @select="emit('select', message.id)"
      />
    </div>
  </aside>
</template>

<script setup lang="ts">
import type { UserMessage } from "../shared/sdk"
import ConversationTurnRailNode from "./ConversationTurnRailNode.vue"

defineProps<{
  messages: UserMessage[]
  activeMessageID?: string
}>()

const emit = defineEmits<{ select: [messageID: string] }>()
</script>
