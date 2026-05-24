<template>
  <div v-if="hasPreview" data-slot="reasoning-card-preview" data-component="file-tool-streaming-preview">
    <span
      v-for="(line, i) in previewLines"
      :key="i"
      data-slot="reasoning-preview-line"
      :data-line-index="i"
    >{{ line }}</span>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import { useThrottledString } from "../../../shared/hooks/useThrottledString"
import { PartText } from "../../core/PartText"

const props = defineProps<{
  text: string
}>()

const throttled = useThrottledString(() => props.text.trim(), PartText.TEXT_RENDER_THROTTLE_MS)

/** 取最新 3 行非空文本，与 ReasoningCardView 预览逻辑一致 */
const previewLines = computed(() => {
  const raw = throttled.value
  if (!raw) return ["", "", ""]
  const lines = raw.split(/\n/).filter((l) => l.trim())
  const last3 = lines.slice(-3)
  while (last3.length < 3) last3.unshift("")
  return last3
})

const hasPreview = computed(() => previewLines.value.some((l) => l.trim()))
</script>
