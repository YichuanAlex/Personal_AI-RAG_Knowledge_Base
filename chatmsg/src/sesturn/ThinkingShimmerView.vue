<template>
  <!-- 根节点勿加 text-12-regular：其 padding-left:0 在 utilities 层会覆盖 session-turn 的横向对齐 -->
  <div v-if="show" data-component="thinking-shimmer" class="flex items-center gap-2">
    <BusyInlineDot variant="thinking" />
    <span data-slot="thinking-shimmer-text">{{ label }}</span>
    <span
      v-if="props.heading"
      data-slot="thinking-shimmer-heading"
    >
      · {{ props.heading }}
    </span>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import BusyInlineDot from "../msgpart/tools/shared/BusyInlineDot.vue"
import { useLanguage } from "../runtime/i18n/LanguageContext"

/**
 * 路线 1 的 ThinkingShimmer 占位
 *
 * 仅在以下场景显示：
 * - working 中
 * - 当前 turn 还没有任何「可见 part」（reasoning 被隐藏或尚未到达 / tool/text 都还没出）
 *
 * 用于在 reasoningDisplay='hidden' 模式下提供「正在工作」的兜底反馈。
 */
const props = defineProps<{
  /** 是否处于 working 流式中 */
  working: boolean
  /** 当前 turn 内可见 part 数量（>0 时本组件不再显示） */
  visibleCount: number
  /** 可选：从 reasoning 内容提取的小标题（reasoningDisplay='hidden' 时辅助展示当前在思考什么） */
  heading?: string
  /** 自定义文案，未提供时使用默认 ui.sessionTurn.status.thinking */
  text?: string
}>()

const lang = useLanguage()

const show = computed(() => props.working && props.visibleCount === 0)
const label = computed(() => props.text ?? lang.t("ui.sessionTurn.status.thinking"))
</script>
