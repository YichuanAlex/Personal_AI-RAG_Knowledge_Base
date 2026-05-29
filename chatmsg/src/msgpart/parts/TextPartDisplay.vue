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
      <div data-slot="text-part-copy-wrapper">
        <button
          type="button"
          data-slot="text-part-copy-button"
          :title="copied ? t('ui.message.copied') : t('ui.message.copy')"
          :aria-label="copied ? t('ui.message.copied') : t('ui.message.copy')"
          @click="handleCopy"
        >
          <Icon :name="copied ? 'check-small' : 'copy'" size="small" />
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from "vue"
import { useLanguage } from "../../runtime/i18n/LanguageContext"
import { useThrottledString } from "../../shared/hooks/useThrottledString"
import type { I18nLike } from "../../shared/types/i18n"
import MarkdownView from "../../markdown/core/MarkdownView.vue"
import Icon from "../../widget/icon/Icon.vue"
import type { MessagePartProps } from "../registry/PartRenderer"
import type { TextPart } from "../../shared/sdk"

const props = defineProps<MessagePartProps>()

const lang = useLanguage()
const t = (k: string) => lang.t(k)

// 助手正文原样展示，避免工作目录等绝对路径被“相对化”后出现空值或 "."
const rawText = computed(() => (props.part as TextPart).text ?? "")
const hasText = computed(() => rawText.value.length > 0)
const displayText = computed(() => rawText.value.trim())
const throttledText = useThrottledString(() => rawText.value, 100)
const copied = ref(false)

async function handleCopy() {
  const content = displayText.value
  if (!content) return
  await navigator.clipboard.writeText(content)
  copied.value = true
  setTimeout(() => { copied.value = false }, 2000)
}
</script>
