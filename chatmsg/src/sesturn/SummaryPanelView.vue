<template>
  <!-- 路线 1 后：本组件不再展示「回复」标题 + markdown 汇总；
       由 AssistantTimelineView 内部最后一段 text 直接以扁平卡片呈现「最终回复」。
       这里只承担：变更文件 accordion + 全局操作栏（复制/导出/分享/SQL/反馈）。 -->
  <div v-if="hasDiffs && showDiffs" data-slot="session-turn-summary-section">
    <DiffsAccordionView
      :message-diffs="messageDiffs"
      :store="store"
      :diff-component="diffComponent"
    />
    <button
      v-if="messageDiffs.length > store.diffLimit"
      data-slot="session-turn-accordion-more"
      type="button"
      class="text-xs text-zinc-600 underline"
      @click="showMoreDiffs"
    >
      {{ i18n.t("ui.sessionTurn.diff.showMore", { count: messageDiffs.length - store.diffLimit }) }}
    </button>
  </div>
  <div v-if="variant === 'chat' && !working && showTurnActions" class="mt-2">
    <ChatActionsView
      :messageID="messageID"
      :copied="copied"
      :feedback="feedback"
      :setFeedback="setFeedback"
      :handleCopy="handleCopy"
      :onSaveLocal="onSaveLocal"
      :onExportDocx="onExportDocx"
      :onExportPdf="onExportPdf"
      :onShare="onShare"
      :onExtractSql="onExtractSql"
      :onThumbsUp="onThumbsUp"
      :onThumbsDown="onThumbsDown"
    />
  </div>
</template>

<script setup lang="ts">
import type { FileDiff } from "../shared/sdk"
import type { I18nLike } from "../shared/types/i18n"
import ChatActionsView from "./ChatActionsView.vue"
import DiffsAccordionView from "./DiffsAccordionView.vue"
import { DIFF_BATCH } from "./EffectsModel"
import type { TurnTypes } from "./TurnTypes"
import type { Ref } from "vue"

/**
 * 路线 1 重构后的「Turn 底部容器」
 *
 * 改造前：包含 response 标题 + 全文 Markdown + diffs accordion + ChatActions——属于「回复汇总区」。
 * 改造后：仅保留 diffs 与 ChatActions，「最终回复」由 AssistantTimelineView 内嵌渲染。
 *
 * 字段保留语义：
 * - displayResponse：仅作为 working=false 时是否显示底部 actions 行的判定（无文案则隐藏）
 * - hasDiffs：决定 diffs accordion 显隐
 */
const props = defineProps<{
  i18n: I18nLike
  working: boolean
  /** 仅做"是否有最终回复"的判定（决定底部按钮显隐） */
  displayResponse: string
  hasDiffs: boolean
  /** 当外部分享页通过 props.responseText 提供整段时为 true（不影响时间线渲染） */
  responseTextDefined: boolean
  messageID: string
  responsePartId: string | undefined
  messageDiffs: FileDiff[]
  store: TurnTypes.LocalStore
  diffComponent: object
  variant: "default" | "chat" | undefined
  copied: Ref<boolean>
  feedback: Ref<"up" | "down" | null>
  setFeedback: (v: "up" | "down" | null) => void
  handleCopy: () => void
  onSaveLocal?: (messageID: string) => void
  onExportDocx?: (messageID: string) => void
  onExportPdf?: (messageID: string) => void
  onShare?: (messageID: string) => void
  onExtractSql?: (messageID: string) => void
  onThumbsUp?: (messageID: string) => void
  onThumbsDown?: (messageID: string) => void
  /** 是否显示每轮对话底部的操作按钮，默认 false */
  showTurnActions?: boolean
  /** 是否显示文件变更 accordion，默认 false */
  showDiffs?: boolean
}>()

function showMoreDiffs() {
  const total = props.messageDiffs.length
  props.store.diffLimit = Math.min(total, props.store.diffLimit + DIFF_BATCH)
}
</script>
