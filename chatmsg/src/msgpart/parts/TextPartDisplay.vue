<template>
  <div v-if="hasText" data-component="text-part">
    <div data-slot="text-part-body">
      <MarkdownView
        class="min-w-0"
        :text="throttledText"
        :cache-key="(part as TextPart).id"
        :message-id="message.id"
        part-type="text"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { useThrottledString } from "../../shared/hooks/useThrottledString"
import MarkdownView from "../../markdown/core/MarkdownView.vue"
import type { MessagePartProps } from "../registry/PartRenderer"
import type { TextPart } from "../../shared/sdk"

const props = defineProps<MessagePartProps>()

const rawText = computed(() => (props.part as TextPart).text ?? "")
const hasText = computed(() => rawText.value.length > 0)
const throttledText = useThrottledString(() => rawText.value, 100)
</script>
