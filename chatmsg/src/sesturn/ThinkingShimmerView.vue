<template>
  <!-- 与 ReasoningCardView 流式标题行共用 icon 槽与排版，避免占位阶段圆点/扫光不一致 -->
  <div
    v-if="show"
    data-component="thinking-shimmer"
    :data-awaiting-prompt="awaitingPrompt ? '' : undefined"
    role="status"
  >
    <span data-slot="reasoning-card-summary" class="flex min-w-0 flex-grow items-center gap-2">
      <span v-if="awaitingPrompt" data-slot="reasoning-card-icon">
        <span class="thinking-awaiting-spinner" data-slot="thinking-awaiting-spinner" aria-hidden="true" />
      </span>
      <span v-else data-slot="reasoning-card-icon">
        <BusyInlineDot variant="thinking" />
      </span>
      <span data-slot="thinking-shimmer-text">{{ label }}</span>
      <span v-if="props.heading && !awaitingPrompt" data-slot="thinking-shimmer-heading">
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
  /** 自定义文案，未提供时使用默认 ui.sessionTurn.reasoning.thinking */
  text?: string
  /** 首帧前：转圈 +「处理中」 */
  awaitingPrompt?: boolean
}>()

const lang = useLanguage()

const awaitingPrompt = computed(() => props.awaitingPrompt === true)

const show = computed(() => {
  if (!props.working) return false
  // 模型等待占位：每轮 LLM 调用都要显示，不受已有 reasoning/工具 条数影响
  if (awaitingPrompt.value) return true
  return props.visibleCount === 0
})

const label = computed(() => {
  if (awaitingPrompt.value) {
    return lang.t("ui.sessionTurn.process.phase.processing")
  }
  return props.text ?? lang.t("ui.sessionTurn.reasoning.thinking")
})
</script>

<style scoped>
.thinking-awaiting-spinner {
  display: block;
  width: 14px;
  height: 14px;
  margin-left: 5px;
  border: 1.5px solid rgba(161, 161, 170, 0.35);
  border-top-color: rgba(113, 113, 122, 0.95);
  border-radius: 9999px;
  animation: thinking-awaiting-spin 0.9s linear infinite;
  flex-shrink: 0;
}

@keyframes thinking-awaiting-spin {
  from {
    transform: rotate(0deg);
  }
  to {
    transform: rotate(360deg);
  }
}

@media (prefers-reduced-motion: reduce) {
  .thinking-awaiting-spinner {
    animation: none;
    opacity: 0.75;
  }
}
</style>
