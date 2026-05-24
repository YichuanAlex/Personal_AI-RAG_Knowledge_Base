<template>
  <div v-if="throttledText" data-component="reasoning-part">
    <MarkdownView
      :text="throttledText"
      :cache-key="part.id"
      :message-id="message.id"
      part-type="reasoning"
    />
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { useThrottledString } from "../../shared/hooks/useThrottledString"
import MarkdownView from "../../markdown/core/MarkdownView.vue"
import { PartText } from "../core/PartText"
import type { MessagePartProps } from "../registry/PartRenderer"

const props = defineProps<MessagePartProps>()

type ReasoningLikePart = MessagePartProps["part"] & { id: string; text: string }
const text = computed(() => (props.part as ReasoningLikePart).text.trim())
const throttledText = useThrottledString(() => text.value, PartText.TEXT_RENDER_THROTTLE_MS)
</script>
