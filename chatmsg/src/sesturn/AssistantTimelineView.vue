<template>
  <div data-slot="session-turn-timeline" :aria-hidden="working">
    <!-- viewport：过程视口 + 独立正文区 -->
    <template v-if="isViewportMode">
      <TurnProcessViewport
        v-if="processFlatItems.length > 0 || working"
        :working="working"
        :process-settled="processSettled"
        :has-content="processFlatItems.length > 0"
        :flat-items="processFlatItems"
        :assistant-messages="assistantMessages"
        :header-phase="processHeaderState.phase"
        :header-subtitle="processHeaderState.subtitle"
        :header-dot-active="processHeaderState.headerDotActive"
        :show-header-subtitle-shimmer="processHeaderState.showSubtitleShimmer"
      >
        <template v-for="(entry, idx) in processDisplayEntries" :key="entry.key">
          <TimelineEntryRenderer
            :entry="entry.group"
            :working="working"
            :latest-assistant-message-i-d="latestAssistantMessageID"
            :tool-default-open="entry.group.kind === 'part' ? toolDefaultOpenFor(entry.group.part) : undefined"
            :tool-group-busy="isTimelineGroupBusy(entry.group)"
            :process-part-busy="isProcessPartBusy(entry.group)"
            :tool-group-default-expanded="shouldExpandProcessToolGroup(entry.group, idx)"
            :compact-reasoning="true"
            :process-viewport="true"
          />
        </template>
      </TurnProcessViewport>

      <div
        v-if="responseEntry"
        data-slot="session-turn-response"
        :data-message-id="responseEntry.messageID"
        :data-part-id="responseEntry.part.id"
        :data-part-type="responseEntry.part.type"
        data-final-text=""
      >
        <ReasoningCardView
          v-if="responseEntry.part.type === 'reasoning'"
          :part="(responseEntry.part as ReasoningPart)"
          :message="responseEntry.message"
          :working="working"
          :content-after="false"
          :promote-as-sole-reply="true"
        />
        <PartRendererView
          v-else
          :part="responseEntry.part"
          :message="(responseEntry.message as any)"
        />
      </div>
    </template>

    <!-- inline：时间线平铺；context/mcp 默认折叠为组摘要（可点开看明细），无 Activity Band、无过程视口 -->
    <template v-else>
      <ThinkingShimmerView
        :working="working"
        :visible-count="visibleItems.length"
        :heading="thinkingHeading"
      />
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
    </template>

    <!-- 交互区（A2UI / 问答）：无「待您确认 / 待您回答」外框；ask_question 由 wrapper 阴影突出 -->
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

    <div
      v-if="error && !hasToolPartError && Boolean((errorDisplayMessage ?? '').trim())"
      class="error-card mt-2 rounded border border-red-200 bg-red-50/90 p-2 text-sm text-red-800"
    >
      {{ errorDisplayMessage }}
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, withDefaults } from "vue"
import {
  type AssistantMessage,
  type Part as PartType,
  type ReasoningPart,
  type TextPart,
  type ToolPart,
} from "../shared/sdk/client"
import { SessionDataContext } from "../session/SessionDataContext"
import { GlobalSyncContext } from "../runtime/sync/GlobalSyncContext"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { timelineToolDefaultOpen, timelineUxFromConfig } from "../session/TimelineUxConfig"
import PartRendererView from "../msgpart/registry/PartRendererView.vue"
import ReasoningCardView from "./ReasoningCardView.vue"
import { isActiveReasoningPart, reasoningHasContentAfter } from "./turnProcessReasoning"
import TimelineEntryRenderer from "./TimelineEntryRenderer.vue"
import TurnProcessViewport from "./TurnProcessViewport.vue"
import ThinkingShimmerView from "./ThinkingShimmerView.vue"
import { shouldShowTodosToolInTimeline } from "../session/sessionTodoUiState"
import { PartUtils, type ContextToolPart } from "./PartUtils"
import { buildProcessCollapsedSummary } from "./turnActivitySummary"
import { buildProcessFlatDisplayEntries } from "./turnActivityBand"
import {
  isInlineTimelineGroupVisible,
  resolveInlineTimelineGroups,
} from "./turnProcessDisplay"
import {
  hasActiveProcessWhileWorking,
  resolveProcessHeaderState,
} from "./turnProcessHeader"
import { isPendingActionGroup } from "./turnProcessInteraction"
import {
  hasFinalResponseStarted,
  hasInProgressProcessSteps,
  hasProcessStepsAfterPart,
  isProcessSettled,
  isToolPartInProgress,
  shouldPromoteReasoningAsReply,
  sortTimelinePartRefs,
} from "./turnProcessCollapse"
import {
  findResponseTextPartId,
  resolvePartTextUiSegment,
} from "./turnTextStepSegment"
import type { TimelineDisplayEntry, TimelineGroupEntry } from "./TimelineGroupEntriesView"
import type { ReasoningDisplay } from "./ViewProps"

const props = withDefaults(
  defineProps<{
    assistantMessages: AssistantMessage[]
    finalTextPartID: string | undefined
    reasoningDisplay?: ReasoningDisplay
    working: boolean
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
const t = (k: string, params?: Record<string, string | number>) => lang.t(k, params)

const timelineUx = computed(() => timelineUxFromConfig(sync.data.config))
const sessionID = computed(() => props.assistantMessages[0]?.sessionID ?? "")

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
  return items
})

const visibleItems = computed(() => {
  return flatItems.value.filter((x) => {
    if (!PartUtils.isVisibleAssistantPart(x.part)) return false
    if (x.part.type === "tool") {
      const tp = x.part as ToolPart
      if (tp.tool === "todo_add") {
        return shouldShowTodosToolInTimeline(data.store, x.message.sessionID, x.messageID, tp.id, tp)
      }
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

const assistantTurnComplete = computed(() => {
  const last = props.assistantMessages.at(-1)
  if (!last) return false
  return typeof last.time?.completed === "number"
})

const lastAssistantMessageFinish = computed(() => props.assistantMessages.at(-1)?.finish)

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

const promoteReasoningAsReply = computed(() =>
  shouldPromoteReasoningAsReply({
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

const actionGroups = computed(() => groups.value.filter((g) => isPendingActionEntry(g)))

const processGroups = computed(() =>
  groups.value.filter((g) => !isResponseGroup(g) && !isPendingActionEntry(g)),
)

const responseEntry = computed(() => {
  const found = groups.value.find((g) => isResponseGroup(g))
  return found?.kind === "part" ? found : undefined
})

const hasFinalResponse = computed(() =>
  hasFinalResponseStarted({
    textParts: timelineTextParts.value,
    finalTextPartID: effectiveFinalTextPartID.value,
    hasResponseEntry: !!responseEntry.value,
    working: props.working,
  }),
)

const actionDisplayEntries = computed((): (TimelineDisplayEntry & { key: string })[] => {
  return actionGroups.value.map((g) => ({
    group: g,
    key: g.key,
  }))
})

const inlineGroups = computed(() =>
  resolveInlineTimelineGroups(groups.value, isPendingActionEntry),
)

const inlineDisplayEntries = computed((): (TimelineDisplayEntry & { key: string })[] =>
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

const processDisplayEntries = computed((): (TimelineDisplayEntry & { key: string })[] => {
  const visible = (g: TimelineGroupEntry) => {
    if (g.kind === "part" && g.part.type === "text" && g.textSegment === "transition" && !g.part.text?.trim()) {
      return false
    }
    return true
  }
  return buildProcessFlatDisplayEntries(processGroups.value, visible).map((e) => ({
    ...e,
    key: e.group.key,
  }))
})

const processFlatItems = computed(() => {
  const keys = new Set<string>()
  for (const g of processGroups.value) {
    if (g.kind === "part") keys.add(g.part.id)
    else for (const x of g.parts) keys.add(x.part.id)
  }
  return flatItems.value.filter((x) => keys.has(x.part.id))
})

const processVisibleCount = computed(() => processFlatItems.value.length)

const latestAssistantMessageID = computed(() => props.assistantMessages.at(-1)?.id ?? "")
const lastProcessEntry = computed(() => processDisplayEntries.value.at(-1))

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

/** 工具组扫光：组内仍有进行中 part，或（流式中）作为最后一步且尚未终态 */
function isTimelineGroupBusy(entry: TimelineGroupEntry): boolean {
  if (entry.kind !== "context" && entry.kind !== "mcp") return false
  if (isGroupBusy(entry.parts)) return true
  if (!props.working || lastProcessEntry.value?.key !== entry.key) return false
  return entry.parts.some((x) => isPartInProgress(x.part))
}

function isProcessPartBusy(entry: TimelineGroupEntry): boolean {
  if (entry.kind !== "part") return false
  if (!props.working) return false
  if (entry.part.type === "reasoning") {
    const items = visibleItems.value.map((x) => ({ part: x.part }))
    return isActiveReasoningPart(entry.part, items, props.working)
  }
  if (entry.part.type !== "tool") return false
  if (lastProcessEntry.value?.key !== entry.key) return false
  return isPartInProgress(entry.part)
}

const processHeaderGroups = computed(() =>
  processGroups.value.flatMap((g) => {
    if (g.kind === "context" || g.kind === "mcp") return [{ kind: g.kind, parts: g.parts }]
    return []
  }),
)

const processActiveWhileWorking = computed(() =>
  hasActiveProcessWhileWorking({
    working: props.working,
    hasContent: processVisibleCount.value > 0,
    flatItems: processFlatItems.value.map((x) => ({ part: x.part })),
    processGroups: processHeaderGroups.value,
  }),
)

const processSettled = computed(() =>
  isProcessSettled({
    working: props.working,
    hasFinalResponse: hasFinalResponse.value,
    hasActiveProcess: processActiveWhileWorking.value,
  }),
)

const processHeaderState = computed(() =>
  resolveProcessHeaderState({
    working: props.working,
    hasContent: processVisibleCount.value > 0,
    flatItems: processFlatItems.value.map((x) => ({ part: x.part })),
    processGroups: processHeaderGroups.value,
    canCollapse: processSettled.value && !props.working,
    summaryLine: buildProcessCollapsedSummary(processFlatItems.value, props.assistantMessages, t),
    t,
  }),
)

function toolDefaultOpenFor(part: PartType) {
  return timelineToolDefaultOpen(part, timelineUx.value)
}
</script>
