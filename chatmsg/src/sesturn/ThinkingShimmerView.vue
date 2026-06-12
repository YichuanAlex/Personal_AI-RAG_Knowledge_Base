<template>
  <!-- 与 ReasoningCardView 流式标题行共用 icon 槽与排版，避免占位阶段圆点/扫光不一致 -->
  <div v-if="show" data-component="thinking-shimmer" role="status">
    <span data-slot="reasoning-card-summary" class="flex min-w-0 flex-grow items-center gap-2">
      <span data-slot="reasoning-card-icon">
        <BusyInlineDot variant="thinking" />
      </span>
      <span data-slot="thinking-shimmer-text">{{ label }}</span>
      <span v-if="props.heading" data-slot="thinking-shimmer-heading">
        · {{ props.heading }}
      </span>
    </span>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import BusyInlineDot from "../msgpart/tools/shared/BusyInlineDot.vue"
import { useLanguage } from "../runtime/i18n/LanguageContext"

const props = defineProps<{
  /** 是否处于 working 流式中 */
  working: boolean
  /** 当前 turn 内可见 part 数量（>0 时本组件不再显示） */
  visibleCount: number
  /** 可选：从 reasoning 内容提取的小标题 */
  heading?: string
  /** 自定义文案，未提供时使用默认 ui.sessionTurn.status.thinking */
  text?: string
}>()

const lang = useLanguage()

const show = computed(() => props.working && props.visibleCount === 0)
const label = computed(() => props.text ?? lang.t("ui.sessionTurn.reasoning.thinking"))
</script>
