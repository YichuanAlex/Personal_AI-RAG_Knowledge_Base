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
import { useLanguage } from "../../runtime/i18n/LanguageContext"

const props = defineProps<MessagePartProps>()

const lang = useLanguage()
const t = (k: string) => lang.t(k)

// 助手正文原样展示，避免工作目录等绝对路径被「相对化」后出现空值或 "."
const rawText = computed(() => (props.part as TextPart).text ?? "")
const hasText = computed(() => rawText.value.length > 0)
const throttledText = useThrottledString(() => rawText.value, 100)
</script>
