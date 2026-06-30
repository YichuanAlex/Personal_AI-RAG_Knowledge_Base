<template>
  <div
    data-slot="session-turn-timeline"
    :data-viewport-timeline="isViewportMode ? '' : undefined"
    :aria-hidden="working"
  >
    <!-- viewport：过程视口 + 独立正文区 -->
    <template v-if="isViewportMode">
      <template v-for="(seg, segIdx) in viewportTimelineSegments" :key="seg.key">
        <div
          v-if="shouldRenderViewportSegment(seg, segIdx)"
          data-slot="session-turn-viewport-segment"
          :data-segment-kind="seg.kind"
        >
        <TurnProcessViewport
          v-if="seg.kind === 'process' && showProcessSegmentViewport(seg, segIdx)"
          :working="processSegmentViewportWorking(seg, segIdx)"
          :session-working="props.working"
          :global-working="processSegmentGlobalWorking(segIdx)"
          :interaction-deliverables-below="processSegmentHasInteractionBelow(seg, segIdx)"
          :process-settled="processSegmentSettled(seg, segIdx)"
          :seed-part-errors="processSegmentPartErrorSeed(seg)"
          :has-content="segmentProcessHasViewportBody(seg)"
          :flat-items="segmentViewportFlatItems(seg)"
          :assistant-messages="assistantMessages"
          :user-message-created="resolvedUserMessageCreated"
          :header-phase="processSegmentHeaderState(seg, segIdx).phase"
          :header-subtitle="processSegmentHeaderState(seg, segIdx).subtitle"
          :pinned-collapsed-summary="turnProcessSnapshot?.summaryLine"
          :header-dot-active="processSegmentHeaderState(seg, segIdx).headerDotActive"
          :show-header-subtitle-shimmer="processSegmentHeaderState(seg, segIdx).showSubtitleShimmer"
          :compact-phase="sessionCompactPhase"
          :all-parts-by-message="data.store.part"
          :has-final-response="hasFinalResponse"
        >
          <template
            v-for="(entry, idx) in segmentProcessDisplayEntries(seg)"
            :key="entry.key"
          >
            <TimelineEntryRenderer
              :entry="entry.group"
              :working="isActiveProcessSegment(segIdx)"
              :latest-assistant-message-i-d="latestAssistantMessageID"
              :tool-default-open="entry.group.kind === 'part' ? toolDefaultOpenFor(entry.group.part) : undefined"
              :tool-group-busy="isSegmentTimelineGroupBusy(seg, segIdx, entry.group)"
              :process-part-busy="isSegmentProcessPartBusy(seg, segIdx, entry.group)"
              :tool-group-default-expanded="shouldExpandProcessToolGroup(entry.group, idx)"
              :compact-reasoning="true"
              :process-viewport="true"
            />
          </template>
        </TurnProcessViewport>

        <div
          v-else-if="seg.kind === 'todos'"
          data-slot="session-turn-todos"
        >
          <TimelineEntryRenderer
            :entry="seg.group"
            :working="working"
            :latest-assistant-message-i-d="latestAssistantMessageID"
            :tool-default-open="true"
            :compact-reasoning="false"
            :process-viewport="false"
          />
        </div>

        <div
          v-else-if="seg.kind === 'deliverable'"
          data-slot="session-turn-deliverables"
        >
          <TimelineEntryRenderer
            :entry="seg.group"
            :working="working"
            :latest-assistant-message-i-d="latestAssistantMessageID"
            :tool-default-open="true"
            :compact-reasoning="false"
            :process-viewport="false"
          />
        </div>

        <div
          v-else-if="seg.kind === 'action'"
          data-slot="session-turn-interaction"
        >
          <TimelineEntryRenderer
            :entry="seg.group"
            :working="working"
            :latest-assistant-message-i-d="latestAssistantMessageID"
            :tool-default-open="true"
            :compact-reasoning="false"
            :process-viewport="false"
          />
        </div>
        </div>
      </template>

      <template v-for="entry in responseEntries" :key="entry.key">
        <div
          data-slot="session-turn-response"
          :data-message-id="entry.messageID"
          :data-part-id="entry.part.id"
          :data-part-type="entry.part.type"
          data-final-text=""
        >
          <ReasoningCardView
            v-if="entry.part.type === 'reasoning'"
            :part="(entry.part as ReasoningPart)"
            :message="entry.message"
            :working="working"
            :content-after="false"
            :promote-as-sole-reply="true"
          />
          <PartRendererView
            v-else
            :part="entry.part"
            :message="(entry.message as any)"
          />
        </div>
      </template>
    </template>

    <!-- inline：时间线平铺；context/mcp 默认折叠为组摘要（可点开看明细），无 Activity Band、无过程视口 -->
    <template v-else>
      <TimelineEntryRenderer
        v-for="(entry, idx) in inlineDisplayEntries"
        :key="entry.key"
        :entry="entry.group"
        :final-text-part-i-d="effectiveFinalTextPartID"
        :working="working"
        :latest-assistant-message-i-d="latestAssistantMessageID"
        :tool-default-open="entry.group.kind === 'part' ? toolDefaultOpenFor(entry.group.part) : undefined"
        :tool-group-busy="isInlineTimelineGroupBusy(entry.group, idx)"
        :compact-reasoning="false"
      />
      <ThinkingShimmerView
        v-if="isAwaitingModelPlaceholder"
        :working="working"
        :visible-count="visibleItems.length"
        awaiting-prompt
      />
      <ThinkingShimmerView
        v-else-if="!turnFooterVisible"
        :working="working"
        :visible-count="visibleItems.length"
        :heading="thinkingHeading"
      />
      <div
        v-if="actionDisplayEntries.length > 0"
        data-slot="session-turn-interaction"
      >
        <template v-for="entry in actionDisplayEntries" :key="entry.key">
          <TimelineEntryRenderer
            :entry="entry.group"
            :working="working"
            :latest-assistant-message-i-d="latestAssistantMessageID"
            :tool-default-open="true"
            :compact-reasoning="false"
            :process-viewport="false"
          />
        </template>
      </div>
    </template>

    <div
      v-if="showTurnResponseFooter"
      data-slot="session-turn-response-section"
      :data-has-duration="turnFooterVisible ? '' : undefined"
    >
      <span
        v-if="turnFooterVisible"
        data-slot="session-turn-turn-duration"
        :data-settled="turnDurationSettled ? '' : undefined"
        :aria-label="turnFooterAriaLabel"
        :title="turnDurationTooltip"
      >
        <template v-if="turnPhaseSummaryLine">
          <span data-slot="session-turn-turn-duration-phases">{{ turnPhaseSummaryLine }}</span>
          <span
            v-if="turnDurationPrefix || turnDurationValue"
            data-slot="session-turn-turn-duration-sep"
            aria-hidden="true"
          >·</span>
        </template>
        <span
          v-if="turnDurationPrefix || turnDurationValue"
          data-slot="session-turn-turn-duration-total"
        >
          <span v-if="turnDurationPrefix" data-slot="session-turn-turn-duration-label">{{ turnDurationPrefix }}</span>
          <span v-if="turnDurationValue" data-slot="session-turn-turn-duration-value">{{ turnDurationValue }}</span>
        </span>
        <span
          v-else-if="!turnDurationSettled && !turnPhaseSummaryLine"
          data-slot="session-turn-turn-duration-label"
        >{{ t("ui.sessionTurn.turnDuration.measuring") }}</span>
      </span>
      <div
        v-if="showTurnActionsSlot"
        data-slot="session-turn-response-section-actions"
      >
        <slot name="turn-actions" />
      </div>
    </div>

    <div
      v-if="error && !hasToolPartError && Boolean((errorDisplayMessage ?? '').trim())"
      class="error-card mt-2 rounded border border-red-200 bg-red-50/90 p-2 text-sm text-red-800"
    >
      {{ errorDisplayMessage }}
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, useSlots, watch } from "vue"
import type { AssistantMessage, Part as PartType, ReasoningPart, TextPart, ToolPart, UserMessage } from "../shared/sdk/client"
import { SessionDataContext } from "../session/SessionDataContext"
import { GlobalSyncContext } from "../runtime/sync/GlobalSyncContext"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { timelineToolDefaultOpen, timelineUxFromConfig } from "../session/TimelineUxConfig"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import ReasoningCardView from "./ReasoningCardView.vue"
import {
  isActiveReasoningPart,
  isReasoningVisibleInProcessViewport,
  reasoningHasContentAfter,
} from "./turnProcessReasoning"
import TimelineEntryRenderer from "./TimelineEntryRenderer.vue"
import TurnProcessViewport from "./TurnProcessViewport.vue"
import ThinkingShimmerView from "./ThinkingShimmerView.vue"
import { todosFromTodowritePart, isBatchExecutionActive, isTodoTransitionProgressActive, shouldShowTodosToolInTimeline, shouldShowTodosToolPart, isPlanTodowritePart } from "../session/sessionTodoUiState"
import { PartUtils, type ContextToolPart } from "./PartUtils"
import {
  appendProcessSummaryHint,
  buildProcessCollapsedSummary,
  buildProcessPhaseSummaryLine,
  computeTurnActiveWallClockSeconds,
  formatTurnDurationSeconds,
  isProcessSummaryEmptyLine,
  UI_HEADER_PROCESS_SUMMARY_OPTIONS,
} from "./turnActivitySummary"
import { resolveMessageEpochMs, coerceEpochMs, computePartWallClockSeconds, isTurnWallClockSettled, isTurnWallClockLive } from "./turnTimeUtils"
import { isAwaitingModelResponse } from "./turnModelWaitStats"
import { buildProcessFlatDisplayEntries } from "./turnActivityBand"
import {
  isInlineTimelineGroupVisible,
  mergeProcessDisplayEntriesByGroupOrder,
  resolveInlineTimelineGroups,
} from "./turnProcessDisplay"
import {
  hasActiveProcessWhileWorking,
} from "./turnProcessHeader"
import { isPendingActionGroup, isTurnAwaitingUserAction } from "./turnProcessInteraction"
import { isTimelineDeliverableGroup } from "./turnDeliverables"
import { buildProcessPartErrorSeed } from "./turnProcessToolErrors"
import {
  hasFinalResponseStarted,
  hasInProgressProcessSteps,
  hasProcessStepsAfterPart,
  isProcessSettled,
  isToolPartInProgress,
  isUserTurnStillStreaming,
  shouldPromoteReasoningInTimeline,
  sortTimelinePartRefs,
} from "./turnProcessCollapse"
import {
  findResponseTextPartId,
  resolvePartTextUiSegment,
} from "./turnTextStepSegment"
import {
  hasDurableProcessParts,
  isDurableProcessPart,
  mergeProcessViewportFlatItems,
} from "./turnProcessArchive"
import { dedupeTaskToolMirrorParts } from "./turnTaskToolDedup"
import {
  buildViewportTimelineSegments,
  collectProcessSegmentPartIds,
  findLastProcessSegmentIndex,
  flatItemsForProcessGroups,
  hasInteractionSegmentsAfter,
  isActiveProcessSegment as isActiveProcessSegmentIndex,
  isProcessSegmentSettled,
  processHeaderGroupsFromSegment,
  processSegmentPlanHandoffSettled,
  resolveProcessSegmentHeaderState,
  type ViewportTimelineSegment,
} from "./turnViewportSegments"
import {
  captureTurnProcessSnapshot,
  ensureProcessSegmentForSettledTurn,
  flatItemsWithSnapshotFallback,
  getTurnProcessSnapshot,
} from "./turnProcessTurnSnapshot"
import { computeTurnActionsReady, resolveExportableBodyText } from "./turnActionsVisibility"
import type { TimelineGroupDisplayEntry, TimelineGroupEntry } from "./TimelineGroupEntriesView"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import type { ReasoningDisplay } from "./ViewProps"

const props = withDefaults(
  defineProps<{
    userMessageID?: string
    assistantMessages: AssistantMessage[]
    finalTextPartID: string | undefined
    reasoningDisplay?: ReasoningDisplay
    working: boolean
    /** 用户消息 created 时间戳，用于整轮总耗时 */
    userMessageCreated?: unknown
    error?: unknown
    errorDisplayMessage?: string
    thinkingHeading?: string
  }>(),
  {
    reasoningDisplay: "viewport",
  },
)

const isViewportMode = computed(() => props.reasoningDisplay !== "inline")

const data = SessionDataContext.use()
const sync = GlobalSyncContext.use()
const lang = useLanguage()
const t = (k: UiI18nKey, params?: UiI18nParams) => lang.t(k, params)

const timelineUx = computed(() => timelineUxFromConfig(sync.data.config))
const sessionID = computed(() => props.assistantMessages[0]?.sessionID ?? "")

const sessionCompactPhase = computed(() => {
  const sid = sessionID.value
  if (!sid) return null
  return data.store.session_compact?.[sid] ?? null
})

const resolvedUserMessageCreated = computed(() => {
  const direct = coerceEpochMs(props.userMessageCreated)
  if (direct) return direct
  const uid = props.userMessageID
  if (!uid) return undefined
  const sid = sessionID.value
  if (!sid) return undefined
  const msgs = data.store.message[sid] ?? []
  const user = msgs.find((m) => m.id === uid && m.role === "user") as UserMessage | undefined
  return resolveMessageEpochMs(user)
})

const emptyParts: PartType[] = []

const hasToolPartError = computed(() => {
  for (const msg of props.assistantMessages) {
    const msgParts = data.store.part[msg.id] ?? emptyParts
    for (const p of msgParts) {
      if (p?.type === "tool" && (p as { state?: { status?: string } }).state?.status === "error") return true
    }
  }
  return false
})

const flatItems = computed(() => {
  const items: { messageID: string; message: AssistantMessage; part: PartType }[] = []
  for (const msg of props.assistantMessages) {
    const parts = data.store.part[msg.id] ?? emptyParts
    const refs = parts
      .filter((p): p is PartType => !!p)
      .map((part) => ({ part }))
    const ordered = sortTimelinePartRefs(refs)
    for (const { part } of ordered) {
      items.push({ messageID: msg.id, message: msg, part })
    }
  }
  return dedupeTaskToolMirrorParts(items)
})

const visibleItems = computed(() => {
  const partsByMessage = new Map<string, PartType[]>()
  for (const x of flatItems.value) {
    const bucket = partsByMessage.get(x.messageID) ?? []
    bucket.push(x.part)
    partsByMessage.set(x.messageID, bucket)
  }
  return flatItems.value.filter((x) => {
    const messageParts = partsByMessage.get(x.messageID) ?? []
    if (!PartUtils.isVisibleAssistantPart(x.part, messageParts)) return false
    if (x.part.type === "tool") {
      const tp = x.part as ToolPart
      const sid = x.message.sessionID
      if (sid && !shouldShowTodosToolPart(data.store, sid, x.messageID, tp)) return false
    }
    return true
  })
})

const lastVisibleReasoningPartId = computed(() => {
  for (let i = visibleItems.value.length - 1; i >= 0; i--) {
    if (visibleItems.value[i]?.part.type === "reasoning") {
      return visibleItems.value[i].part.id
    }
  }
  return undefined
})

/**
 * 仅 turn 结束且无 final text 时，将最后一段 reasoning 提升到回复区。
 * 流式进行中必须留在过程视口内，否则会出现「过程区摘要 + 下方又一个思考中」的重复。
 */
const timelineTextParts = computed(() =>
  visibleItems.value
    .filter((x) => x.part.type === "text")
    .map((x) => ({ id: x.part.id, text: (x.part as TextPart).text })),
)

const timelineInProgress = computed(() =>
  hasInProgressProcessSteps(visibleItems.value, props.working),
)

/** 整轮 turn 未结束（含 plan_enter 后 session 短暂 idle） */
const turnStillStreaming = computed(() =>
  isUserTurnStillStreaming(props.assistantMessages, props.working),
)

/** 待办执行/过渡行活跃期：仅用于收起较早的过程段 */
const todoBatchExecuting = computed(() =>
  sessionID.value ? isTodoTransitionProgressActive(data.store, sessionID.value) : false,
)

const assistantTurnComplete = computed(() => {
  const last = props.assistantMessages.at(-1)
  if (!last) return false
  return typeof last.time?.completed === "number"
})

const lastAssistantMessageFinish = computed(() => props.assistantMessages.at(-1)?.finish)

/** 用时文案：end-turn 或会话 idle 且 assistant 已 completed 后用「本轮用时」 */
const turnDurationSettled = computed(() => {
  if (isTurnWallClockSettled(props.assistantMessages)) return true
  if (!props.working && assistantTurnComplete.value) return true
  return !isUserTurnStillStreaming(props.assistantMessages, props.working)
})

/** step 边界解析用 store 追加序，避免 step-start/finish 无时间戳被排乱 */
const stepResolutionItems = computed(() => {
  const items: { messageID: string; part: PartType }[] = []
  for (const msg of props.assistantMessages) {
    const parts = data.store.part[msg.id] ?? emptyParts
    for (const part of parts) {
      if (part) items.push({ messageID: msg.id, part })
    }
  }
  return items
})

const visibleTextPartIds = computed(() =>
  visibleItems.value.filter((x) => x.part.type === "text").map((x) => x.part.id),
)

function partUiSegmentInput(partId: string) {
  return {
    items: stepResolutionItems.value,
    partId,
    working: props.working,
    hasInProgressProcessSteps: timelineInProgress.value,
    hasProcessStepsAfterTarget: hasProcessStepsAfterPart(visibleItems.value, partId),
    assistantTurnComplete: assistantTurnComplete.value,
    messageFinish: lastAssistantMessageFinish.value,
    legacyFinalTextPartID: props.finalTextPartID,
  }
}

/** 回复区正文 part：按每段 metadata.segment 倒序匹配，无标记时仅 legacy 最后一段 text */
const effectiveFinalTextPartID = computed(() =>
  findResponseTextPartId({
    items: stepResolutionItems.value,
    visibleTextPartIds: visibleTextPartIds.value,
    working: props.working,
    hasInProgressProcessSteps: timelineInProgress.value,
    hasProcessStepsAfterTarget: (partId) => hasProcessStepsAfterPart(visibleItems.value, partId),
    assistantTurnComplete: assistantTurnComplete.value,
    messageFinish: lastAssistantMessageFinish.value,
    legacyFinalTextPartID: props.finalTextPartID,
  }),
)

const batchExecutionActive = computed(() =>
  sessionID.value ? isBatchExecutionActive(data.store, sessionID.value) : false,
)

const promoteReasoningAsReply = computed(() =>
  shouldPromoteReasoningInTimeline({
    viewportMode: isViewportMode.value,
    batchExecutionActive: batchExecutionActive.value,
    working: props.working,
    hasFinalText: !!effectiveFinalTextPartID.value,
    lastReasoningPartId: lastVisibleReasoningPartId.value,
    visibleItems: visibleItems.value,
  }),
)

type Group = TimelineGroupEntry

const groups = computed<Group[]>(() => {
  const items = visibleItems.value
  const result: Group[] = []

  let ctxStart = -1
  let mcpStart = -1
  let mcpServer: string | undefined

  const flushContext = (endIdx: number) => {
    if (ctxStart < 0) return
    const slice = items
      .slice(ctxStart, endIdx + 1)
      .map((x) => ({ messageID: x.messageID, message: x.message, part: x.part as ContextToolPart }))
    if (slice.length > 0) {
      result.push({ kind: "context", key: `context:${slice[0].part.id}`, parts: slice })
    }
    ctxStart = -1
  }

  const flushMcp = (endIdx: number) => {
    if (mcpStart < 0 || !mcpServer) return
    const slice = items
      .slice(mcpStart, endIdx + 1)
      .map((x) => ({ messageID: x.messageID, message: x.message, part: x.part as ContextToolPart }))
    if (slice.length > 0) {
      result.push({
        kind: "mcp",
        key: `mcp:${mcpServer}:${slice[0].part.id}`,
        server: mcpServer,
        parts: slice,
      })
    }
    mcpStart = -1
    mcpServer = undefined
  }

  items.forEach((item, idx) => {
    if (PartUtils.isContextGroupTool(item.part)) {
      flushMcp(idx - 1)
      if (ctxStart < 0) ctxStart = idx
      return
    }
    if (PartUtils.isMcpTool(item.part)) {
      flushContext(idx - 1)
      const server = PartUtils.getMcpServer(item.part)
      if (!server) {
        flushMcp(idx - 1)
      } else if (mcpServer && mcpServer !== server) {
        flushMcp(idx - 1)
        mcpStart = idx
        mcpServer = server
        return
      } else if (mcpStart < 0) {
        mcpStart = idx
        mcpServer = server
        return
      } else {
        return
      }
    }

    flushContext(idx - 1)
    flushMcp(idx - 1)

    const contentAfterReasoning =
      item.part.type === "reasoning"
        ? reasoningHasContentAfter(
            items.map((x) => ({ part: x.part })),
            item.part.id,
            { working: props.working },
          )
        : undefined

    result.push({
      kind: "part",
      key: `part:${item.messageID}:${item.part.id}`,
      messageID: item.messageID,
      message: item.message,
      part: item.part,
      textSegment:
        item.part.type === "text"
          ? resolvePartTextUiSegment(partUiSegmentInput(item.part.id))
          : undefined,
      contentAfterReasoning,
    })
  })

  flushContext(items.length - 1)
  flushMcp(items.length - 1)
  return collapseReasoningRuns(result)
})

function collapseReasoningRuns(input: Group[]): Group[] {
  const out: Group[] = []
  let i = 0
  while (i < input.length) {
    const g = input[i]
    if (g.kind !== "part" || g.part.type !== "reasoning") {
      out.push(g)
      i++
      continue
    }
    let j = i
    while (j < input.length) {
      const candidate = input[j]
      if (candidate.kind !== "part" || candidate.part.type !== "reasoning") break
      j++
    }
    const run = input.slice(i, j)
    if (run.length > 1) out.push(run[run.length - 1]!)
    else out.push(...run)
    i = j
  }
  return out
}

function isResponseGroup(g: Group): boolean {
  if (g.kind !== "part") return false
  if (g.part.type === "text" && g.textSegment === "final") return true
  if (
    promoteReasoningAsReply.value &&
    g.part.type === "reasoning" &&
    g.part.id === lastVisibleReasoningPartId.value
  ) {
    return true
  }
  return false
}

function isPendingActionEntry(g: Group): boolean {
  const sid = sessionID.value
  if (!sid) return false
  return isPendingActionGroup(g, data.store, sid)
}

function isDeliverableEntry(g: Group): boolean {
  const sid = sessionID.value
  if (!sid) return false
  return isTimelineDeliverableGroup(g, data.store, sid)
}

function isTodoPanelEntry(g: Group): boolean {
  if (g.kind !== "part" || g.part.type !== "tool") return false
  const tp = g.part as ToolPart
  if (tp.tool !== "todo_add") return false
  // Plan 阶段 todo_add 只在 Dock 展示，不切 todos 分段（避免 build/plan 之间出现第二个「推理过程」）
  if (g.message?.agent === "plan") return false
  const todos = todosFromTodowritePart(tp)
  if (todos.length > 0 && isPlanTodowritePart(tp, todos)) return false
  return true
}

const actionGroups = computed(() => groups.value.filter((g) => isPendingActionEntry(g)))

const responseEntries = computed(() =>
  groups.value.filter(
    (g): g is Extract<Group, { kind: "part" }> => g.kind === "part" && isResponseGroup(g),
  ),
)

const responseEntry = computed(() => responseEntries.value.at(-1))

const hasFinalResponse = computed(() =>
  hasFinalResponseStarted({
    textParts: timelineTextParts.value,
    finalTextPartID: effectiveFinalTextPartID.value,
    hasResponseEntry: !!responseEntry.value,
    working: props.working,
  }),
)

const actionDisplayEntries = computed((): (TimelineGroupDisplayEntry & { key: string })[] => {
  return actionGroups.value.map((g) => ({
    kind: "group" as const,
    group: g,
    key: g.key,
  }))
})

function isVisibleTodoGroup(g: Group): boolean {
  if (g.kind !== "part" || g.part.type !== "tool") return false
  const tp = g.part as ToolPart
  if (tp.tool !== "todo_add") return false
  const sid = sessionID.value
  if (!sid) return false
  if (isBatchExecutionActive(data.store, sid)) return false
  return shouldShowTodosToolInTimeline(data.store, sid, g.messageID, tp.id, tp)
}

const viewportTimelineSegments = computed((): ViewportTimelineSegment[] =>
  ensureProcessSegmentForSettledTurn(
    buildViewportTimelineSegments(
      groups.value,
      {
        isResponseGroup,
        isPendingActionEntry,
        isDeliverableEntry,
        isTodoPanelEntry,
        isVisibleTodoEntry: isVisibleTodoGroup,
      },
      { working: turnStillStreaming.value },
    ),
    {
      userMessageId: props.userMessageID,
      flatItems: flatItems.value,
      assistantMessages: props.assistantMessages,
      working: turnStillStreaming.value,
    },
  ),
)

const lastProcessSegmentIndex = computed(() =>
  findLastProcessSegmentIndex(viewportTimelineSegments.value),
)

function isActiveProcessSegment(segIdx: number): boolean {
  return isActiveProcessSegmentIndex(segIdx, viewportTimelineSegments.value, turnStillStreaming.value)
}

/** 规划 handoff 完成后不再视为「处理中」，以便刷新/待办执行前自动收起 */
function processSegmentViewportWorking(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
  segIdx: number,
): boolean {
  if (!isActiveProcessSegment(segIdx)) return false
  if (processSegmentPlanHandoffSettled(seg)) return false
  return true
}

/** 仅最后一段过程区继承整轮 streaming 语义；历史段与 plan handoff 完成后应能自动收起 */
function processSegmentGlobalWorking(segIdx: number): boolean {
  if (!isActiveProcessSegment(segIdx)) return false
  const seg = viewportTimelineSegments.value[segIdx]
  if (seg?.kind === "process" && processSegmentPlanHandoffSettled(seg)) return false
  return turnStillStreaming.value
}

function processSegmentHasInteractionBelow(_seg: Extract<ViewportTimelineSegment, { kind: "process" }>, segIdx: number): boolean {
  return hasInteractionSegmentsAfter(viewportTimelineSegments.value, segIdx)
}

function segmentProcessFlatItems(seg: Extract<ViewportTimelineSegment, { kind: "process" }>) {
  return flatItemsForProcessGroups(seg.groups, flatItems.value)
}

function segmentViewportFlatItems(seg: Extract<ViewportTimelineSegment, { kind: "process" }>) {
  const routed = segmentProcessFlatItems(seg)
  const merged = mergeProcessViewportFlatItems(
    routed,
    flatItems.value,
    collectProcessSegmentPartIds(seg.groups),
  )
  const isLast = seg.key === viewportTimelineSegments.value[lastProcessSegmentIndex.value]?.key
  if (!isLast) return merged
  return flatItemsWithSnapshotFallback(
    merged,
    props.userMessageID,
    props.assistantMessages,
    flatItems.value,
    resolvedUserMessageCreated.value,
  )
}

function shouldHideFromProcessViewport(g: TimelineGroupEntry): boolean {
  const sid = sessionID.value
  if (!sid) return false
  if (g.kind !== "part" || g.part.type !== "tool") return false
  const tp = g.part as ToolPart
  if (tp.tool !== "await_surface" && tp.tool !== "display_surface") return false
  return isTimelineDeliverableGroup(g, data.store, sid)
}

function reasoningContentAfter(partId: string): boolean {
  return reasoningHasContentAfter(
    visibleItems.value.map((x) => ({ part: x.part })),
    partId,
    { working: props.working },
  )
}

function segmentProcessHasViewportBody(seg: Extract<ViewportTimelineSegment, { kind: "process" }>) {
  return segmentProcessDisplayEntries(seg).length > 0
}

function segmentProcessDisplayEntries(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
): (TimelineGroupDisplayEntry & { key: string })[] {
  const visible = (g: TimelineGroupEntry) => {
    if (shouldHideFromProcessViewport(g)) return false
    if (g.kind === "part" && g.part.type === "tool") {
      const sid = sessionID.value
      if (sid && !shouldShowTodosToolPart(data.store, sid, g.messageID, g.part as ToolPart)) return false
    }
    if (g.kind === "part" && g.part.type === "reasoning") {
      return isReasoningVisibleInProcessViewport(
        g.part,
        g.contentAfterReasoning ?? reasoningContentAfter(g.part.id),
        props.working,
      )
    }
    if (g.kind === "part" && g.part.type === "text" && g.textSegment === "transition" && !g.part.text?.trim()) {
      return false
    }
    return true
  }
  const routed = buildProcessFlatDisplayEntries(seg.groups, visible).map((e) => ({
    ...e,
    key: e.group.key,
  }))
  /** 仅跳过已在 routed 中展示的 part；勿用 segment 全量 partId，否则已结束的 reasoning 会被误跳过 */
  const displayedPartIds = new Set<string>()
  for (const e of routed) {
    const g = e.group
    if (g.kind === "part") displayedPartIds.add(g.part.id)
    else for (const p of g.parts) displayedPartIds.add(p.part.id)
  }
  const archived: (TimelineGroupDisplayEntry & { key: string })[] = []
  for (const item of segmentViewportFlatItems(seg)) {
    if (displayedPartIds.has(item.part.id)) continue
    if (item.part.type === "reasoning") {
      // 归档 reasoning 在 turn 结束后仍保留，供展开过程面板后查看
      if (!isDurableProcessPart(item.part)) continue
    }
    if (item.part.type !== "reasoning" && item.part.type !== "tool") continue
    if (item.part.type === "tool") {
      if (!isDurableProcessPart(item.part)) continue
      const sid = sessionID.value
      if (sid && !shouldShowTodosToolPart(data.store, sid, item.messageID, item.part as ToolPart)) continue
      const group: TimelineGroupEntry = {
        kind: "part",
        key: `part:${item.messageID}:${item.part.id}`,
        messageID: item.messageID,
        message: item.message,
        part: item.part,
      }
      if (shouldHideFromProcessViewport(group)) continue
    }
    const group: TimelineGroupEntry = {
      kind: "part",
      key: `part:${item.messageID}:${item.part.id}`,
      messageID: item.messageID,
      message: item.message,
      part: item.part,
    }
    archived.push({ kind: "group", group, key: group.key })
  }
  return mergeProcessDisplayEntriesByGroupOrder(seg.groups, routed, archived)
}

function segmentProcessHeaderGroups(seg: Extract<ViewportTimelineSegment, { kind: "process" }>) {
  return processHeaderGroupsFromSegment(seg.groups)
}

function segmentProcessActiveWhileWorking(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
  segIdx: number,
) {
  const flat = segmentViewportFlatItems(seg)
  return hasActiveProcessWhileWorking({
    working: isActiveProcessSegment(segIdx),
    hasContent: flat.length > 0,
    flatItems: flat.map((x) => ({ part: x.part })),
    processGroups: segmentProcessHeaderGroups(seg),
  })
}

function processSegmentSettled(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
  segIdx: number,
) {
  const segments = viewportTimelineSegments.value
  const lastIdx = findLastProcessSegmentIndex(segments)
  return isProcessSegmentSettled({
    segmentIndex: segIdx,
    segments,
    working: turnStillStreaming.value,
    hasActiveProcess: segmentProcessActiveWhileWorking(seg, segIdx),
    hasFinalResponse: hasFinalResponse.value,
    todoBatchExecuting: todoBatchExecuting.value,
    subsequentProcessActive: segIdx < lastIdx && isActiveProcessSegment(lastIdx),
  })
}

function processSegmentHeaderState(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
  segIdx: number,
) {
  const flat = segmentViewportFlatItems(seg)
  const summaryFromLive = buildProcessCollapsedSummary(flat, props.assistantMessages, t, {
    userMessageCreated: resolvedUserMessageCreated.value,
    useNowIfIncomplete: props.working,
    tick: durationTick.value,
    compactPhase: sessionCompactPhase.value,
    allPartsByMessage: data.store.part,
    ...UI_HEADER_PROCESS_SUMMARY_OPTIONS,
  })
  const segmentPartIds = new Set(flat.map((x) => x.part.id))
  const hasLiveReasoning = flatItems.value.some(
    (x) => x.part.type === "reasoning" && segmentPartIds.has(x.part.id),
  )
  return resolveProcessSegmentHeaderState({
    segmentIndex: segIdx,
    segments: viewportTimelineSegments.value,
    working: processSegmentViewportWorking(seg, segIdx) ? props.working : false,
    hasContent: flat.length > 0,
    flatItems: flat,
    processGroups: segmentProcessHeaderGroups(seg),
    processSettled: processSegmentSettled(seg, segIdx),
    summaryLine: summaryFromLive,
    hasLiveReasoning,
    snapshotSummaryLine: turnProcessSnapshot.value?.summaryLine,
    compactPhase: sessionCompactPhase.value,
    userMessageCreated: resolvedUserMessageCreated.value,
    assistantMessages: props.assistantMessages,
    allPartsByMessage: data.store.part,
    tick: durationTick.value,
    t,
  })
}

function processSegmentPartErrorSeed(seg: Extract<ViewportTimelineSegment, { kind: "process" }>) {
  return buildProcessPartErrorSeed(
    segmentViewportFlatItems(seg).map((x) => ({ part: x.part as ToolPart })),
    data.store,
    t,
  )
}

function showProcessSegmentViewport(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
  segIdx: number,
) {
  const hasBody = segmentProcessHasViewportBody(seg)
  const flat = segmentViewportFlatItems(seg)
  if (hasBody || flat.length > 0) return true

  // 无 groups 的 awaiting 占位：仅 turn 开头（尚无 part）时展示「思考中」
  if (seg.groups.length === 0) {
    return (
      segIdx === 0 &&
      viewportTimelineSegments.value.length === 1 &&
      props.working
    )
  }

  if (isActiveProcessSegment(segIdx)) return true
  if (hasDurableProcessParts(flat)) return true
  if (segIdx === lastProcessSegmentIndex.value && !!turnProcessSnapshot.value) return true
  return false
}

function shouldRenderViewportSegment(seg: ViewportTimelineSegment, segIdx: number): boolean {
  if (seg.kind === "process") return showProcessSegmentViewport(seg, segIdx)
  if (seg.kind === "todos") return isVisibleTodoGroup(seg.group)
  return true
}

function lastSegmentProcessEntryKey(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
) {
  return segmentProcessDisplayEntries(seg).at(-1)?.key
}

function isSegmentTimelineGroupBusy(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
  segIdx: number,
  entry: TimelineGroupEntry,
) {
  if (entry.kind !== "context" && entry.kind !== "mcp") return false
  if (isGroupBusy(entry.parts)) return true
  if (!isActiveProcessSegment(segIdx) || lastSegmentProcessEntryKey(seg) !== entry.key) return false
  return entry.parts.some((x) => isPartInProgress(x.part))
}

function isSegmentProcessPartBusy(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
  segIdx: number,
  entry: TimelineGroupEntry,
) {
  if (entry.kind !== "part") return false
  if (!isActiveProcessSegment(segIdx)) return false
  if (entry.part.type === "reasoning") {
    const items = visibleItems.value.map((x) => ({ part: x.part }))
    return isActiveReasoningPart(entry.part, items, props.working)
  }
  if (entry.part.type !== "tool") return false
  if (lastSegmentProcessEntryKey(seg) !== entry.key) return false
  return isPartInProgress(entry.part)
}

const inlineGroups = computed(() =>
  resolveInlineTimelineGroups(groups.value, isPendingActionEntry),
)

const inlineDisplayEntries = computed((): (TimelineGroupDisplayEntry & { key: string })[] =>
  buildProcessFlatDisplayEntries(inlineGroups.value, isInlineTimelineGroupVisible).map((e) => ({
    ...e,
    key: e.group.key,
  })),
)

const lastInlineEntry = computed(() => inlineDisplayEntries.value.at(-1))

function isInlineTimelineGroupBusy(entry: TimelineGroupEntry, idx: number): boolean {
  if (entry.kind !== "context" && entry.kind !== "mcp") return false
  if (isGroupBusy(entry.parts)) return true
  if (!props.working || lastInlineEntry.value?.key !== inlineDisplayEntries.value[idx]?.key) return false
  return entry.parts.some((x) => isPartInProgress(x.part))
}

const turnProcessSnapshot = computed(() => getTurnProcessSnapshot(props.userMessageID))

const latestAssistantMessageID = computed(() => props.assistantMessages.at(-1)?.id ?? "")

/** 过程区内工具组默认折叠 */
function shouldExpandProcessToolGroup(entry: TimelineGroupEntry, _idx: number): boolean {
  if (entry.kind !== "context" && entry.kind !== "mcp") return false
  return false
}

function isGroupBusy(parts: { part: ContextToolPart }[]): boolean {
  return parts.some((x) => {
    const state = (x.part as { state?: { status?: string } }).state
    return state?.status === "pending" || state?.status === "running"
  })
}

function isPartInProgress(part: PartType): boolean {
  return isToolPartInProgress(part)
}

const processSettled = computed(() => {
  const segs = viewportTimelineSegments.value
  const lastIdx = findLastProcessSegmentIndex(segs)
  const lastSeg = segs[lastIdx]
  if (lastSeg?.kind !== "process") {
    return isProcessSettled({
      working: props.working,
      hasFinalResponse: hasFinalResponse.value,
      hasActiveProcess: props.working,
    })
  }
  return processSegmentSettled(lastSeg, lastIdx)
})

const slots = useSlots()

const exportableBodyText = computed(() => {
  const responseParts = responseEntries.value.map((e) => e.part)
  let finalTextPart: PartType | undefined
  const finalId = effectiveFinalTextPartID.value
  if (finalId) {
    for (const item of visibleItems.value) {
      if (item.part.id === finalId) {
        finalTextPart = item.part
        break
      }
    }
  }
  return resolveExportableBodyText({ responseParts, finalTextPart })
})

const turnActionsReady = computed(() =>
  computeTurnActionsReady({
    turnStillStreaming: turnStillStreaming.value,
    timelineInProgress: timelineInProgress.value,
    hasExportableBody: exportableBodyText.value.length > 0,
  }),
)

const showTurnActionsSlot = computed(() => !!slots["turn-actions"] && turnActionsReady.value)

const assistantMessageIds = computed(() => props.assistantMessages.map((m) => m.id))

/** 等人（permission / ask / blocking 表单）：墙钟冻结且累计扣除，不含 task / display_surface */
const isAwaitingUserAction = computed(() => {
  const sid = sessionID.value
  if (!sid) return false
  return isTurnAwaitingUserAction(
    data.store,
    sid,
    assistantMessageIds.value,
    flatItems.value,
  )
})

/** 墙钟是否仍以 Date.now() 续计（仅当前 turn 且会话在跑；不含等人/断线空等） */
const turnWallClockLive = computed(() =>
  isTurnWallClockLive(
    props.working,
    turnDurationSettled.value,
    isAwaitingUserAction.value,
  ),
)

const durationTick = ref(0)
/** 流式中 tool end 尚未落库前，累计已结束的「等人」段（毫秒） */
const sessionExcludedUserWaitMs = ref(0)
let userWaitPauseStartedAt: number | undefined

watch(
  () => isAwaitingUserAction.value,
  (awaiting, wasAwaiting) => {
    if (awaiting && !wasAwaiting) {
      userWaitPauseStartedAt = Date.now()
      return
    }
    if (!awaiting && wasAwaiting && userWaitPauseStartedAt != null) {
      sessionExcludedUserWaitMs.value += Date.now() - userWaitPauseStartedAt
      userWaitPauseStartedAt = undefined
    }
  },
)

watch(
  () => props.userMessageID,
  () => {
    sessionExcludedUserWaitMs.value = 0
    userWaitPauseStartedAt = undefined
  },
)

watch(
  () => turnWallClockLive.value,
  (active, _, onCleanup) => {
    if (!active) return
    const id = window.setInterval(() => {
      durationTick.value++
    }, 1000)
    onCleanup(() => window.clearInterval(id))
  },
  { immediate: true },
)

const turnTotalSeconds = computed(() => {
  void durationTick.value
  const fromTurn = computeTurnActiveWallClockSeconds(
    resolvedUserMessageCreated.value,
    props.assistantMessages,
    {
      useNowIfIncomplete: turnWallClockLive.value,
      flatItems: flatItems.value,
      store: data.store,
      sessionID: sessionID.value,
      additionalExcludedWaitMs: sessionExcludedUserWaitMs.value,
    },
  )
  if (fromTurn > 0) return fromTurn
  return computePartWallClockSeconds(flatItems.value)
})

const turnPhaseSummaryLine = computed(() => {
  void durationTick.value
  return buildProcessPhaseSummaryLine(flatItems.value, props.assistantMessages, t, {
    userMessageCreated: resolvedUserMessageCreated.value,
    useNowIfIncomplete: turnWallClockLive.value,
    tick: durationTick.value,
    compactPhase: sessionCompactPhase.value,
    allPartsByMessage: data.store.part,
  })
})

const showTurnDuration = computed(() => {
  if (turnDurationSettled.value) return turnTotalSeconds.value > 0
  return props.assistantMessages.length > 0 || props.working
})

const turnDurationPrefix = computed(() => {
  if (!showTurnDuration.value) return ""
  if (turnDurationSettled.value) {
    if (turnTotalSeconds.value <= 0) return ""
    return t("ui.sessionTurn.turnDuration.totalLabel")
  }
  if (turnTotalSeconds.value <= 0) return ""
  return t("ui.sessionTurn.turnDuration.elapsedLabel")
})

const turnDurationValue = computed(() => {
  if (!showTurnDuration.value || turnTotalSeconds.value <= 0) return ""
  return formatTurnDurationSeconds(turnTotalSeconds.value)
})

const turnFooterAriaLabel = computed(() => {
  const parts: string[] = []
  if (turnPhaseSummaryLine.value) parts.push(turnPhaseSummaryLine.value)
  if (turnDurationSettled.value) {
    if (turnDurationPrefix.value && turnDurationValue.value) {
      parts.push(`${turnDurationPrefix.value} ${turnDurationValue.value}`)
    } else if (turnDurationPrefix.value) {
      parts.push(turnDurationPrefix.value)
    }
  } else if (turnTotalSeconds.value > 0) {
    parts.push(
      t("ui.sessionTurn.turnDuration.elapsed", {
        duration: formatTurnDurationSeconds(turnTotalSeconds.value),
      }),
    )
  } else if (!turnPhaseSummaryLine.value) {
    parts.push(t("ui.sessionTurn.turnDuration.measuring"))
  }
  return parts.join(" · ")
})

const turnFooterVisible = computed(
  () =>
  turnPhaseSummaryLine.value.length > 0
    || turnDurationPrefix.value.length > 0
    || turnDurationValue.value.length > 0
    || (!turnDurationSettled.value && showTurnDuration.value),
)

const turnDurationTooltip = computed(() => {
  if (!turnFooterVisible.value) return undefined
  if (turnTotalSeconds.value <= 0 && turnDurationSettled.value) return undefined
  return t("ui.sessionTurn.process.elapsedHint")
})

const showTurnResponseFooter = computed(
  () => turnFooterVisible.value || showTurnActionsSlot.value,
)

const isAwaitingModelPlaceholder = computed(() => {
  void durationTick.value
  return isAwaitingModelResponse(flatItems.value, props.assistantMessages, {
    working: props.working,
    userMessageCreated: resolvedUserMessageCreated.value,
    tick: durationTick.value,
    allPartsByMessage: data.store.part,
    hasFinalResponse: hasFinalResponse.value,
  })
})

watch(
  () => ({
    userMessageID: props.userMessageID,
    userMessageCreated: resolvedUserMessageCreated.value,
    settled: processSettled.value && !turnStillStreaming.value,
    flat: flatItems.value,
    assistantIds: props.assistantMessages.map((m) => m.id).join(","),
  }),
  (state) => {
    if (!state.userMessageID || !state.settled) return
    captureTurnProcessSnapshot({
      userMessageId: state.userMessageID,
      userMessageCreated: state.userMessageCreated,
      flatItems: state.flat,
      assistantMessages: props.assistantMessages,
      t,
    })
  },
  { immediate: true },
)

function toolDefaultOpenFor(part: PartType) {
  return timelineToolDefaultOpen(part, timelineUx.value)
}
</script>
