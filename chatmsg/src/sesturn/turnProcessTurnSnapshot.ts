import { reactive } from "vue"
import type { AssistantMessage, Part as PartType, ReasoningPart } from "../shared/sdk/client"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import {
  buildProcessCollapsedSummary,
  computeTurnActivityStats,
  computeTurnTotalWallClockSeconds,
  hasTurnActivityProcess,
  isProcessSummaryEmptyLine,
  UI_HEADER_PROCESS_SUMMARY_OPTIONS,
  type TurnActivityStats,
} from "./turnActivitySummary"
import { isDurableProcessPart, type TimelineFlatItem } from "./turnProcessArchive"
import type { ViewportTimelineSegment } from "./turnViewportSegments"

export type TurnProcessSnapshot = {
  summaryLine: string
  reasoningSeconds: number
  processSeconds: number
  partIds: string[]
}

type Translator = (key: UiI18nKey, params?: UiI18nParams) => string

const snapshotsByUserTurn = reactive<Record<string, TurnProcessSnapshot>>({})

export function getTurnProcessSnapshot(userMessageId: string | undefined): TurnProcessSnapshot | undefined {
  if (!userMessageId) return undefined
  return snapshotsByUserTurn[userMessageId]
}

export function clearTurnProcessSnapshots(): void {
  for (const key of Object.keys(snapshotsByUserTurn)) {
    delete snapshotsByUserTurn[key]
  }
}

function isAssistantTurnComplete(messages: AssistantMessage[]): boolean {
  return messages.some((m) => typeof m.time?.completed === "number")
}

/**
 * 无 reasoning part 但已完成一步（step-start + 正文）的 synthetic 待办轮次也应保留折叠条。
 */
export function shouldCaptureTurnProcessSnapshot(
  flatItems: TimelineFlatItem[],
  assistantMessages: AssistantMessage[],
): boolean {
  if (flatItems.some((x) => isDurableProcessPart(x.part))) return true
  if (!isAssistantTurnComplete(assistantMessages) || flatItems.length === 0) return false
  return flatItems.some((x) => x.part.type === "step-start" || x.part.type === "text")
}

/** turn 结束后冻结过程摘要，避免后续压缩/reconcile 清掉 part 后折叠条消失 */
export function captureTurnProcessSnapshot(input: {
  userMessageId: string
  userMessageCreated?: unknown
  flatItems: TimelineFlatItem[]
  assistantMessages: AssistantMessage[]
  t: Translator
}): void {
  const { userMessageId, userMessageCreated, flatItems, assistantMessages, t } = input
  if (!userMessageId || !shouldCaptureTurnProcessSnapshot(flatItems, assistantMessages)) return

  const durable = flatItems.filter((x) => isDurableProcessPart(x.part))
  const stats = computeTurnActivityStats(flatItems, assistantMessages)
  const totalSeconds = computeTurnTotalWallClockSeconds(userMessageCreated, assistantMessages)
  const effectiveProcessSeconds = Math.max(stats.processSeconds, totalSeconds)
  if (!hasTurnActivityProcess(stats) && durable.length === 0 && effectiveProcessSeconds === 0) return

  const summaryLine = buildProcessCollapsedSummary(flatItems, assistantMessages, t, {
    userMessageCreated,
    ...UI_HEADER_PROCESS_SUMMARY_OPTIONS,
  })
  const existing = snapshotsByUserTurn[userMessageId]
  if (existing) {
    const newHasElapsed = !isProcessSummaryEmptyLine(summaryLine, t)
    const oldHasElapsed = !isProcessSummaryEmptyLine(existing.summaryLine, t)
    const summaryDegraded = !newHasElapsed && oldHasElapsed
    const durationDegraded = effectiveProcessSeconds < existing.processSeconds
    if (summaryDegraded || durationDegraded) return
    if (!newHasElapsed && !oldHasElapsed && effectiveProcessSeconds <= existing.processSeconds) return
  }

  snapshotsByUserTurn[userMessageId] = {
    summaryLine,
    reasoningSeconds: Math.max(existing?.reasoningSeconds ?? 0, stats.reasoningSeconds),
    processSeconds: Math.max(existing?.processSeconds ?? 0, effectiveProcessSeconds),
    partIds: durable.length > 0 ? durable.map((x) => x.part.id) : [`snapshot:${userMessageId}`],
  }
}

/** 快照兜底：store 中 part 已被物理删除时仍返回占位 flat item 供摘要统计 */
export function flatItemsWithSnapshotFallback(
  live: TimelineFlatItem[],
  userMessageId: string | undefined,
  assistantMessages: AssistantMessage[],
  allFlatItems?: TimelineFlatItem[],
  userMessageCreated?: unknown,
): TimelineFlatItem[] {
  if (live.length > 0 || !userMessageId) return live

  const snap = getTurnProcessSnapshot(userMessageId)
  const flatForCapture = allFlatItems ?? live
  if (!snap && !shouldCaptureTurnProcessSnapshot(flatForCapture, assistantMessages)) return live

  const stats: TurnActivityStats = snap
    ? {
        planSteps: 0,
        filesRead: 0,
        filesCreated: 0,
        filesEdited: 0,
        commandsRun: 0,
        skillCalls: 0,
        questionsAnswered: 0,
        reasoningSeconds: snap.reasoningSeconds,
        processSeconds: snap.processSeconds,
      }
    : computeTurnActivityStats(flatForCapture, assistantMessages)
  if (!snap && !hasTurnActivityProcess(stats)) return live

  const msg = assistantMessages.at(-1)
  if (!msg) return live

  const totalSeconds = computeTurnTotalWallClockSeconds(userMessageCreated, assistantMessages)
  const durationMs = Math.max(
    1000,
    (stats.processSeconds > 0
      ? stats.processSeconds
      : totalSeconds > 0
        ? totalSeconds
        : stats.reasoningSeconds) * 1000,
  )

  const placeholder: ReasoningPart = {
    id: snap?.partIds[0] ?? `snapshot:${userMessageId}`,
    type: "reasoning",
    sessionID: msg.sessionID,
    messageID: msg.id,
    text: "",
    time: {
      start: 0,
      end: durationMs,
    },
  }

  return [{ messageID: msg.id, message: msg, part: placeholder }]
}

/**
 * 无 reasoning/tool 过程 part 的 turn（如 synthetic 待办仅输出正文）在 viewport 路由后可能没有 process 段，
 * 需补一条空过程段以挂载「推理过程」折叠条。
 */
export function ensureProcessSegmentForSettledTurn(
  segments: ViewportTimelineSegment[],
  input: {
    userMessageId: string | undefined
    flatItems: TimelineFlatItem[]
    assistantMessages: AssistantMessage[]
    working: boolean
  },
): ViewportTimelineSegment[] {
  if (input.working) return segments
  if (segments.some((s) => s.kind === "process")) return segments
  if (!input.userMessageId) return segments

  const snap = getTurnProcessSnapshot(input.userMessageId)
  const shouldShow =
    !!snap || shouldCaptureTurnProcessSnapshot(input.flatItems, input.assistantMessages)
  if (!shouldShow) return segments

  return [
    {
      kind: "process",
      key: `process:snapshot:${input.userMessageId}`,
      groups: [],
    },
    ...segments,
  ]
}
