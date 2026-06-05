<template>
  <div
    data-component="session-turn"
    data-variant="chat"
    :data-synthetic-user-turn="msg.isSyntheticUserMessage.value ? '' : undefined"
    :data-no-transition-text="msg.isSyntheticUserMessage.value && !todoTransitionText ? '' : undefined"
    :class="props.classes?.root"
    :ref="(el) => fx.setRootRef(el as HTMLDivElement | undefined)"
  >
    <div
      :ref="(el) => fx.autoScroll.scrollRef(el as HTMLDivElement | undefined)"
      @scroll="fx.autoScroll.handleScroll"
      data-slot="session-turn-content"
      :class="props.classes?.content"
    >
      <div @click="fx.autoScroll.handleInteraction">
        <template v-if="msg.message.value">
          <div
            :ref="(el) => fx.autoScroll.contentRef(el as HTMLDivElement | undefined)"
            :data-message="msg.message.value.id"
            :data-synthetic-user-turn="msg.isSyntheticUserMessage.value ? '' : undefined"
            data-slot="session-turn-message-container"
            :class="props.classes?.container"
          >
            <template v-if="pending.isShellMode.value">
              <PartRendererView :part="pending.shellModePart.value!" :message="msg.message.value" :default-open="false" />
            </template>
            <template v-else>
              <MessageColumnView
                :user-message="msg.message.value"
                :attachment-parts="msg.attachmentParts.value"
                :sticky-parts="msg.stickyParts.value"
                :synthetic-user-turn="msg.isSyntheticUserMessage.value"
                variant="chat"
                :user-avatar="props.userAvatar"
                :user-name="props.userName"
                :bot-avatar="props.botAvatar"
                :bot-name="props.botName"
                :working="work.working.value"
                :has-steps="msg.hasSteps.value"
                :i18n="i18n"
                :set-sticky-ref="fx.setStickyRef"
                :todo-transition-text="todoTransitionText"
                :todo-transition-active="todoTransitionActive"
              />
              <AssistantTimelineView
                :assistant-messages="msg.assistantMessages.value"
                :final-text-part-i-d="work.responsePartId.value"
                :reasoning-display="reasoningDisplay"
                :working="work.working.value"
                :error="msg.error.value"
                :error-display-message="msg.errorDisplayMessage.value"
              />
              <ThinkingShimmerView
                :working="work.working.value"
                :visible-count="visibleCount"
                :heading="reasoningHeading"
              />
              <div class="sr-only" aria-live="polite">
                {{ !work.working.value && work.displayResponse.value ? work.displayResponse.value : "" }}
              </div>
              <SummaryPanelView
                :i18n="i18n"
                :working="work.working.value"
                :display-response="work.displayResponse.value"
                :has-diffs="work.hasDiffs.value"
                :response-text-defined="props.responseText !== undefined"
                :message-i-d="props.messageID"
                :response-part-id="work.responsePartId.value"
                :message-diffs="work.messageDiffs.value"
                :store="fx.store"
                :diff-component="diffComponent"
                :variant="props.variant"
                :copied="fx.copied"
                :feedback="fx.feedback"
                :set-feedback="fx.setFeedback"
                :handle-copy="fx.handleCopy"
                :on-save-local="props.onSaveLocal"
                :on-export-docx="props.onExportDocx"
                :on-export-pdf="props.onExportPdf"
                :on-share="props.onShare"
                :on-extract-sql="props.onExtractSql"
                :on-thumbs-up="props.onThumbsUp"
                :on-thumbs-down="props.onThumbsDown"
                :show-turn-actions="props.showTurnActions"
                :show-diffs="props.showDiffs"
              />
            </template>
          </div>
        </template>
        <slot />
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from "vue"
import type { FileDiff } from "../shared/sdk"
import { SessionDataContext } from "../session/SessionDataContext"
import { GlobalSyncContext } from "../runtime/sync/GlobalSyncContext"
import { useLanguage, languageToI18n } from "../runtime/i18n/LanguageContext"
import { timelineUxFromConfig } from "../session/TimelineUxConfig"
import {
  shouldShowTodosToolInTimeline,
  getSessionTodosForUi,
  executionStepSummary,
  truncateTodoContent,
  shouldHideTodoTransitionLine,
  isTodoTransitionProgressActive,
} from "../session/sessionTodoUiState"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import AssistantTimelineView from "./AssistantTimelineView.vue"
import { EffectsModel } from "./EffectsModel"
import MessageColumnView from "./MessageColumnView.vue"
import { MessageModel } from "./MessageModel"
import { PartUtils } from "./PartUtils"
import { PendingModel } from "./PendingModel"
import SummaryPanelView from "./SummaryPanelView.vue"
import ThinkingShimmerView from "./ThinkingShimmerView.vue"
import { WorkingModel } from "./WorkingModel"
import type { ViewProps } from "./ViewProps"

const props = defineProps<ViewProps>()

const data = SessionDataContext.use()
const sync = GlobalSyncContext.use()
const i18n = languageToI18n(useLanguage())
const diffComponent = {} // DiffComponent.use() — TODO: 需实现 DiffComponent provide

const emptyDiffs: FileDiff[] = []

/**
 * reasoning 显示模式：从后端配置 `ui.timeline.reasoning_display` 推导
 * （hidden | auto-collapse | always）。父组件不再透传。
 */
const reasoningDisplay = computed(() => timelineUxFromConfig(sync.data.config).reasoning_display)

const msg = MessageModel.create({ props, data, i18n })
const pending = PendingModel.create({
  props,
  data,
  assistantMessages: msg.assistantMessages,
  parts: msg.parts,
  emptyParts: msg.emptyParts,
})
const work = WorkingModel.create({
  props,
  data,
  i18n,
  message: msg.message,
  assistantMessages: msg.assistantMessages,
  isLastUserMessage: msg.isLastUserMessage,
  lastTextPart: msg.lastTextPart,
  lastTextPartText: msg.lastTextPartText,
  emptyMessages: msg.emptyMessages,
  emptyParts: msg.emptyParts,
  emptyDiffs,
})
const fx = EffectsModel.create({
  props,
  i18n,
  message: msg.message,
  lastAssistantMessage: msg.lastAssistantMessage,
  working: work.working,
  retry: work.retry,
  rawStatus: work.rawStatus,
  permissionCount: pending.permissionCount,
  displayResponse: work.displayResponse,
})

/**
 * 当前 turn 中可见 part 数量与最近一段 reasoning 的小标题
 *
 * - visibleCount=0 时显示 ThinkingShimmer 占位，避免「空白等待」体验
 * - reasoningHeading 在 reasoningDisplay='hidden' 时给 shimmer 提供"在思考什么"的辅助文案
 */
const timelineDerived = computed(() => {
  let visible = 0
  let heading: string | undefined
  const display = reasoningDisplay.value
  for (const m of msg.assistantMessages.value) {
    const parts = data.store.part[m.id] ?? msg.emptyParts
    for (const p of parts) {
      if (!PartUtils.isVisibleAssistantPart(p, display)) continue
      if (p?.type === "tool" && p.tool === "todo_add") {
        if (!shouldShowTodosToolInTimeline(data.store, props.sessionID, m.id, p.id, p)) continue
      }
      visible++
      if (p?.type === "reasoning" && (p as { text?: string }).text) {
        const h = PartUtils.extractReasoningHeading((p as { text?: string }).text)
        if (h) heading = h
      }
    }
  }
  return { visible, heading }
})
const visibleCount = computed(() => timelineDerived.value.visible)
const reasoningHeading = computed(() => timelineDerived.value.heading)

const latestSyntheticUserMessageId = computed(() => {
  const sid = props.sessionID
  if (!sid) return undefined
  const messages = data.store.message?.[sid] ?? []
  for (let i = messages.length - 1; i >= 0; i--) {
    const m = messages[i] as { id?: string; role?: string }
    if (m.role !== "user" || !m.id) continue
    const parts = data.store.part?.[m.id] ?? []
    const hasSyntheticText = parts.some(
      (p: unknown) =>
        (p as { type?: string; synthetic?: boolean })?.type === "text" &&
        (p as { synthetic?: boolean }).synthetic === true,
    )
    if (hasSyntheticText) return m.id
  }
  return undefined
})

const isLatestSyntheticUserTurn = computed(
  () => msg.message.value?.id != null && msg.message.value.id === latestSyntheticUserMessageId.value,
)

/** 待办执行过渡语：synthetic turn 且含待办编号内容时持久显示执行启动标识 */
const todoTransitionText = computed(() => {
  if (!msg.isSyntheticUserMessage.value) return undefined
  if (!isLatestSyntheticUserTurn.value) return undefined
  const sid = props.sessionID
  if (!sid) return undefined
  if (shouldHideTodoTransitionLine(data.store, sid)) return undefined

  const isExecuting = isTodoTransitionProgressActive(data.store, sid)

  if (isExecuting) {
    for (let mi = msg.assistantMessages.value.length - 1; mi >= 0; mi--) {
      const m = msg.assistantMessages.value[mi]
      const parts = data.store.part[m.id] ?? msg.emptyParts
      for (let pi = parts.length - 1; pi >= 0; pi--) {
        const p = parts[pi]
        if (p?.type !== "tool") continue
        const tool = (p as { tool?: string }).tool
        const status = (p as { state?: { status?: string } }).state?.status
        if (tool === "write" && (status === "pending" || status === "running")) {
          const input = (p as { state?: { input?: { path?: string; filePath?: string } } }).state?.input
          const path = input?.path ?? input?.filePath ?? ""
          const name = path.split(/[/\\]/).pop()
          return name ? `正在写入 ${name}…` : "正在写入报告文件…"
        }
        if ((tool === "edit" || tool === "multiedit") && (status === "pending" || status === "running")) {
          return "正在编辑报告文件…"
        }
      }
    }

    const liveTodos = sid ? getSessionTodosForUi(data.store, sid) : []
    if (liveTodos.length) {
      const { currentStep, total, active, hasInProgress, inProgressCount, completed, allDone } = executionStepSummary(liveTodos)
      if (allDone || completed >= total) return "正在生成最终报告…"

      let phase = "准备中"
      outer: for (let mi = msg.assistantMessages.value.length - 1; mi >= 0; mi--) {
        const m = msg.assistantMessages.value[mi]
        const parts = data.store.part[m.id] ?? msg.emptyParts
        for (let pi = parts.length - 1; pi >= 0; pi--) {
          const p = parts[pi]
          if (p?.type === "tool") {
            const tool = (p as { tool?: string }).tool
            const st = (p as { state?: { status?: string } }).state?.status
            if (tool === "todo_add" && (st === "pending" || st === "running")) {
              phase = "更新进度"
              break outer
            }
          }
          if (p?.type === "text") {
            const txt = ((p as { text?: string }).text ?? "").trim()
            if (txt.length > 20) {
              phase = "撰写中"
              break outer
            }
          }
          if (p?.type === "reasoning") {
            const r = p as { text?: string; time?: { end?: number } }
            if (r.text?.trim() && !r.time?.end) {
              phase = "思考中"
              break outer
            }
          }
        }
      }

      const title = active ? truncateTodoContent(active.content, 32) : ""
      if (inProgressCount > 1) {
        return title
          ? `执行中同步 ${completed + 1}/${total}：${title}（${phase}）`
          : `执行中同步 ${completed + 1}/${total}（${phase}）`
      }
      if (!hasInProgress) {
        return title ? `启动执行：${title}（${phase}）` : `启动执行（${phase}）`
      }
      return title
        ? `正在执行 ${currentStep}/${total}：${title}（${phase}）`
        : `正在执行 ${currentStep}/${total}（${phase}）`
    }
  }

  const textParts = msg.parts.value.filter((p: any) => p?.type === "text")
  for (const part of textParts) {
    const text = (part as { text?: string }).text ?? ""
    const lines = text.split("\n").filter((l: string) => /^\d+[\.\、]/.test(l.trim()))
    if (lines.length > 0) {
      if (isExecuting) return `开始执行 ${lines.length} 条待办…`
      return `执行 ${lines.length} 条待办…`
    }
  }
  if (isExecuting) return "开始执行待办…"
  return undefined
})

const todoTransitionActive = computed(() => {
  const sid = props.sessionID
  return sid ? isTodoTransitionProgressActive(data.store, sid) : false
})
</script>
