<template>
  <div
    v-if="throttledText"
    data-component="reasoning-card"
    :data-state="visualState"
  >
    <!-- 标题栏：始终可见 -->
    <button
      type="button"
      data-slot="reasoning-card-header"
      :aria-expanded="isExpanded"
      :aria-label="isExpanded ? collapseLabel : expandLabel"
      @click.stop="toggleExpand"
    >
      <span data-slot="reasoning-card-summary" class="flex items-center gap-2 flex-grow min-w-0">
        <span data-slot="reasoning-card-icon"><Icon name="brain" size="small" /></span>
        <span
          data-slot="reasoning-card-title"
          :data-shimmer="!isFinished ? '' : undefined"
        >{{ titleText }}</span>
      </span>
      <span data-slot="reasoning-card-arrow" aria-hidden="true"><Icon name="chevron-down" size="small" /></span>
    </button>

    <!-- 折叠态预览：思考进行中时显示最新 3 行渐变文本 -->
    <div
      v-if="visualState === 'streaming-collapsed'"
      data-slot="reasoning-card-preview"
    >
      <span
        v-for="(line, i) in previewLines"
        :key="i"
        data-slot="reasoning-preview-line"
        :data-line-index="i"
      >{{ line }}</span>
    </div>

    <!-- 展开态：完整 markdown 推理内容 -->
    <div v-if="isExpanded" data-slot="reasoning-card-content">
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
import { computed, ref } from "vue"
import {
  type AssistantMessage,
  type ReasoningPart,
} from "../shared/sdk/client"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { useThrottledString } from "../shared/hooks/useThrottledString"
import { PartText } from "../msgpart/core/PartText"
import Icon from "../widget/icon/Icon.vue"
import MarkdownView from "../markdown/core/MarkdownView.vue"
import { PartUtils } from "./PartUtils"
import type { ReasoningDisplay } from "./ViewProps"

/**
 * 统一可折叠卡片：替代 ReasoningCollapsedView + ReasoningPartDisplay 在时间线中的职责
 *
 * 三种视觉状态：
 * - streaming-collapsed ：思考进行中，折叠态展示 3 行渐变预览
 * - expanded            ：展开态，完整 MarkdownView 内容
 * - finished-collapsed  ：思考结束，折叠为一行「已思考 N 秒」
 *
 * 用户交互保护：思考结束后卡片不自动折叠——只要用户未手动点击收起，
 * userManuallyExpanded 就保持 true，卡片自然保持展开。
 */
const props = defineProps<{
  part: ReasoningPart
  message: AssistantMessage
  reasoningDisplay: ReasoningDisplay
  /** 是否处于活跃流式（working） */
  working: boolean
  /** reasoning 之后是否已有非空 text/tool part 出现 */
  contentAfter: boolean
  /** 本 turn 无 text 最终回复时，将最后一段 reasoning 作为可见交付自动展开 */
  promoteAsSoleReply?: boolean
}>()

const lang = useLanguage()
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)

/** 当前是否手动展开（可 toggle） */
const userManuallyExpanded = ref(false)

/** 用户是否已交互过（点击过展开/收起） */
const userHasInteracted = ref(false)

/** 推理文本（节流） */
const text = computed(() => (props.part.text ?? "").trim())
const throttledText = useThrottledString(() => text.value, PartText.TEXT_RENDER_THROTTLE_MS)

/** 推理是否已结束：后端写入 time.end，或流式已停止，或已有后续内容开始输出 */
const isFinished = computed(() =>
  !!props.part.time?.end || !props.working || props.contentAfter,
)

/** 当前是否展开：用户交互后由 userManuallyExpanded 决定；未交互时由配置与 promoteAsSoleReply 决定。
 *  auto-collapse 模式下不因 promoteAsSoleReply 自动展开，尊重用户折叠偏好 */
const isExpanded = computed(() =>
  userHasInteracted.value
    ? userManuallyExpanded.value
    : userManuallyExpanded.value
      || props.reasoningDisplay === "always"
      || (props.promoteAsSoleReply === true && isFinished.value && props.reasoningDisplay !== "auto-collapse"),
)

/** 三种视觉状态 */
const visualState = computed(() => {
  if (isExpanded.value) return "expanded"
  if (!isFinished.value) return "streaming-collapsed"
  return "finished-collapsed"
})

/** 标题文案 */
const titleText = computed(() => {
  if (!isFinished.value) return t("ui.sessionTurn.reasoning.thinking")
  const seconds = PartUtils.reasoningDurationSeconds(props.part)
  return t("ui.sessionTurn.reasoning.thoughtFor", { seconds })
})

/** 展开/收起 aria 标签 */
const expandLabel = computed(() => t("ui.sessionTurn.reasoning.expand"))
const collapseLabel = computed(() => t("ui.sessionTurn.reasoning.collapse"))

/** 切换展开/收起 */
function toggleExpand() {
  userHasInteracted.value = true
  userManuallyExpanded.value = !userManuallyExpanded.value
}

/** 3 行预览：取最新 3 行非空文本 */
const previewLines = computed(() => {
  const raw = text.value
  if (!raw) return ["", "", ""]
  const lines = raw.split(/\n/).filter((l) => l.trim())
  const last3 = lines.slice(-3)
  while (last3.length < 3) last3.unshift("")
  return last3
})
</script>