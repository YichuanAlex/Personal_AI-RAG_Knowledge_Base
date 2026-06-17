<template>
  <div
    v-if="hasRenderableReasoning"
    data-component="reasoning-card"
    :data-state="visualState"
    :data-compact="compact ? '' : undefined"
  >
    <!-- 过程区流式中由视口区域标题展示「思考中」，卡片内仅保留 5 行预览 -->
    <button
      v-if="!hideHeaderForCompactProcess"
      type="button"
      data-slot="reasoning-card-header"
      :aria-expanded="isExpanded"
      :aria-label="isExpanded ? collapseLabel : expandLabel"
      @click.stop="toggleExpand"
    >
      <span data-slot="reasoning-card-summary" class="flex items-center gap-2 flex-grow min-w-0">
        <span data-slot="reasoning-card-icon">
          <span v-if="compact && !isFinished" data-slot="process-row-dot" aria-hidden="true" />
          <Icon v-else name="brain" size="small" />
        </span>
        <span
          data-slot="reasoning-card-title"
          :data-shimmer="!isFinished ? '' : undefined"
        >{{ titleText }}</span>
      </span>
      <span data-slot="reasoning-card-arrow" aria-hidden="true"><Icon name="chevron-down" size="small" /></span>
    </button>

    <!-- 折叠态预览：思考进行中显示最新 5 行渐变文本 -->
    <div
      v-if="visualState === 'streaming-collapsed'"
      data-slot="reasoning-card-preview"
      :data-compact="compact ? '' : undefined"
      role="button"
      tabindex="0"
      @click.stop="toggleExpand"
      @keydown.enter.prevent="toggleExpand"
      @keydown.space.prevent="toggleExpand"
    >
      <span
        v-for="(line, i) in previewLines"
        :key="i"
        data-slot="reasoning-preview-line"
        :data-line-index="i"
      >{{ line }}</span>
    </div>

    <!-- 展开态：完整 markdown 推理内容 -->
    <div v-if="showMarkdownBody" data-slot="reasoning-card-content">
      <MarkdownView
        :text="throttledText"
        :cache-key="part.id"
        :message-id="message.id"
        part-type="reasoning"
      />
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, inject, ref, watch } from "vue"
import {
  type AssistantMessage,
  type ReasoningPart,
} from "../shared/sdk/client"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { useThrottledString } from "../shared/hooks/useThrottledString"
import { PartText } from "../msgpart/core/PartText"
import Icon from "../widget/icon/Icon.vue"
import MarkdownView from "../markdown/core/MarkdownView.vue"
import { hasReasoningDurationHint, resolveReasoningDurationSeconds, shouldHideCompactProcessReasoningHeader, shouldRenderCompactProcessReasoningCard, shouldShowCompactProcessReasoningMarkdown } from "./turnProcessReasoning"
import { turnProcessPanelExpandedKey, turnProcessPinScrollKey } from "./turnProcessViewportContext"

/**
 * 统一可折叠卡片：替代 ReasoningCollapsedView + ReasoningPartDisplay 在时间线中的职责
 *
 * 三种视觉状态：
 * - streaming-collapsed ：思考进行中，折叠态展示 5 行渐变预览
 * - expanded            ：展开态，完整 MarkdownView 内容
 * - finished-collapsed  ：思考结束，折叠为一行「已思考 N 秒」
 *
 * 过程区 compact：外层标题负责阶段摘要；流式中卡片内 5 行预览；
 * 结束后过程面板展开时显示可点击的「已思考 N 秒」，点开才看 Markdown。
 */
const props = defineProps<{
  part: ReasoningPart
  message: AssistantMessage
  /** 是否处于活跃流式（working） */
  working: boolean
  /** reasoning 之后是否已有非空 text/tool part 出现 */
  contentAfter: boolean
  /** 本 turn 无 text 最终回复时，将最后一段 reasoning 作为可见交付自动展开 */
  promoteAsSoleReply?: boolean
  /** 过程区内默认折叠，仅展示摘要与预览行 */
  compact?: boolean
}>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)
const pinProcessScroll = inject(turnProcessPinScrollKey, undefined)
const processPanelExpanded = inject(turnProcessPanelExpandedKey, undefined)

/** 当前是否手动展开（可 toggle） */
const userManuallyExpanded = ref(false)

/** 用户是否已交互过（点击过展开/收起） */
const userHasInteracted = ref(false)

/** 推理文本（节流） */
const text = computed(() => (props.part.text ?? "").trim())
const throttledText = useThrottledString(() => text.value, PartText.TEXT_RENDER_THROTTLE_MS)
/** 压缩后 text 可能为空，但 part 仍在 store——过程面板展开后仍显示「已思考 N 秒」行 */
const hasRenderableReasoning = computed(() => {
  if (!props.compact) return true
  return shouldRenderCompactProcessReasoningCard({
    compact: true,
    finished: isFinished.value,
    processPanelExpanded: processPanelExpanded?.value === true,
    hasText: Boolean(text.value),
    hasDurationHint: hasReasoningDurationHint(props.part, props.message),
  })
})

/** 推理是否已结束：后端写入 time.end，或流式已停止，或已有后续内容开始输出 */
const isFinished = computed(() =>
  !!props.part.time?.end || !props.working || props.contentAfter,
)

/** 当前是否展开：过程区 compact 默认折叠；作为唯一正文交付时结束后自动展开 */
const isExpanded = computed(() => {
  if (userHasInteracted.value) return userManuallyExpanded.value
  if (props.compact && !userManuallyExpanded.value) return false
  return (
    userManuallyExpanded.value
    || (props.promoteAsSoleReply === true && isFinished.value)
  )
})

/** 完整 Markdown：仅卡片展开时展示 */
const showMarkdownBody = computed(() =>
  shouldShowCompactProcessReasoningMarkdown({
    compact: props.compact === true,
    cardExpanded: isExpanded.value,
    hasText: Boolean(text.value),
  }),
)

/** 过程区 compact：流式隐藏标题；结束后在展开的过程面板内显示「已思考 N 秒」行 */
const hideHeaderForCompactProcess = computed(() =>
  shouldHideCompactProcessReasoningHeader({
    compact: props.compact === true,
    finished: isFinished.value,
    cardExpanded: isExpanded.value,
    processPanelExpanded: processPanelExpanded?.value === true,
  }),
)

/** 三种视觉状态 */
const visualState = computed(() => {
  if (showMarkdownBody.value) return "expanded"
  if (!isFinished.value) return "streaming-collapsed"
  return "finished-collapsed"
})

/** 标题文案：进行中「思考中」，结束后「已思考 N 秒」 */
const titleText = computed(() => {
  if (!isFinished.value) return t("ui.sessionTurn.status.thinking")
  const seconds = resolveReasoningDurationSeconds(props.part, props.message)
  return t("ui.sessionTurn.reasoning.thoughtFor", { seconds })
})

/** 过程区内：仅在「刚结束」时自动收起，不覆盖用户之后的展开操作 */
watch(
  () => isFinished.value,
  (finished, wasFinished) => {
    if (finished && !wasFinished && props.compact) {
      userManuallyExpanded.value = false
      userHasInteracted.value = false
    }
  },
)

/** 展开/收起 aria 标签 */
const expandLabel = computed(() => t("ui.sessionTurn.reasoning.expand"))
const collapseLabel = computed(() => t("ui.sessionTurn.reasoning.collapse"))

/** 切换展开/收起 */
function toggleExpand() {
  userHasInteracted.value = true
  const willExpand = !userManuallyExpanded.value
  if (props.compact && willExpand) pinProcessScroll?.()
  userManuallyExpanded.value = willExpand
}

const PREVIEW_LINE_COUNT = 5

/** 5 行预览：过程区 compact 只渲染非空行；其余模式保留五行渐变槽位 */
const previewLines = computed(() => {
  const raw = text.value
  if (!raw) {
    return props.compact ? [] : Array.from({ length: PREVIEW_LINE_COUNT }, () => "")
  }
  const lines = raw.split(/\n/).filter((l) => l.trim())
  const lastLines = lines.slice(-PREVIEW_LINE_COUNT)
  if (props.compact) return lastLines
  while (lastLines.length < PREVIEW_LINE_COUNT) lastLines.unshift("")
  return lastLines
})
</script>