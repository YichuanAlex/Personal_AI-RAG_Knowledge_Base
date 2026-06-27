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
                :speaker-agent="turnSpeakerAgent"
                :working="work.working.value"
                :has-steps="msg.hasSteps.value"
                :i18n="i18n"
                :set-sticky-ref="fx.setStickyRef"
                :todo-transition-text="todoTransitionText"
                :todo-transition-active="todoTransitionActive"
                :todo-transition-completed="todoTransitionCompleted"
                :todo-orchestration-synthetic="isTodoOrchestrationSynthetic"
              />
              <AssistantTimelineView
                :key="props.reasoningDisplay ?? 'viewport'"
                :user-message-i-d="props.messageID"
                :assistant-messages="msg.assistantMessages.value"
                :final-text-part-i-d="work.responsePartId.value"
                :reasoning-display="props.reasoningDisplay ?? 'viewport'"
                :working="work.working.value"
                :user-message-created="msg.message.value.time.created"
                :error="msg.error.value"
                :error-display-message="msg.errorDisplayMessage.value"
                :thinking-heading="reasoningHeading"
              >
                <template v-if="props.showTurnActions !== false" #turn-actions>
                  <ChatActionsView
                    :messageID="props.messageID"
                    :copied="fx.copied"
                    :handleCopy="fx.handleCopy"
                    :onSaveLocal="props.onSaveLocal"
                    :onExportDocx="props.onExportDocx"
                    :onExportPdf="props.onExportPdf"
                    :onShare="props.onShare"
                    :onExtractSql="props.onExtractSql"
                  />
                </template>
              </AssistantTimelineView>
              <div class="sr-only" aria-live="polite">
                {{ !work.working.value && work.displayResponse.value ? work.displayResponse.value : "" }}
              </div>
              <SummaryPanelView
                :i18n="i18n"
                :has-diffs="work.hasDiffs.value"
                :message-diffs="work.messageDiffs.value"
                :store="fx.store"
                :diff-component="diffComponent"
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
import { computed, provide } from "vue"
import type { FileDiff } from "../shared/sdk"
import { SessionDataContext } from "../session/SessionDataContext"
import { useLanguage, languageToI18n } from "../runtime/i18n/LanguageContext"
import { DiffComponentKey, DiffChangesKey } from "../widget/context/render-keys"
import PierreDiff from "../widget/diff/PierreDiff.vue"
import PierreDiffChanges from "../widget/diff/PierreDiffChanges.vue"
import {
  shouldShowTodosToolInTimeline,
  getSessionTodosForUi,
  executionStepSummary,
  truncateTodoContent,
  shouldHideTodoTransitionLine,
  isTodoTransitionProgressActive,
  parseSyntheticExecutionPrompt,
  formatCompletedTodoTransitionLabel,
  isTodoFinalReportPhase,
  isCompletedTodoTransitionText,
  isTodoOrchestrationSyntheticText,
} from "../session/sessionTodoUiState"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import AssistantTimelineView from "./AssistantTimelineView.vue"
import { EffectsModel } from "./EffectsModel"
import MessageColumnView from "./MessageColumnView.vue"
import { MessageModel } from "./MessageModel"
import { PartUtils } from "./PartUtils"
import { PendingModel } from "./PendingModel"
import ChatActionsView from "./ChatActionsView.vue"
import SummaryPanelView from "./SummaryPanelView.vue"
import { WorkingModel } from "./WorkingModel"
import type { ViewProps } from "./ViewProps"

const props = defineProps<ViewProps>()

const data = SessionDataContext.use()
const i18n = languageToI18n(useLanguage())
const diffComponent = {} // DiffComponent.use() — 已通过 provide(DiffComponentKey) 注入 PierreDiff

// 注入 @pierre/diffs 包装的 diff 组件，供 EditToolPart / DiffsAccordionView / ApplyPatchToolPart 渲染红绿 diff
provide(DiffComponentKey, PierreDiff)
provide(DiffChangesKey, PierreDiffChanges)

const emptyDiffs: FileDiff[] = []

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
 * - reasoningHeading 给 shimmer 提供「在思考什么」的辅助文案
 */
const timelineDerived = computed(() => {
  let visible = 0
  let heading: string | undefined
  for (const m of msg.assistantMessages.value) {
    const parts = data.store.part[m.id] ?? msg.emptyParts
    for (const p of parts) {
      if (!PartUtils.isVisibleAssistantPart(p, parts)) continue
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
const reasoningHeading = computed(() => timelineDerived.value.heading)

const turnSpeakerAgent = computed(() => {
  const userAgent = (msg.message.value as { agent?: string } | undefined)?.agent
  if (userAgent) return userAgent
  for (const am of msg.assistantMessages.value) {
    const agent = (am as { agent?: string }).agent
    if (agent) return agent
  }
  return undefined
})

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

const syntheticUserText = computed(() =>
  msg.parts.value
    .filter((p) => p?.type === "text")
    .map((p) => (p as { text?: string }).text ?? "")
    .join("\n"),
)

const parsedSyntheticExecution = computed(() => parseSyntheticExecutionPrompt(syntheticUserText.value))

const isTodoOrchestrationSynthetic = computed(
  () => msg.isSyntheticUserMessage.value && isTodoOrchestrationSyntheticText(syntheticUserText.value),
)

function resolveHistoricalTodoTransitionText(): string | undefined {
  const parsed = parsedSyntheticExecution.value
  if (parsed) return formatCompletedTodoTransitionLabel(parsed)

  const textParts = msg.parts.value.filter((p: any) => p?.type === "text")
  for (const part of textParts) {
    const text = (part as { text?: string }).text ?? ""
    const stepMatch = text.match(/第\s*(\d+)\s*\/\s*(\d+)\s*条待办/)
    if (stepMatch) {
      return `已执行第 ${stepMatch[1]}/${stepMatch[2]} 条待办`
    }
  }
  return undefined
}

/** 待办执行过渡语：仅待办编排 synthetic turn 展示；历史轮冻结为「已执行 x/y」 */
const todoTransitionText = computed(() => {
  if (!isTodoOrchestrationSynthetic.value) return undefined
  const sid = props.sessionID
  if (!sid) return undefined

  const isLatest = isLatestSyntheticUserTurn.value

  if (!isLatest) {
    return resolveHistoricalTodoTransitionText()
  }

  const parsed = parsedSyntheticExecution.value
  const isExecuting = isTodoTransitionProgressActive(data.store, sid)
  const inFinalReport = isTodoFinalReportPhase(data.store, sid)

  // 批量结束隐藏 live 行时，最后一步仍保留「已执行」冻结标识
  if (shouldHideTodoTransitionLine(data.store, sid)) {
    return parsed ? formatCompletedTodoTransitionLabel(parsed) : resolveHistoricalTodoTransitionText()
  }

  // 最新轮（含最后一步）：本 turn 已结束则冻结，避免只剩「推理过程」无执行标识
  if (parsed && !work.working.value && !(inFinalReport && isExecuting)) {
    return formatCompletedTodoTransitionLabel(parsed)
  }

  const liveTodos = sid ? getSessionTodosForUi(data.store, sid) : []
  const formatFromLiveTodos = (): string | undefined => {
    if (!liveTodos.length) return undefined
    const { currentStep, total, active, hasInProgress, inProgressCount, completed, allDone } =
      executionStepSummary(liveTodos)
    if (allDone || completed >= total) return "正在生成最终报告…"
    const title = active ? truncateTodoContent(active.content, 32) : ""
    if (inProgressCount > 1) {
      return title
        ? `执行中同步 ${completed + 1}/${total}：${title}`
        : `执行中同步 ${completed + 1}/${total}`
    }
    if (hasInProgress) {
      return title
        ? `正在执行 ${currentStep}/${total}：${title}`
        : `正在执行 ${currentStep}/${total}`
    }
    if (completed > 0 && completed < total) {
      return `已完成 ${completed}/${total}，等待继续下一条…`
    }
    return title ? `准备执行：${title}` : undefined
  }

  if (isExecuting) {
    for (let mi = msg.assistantMessages.value.length - 1; mi >= 0; mi--) {
      const m = msg.assistantMessages.value[mi]
      const parts = data.store.part[m.id] ?? msg.emptyParts
      for (let pi = parts.length - 1; pi >= 0; pi--) {
        const p = parts[pi]
        if (p?.type !== "tool") continue
        const tool = (p as { tool?: string }).tool
        const status = (p as { state?: { status?: string } }).state?.status
        if (
          (tool === "write" || tool === "write_begin" || tool === "write_content") &&
          (status === "pending" || status === "running")
        ) {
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

    const liveFromExecuting = formatFromLiveTodos()
    if (liveFromExecuting) {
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
      return `${liveFromExecuting}（${phase}）`
    }
  }

  const liveIdle = formatFromLiveTodos()
  if (liveIdle) return liveIdle

  const textParts = msg.parts.value.filter((p: any) => p?.type === "text")
  for (const part of textParts) {
    const text = (part as { text?: string }).text ?? ""
    const stepMatch = text.match(/第\s*(\d+)\s*\/\s*(\d+)\s*条待办/)
    if (stepMatch) {
      const step = stepMatch[1]
      const total = stepMatch[2]
      if (isExecuting) return `开始执行第 ${step}/${total} 条待办…`
      return `执行第 ${step}/${total} 条待办…`
    }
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
  if (!isLatestSyntheticUserTurn.value) return false
  if (todoTransitionCompleted.value) return false
  const sid = props.sessionID
  return sid ? isTodoTransitionProgressActive(data.store, sid) : false
})

const todoTransitionCompleted = computed(() => {
  if (!msg.isSyntheticUserMessage.value || !todoTransitionText.value) return false
  return isCompletedTodoTransitionText(todoTransitionText.value)
})
</script>
