import type { AssistantMessage, Part as PartType, ToolPart } from "../shared/sdk/client"
import type { SessionCompactPhase } from "../session/SessionDataContext"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"
import { isInteractBridgeTextGroup } from "./turnDeliverables"
import { isProcessSettled } from "./turnProcessCollapse"
import { isProcessSummaryEmptyLine } from "./turnActivitySummary"
import {
  hasActiveProcessWhileWorking,
  resolveProcessHeaderState,
  type ProcessHeaderState,
  type ProcessHeaderTranslator,
} from "./turnProcessHeader"
import type { ContextToolPart } from "./PartUtils"

export type ViewportTimelineSegment =
  | { kind: "process"; key: string; groups: TimelineGroupEntry[] }
  | { kind: "todos"; key: string; group: TimelineGroupEntry }
  | { kind: "deliverable"; key: string; group: TimelineGroupEntry }
  | { kind: "action"; key: string; group: TimelineGroupEntry }

export type ViewportSegmentClassifier = {
  isResponseGroup: (g: TimelineGroupEntry) => boolean
  isPendingActionEntry: (g: TimelineGroupEntry) => boolean
  isDeliverableEntry: (g: TimelineGroupEntry) => boolean
  isTodoPanelEntry: (g: TimelineGroupEntry) => boolean
  isVisibleTodoEntry: (g: TimelineGroupEntry) => boolean
}

type TimelineFlatItem = {
  messageID: string
  message: AssistantMessage
  part: PartType
}

export function buildViewportTimelineSegments(
  groups: TimelineGroupEntry[],
  classify: ViewportSegmentClassifier,
  options?: { working?: boolean },
): ViewportTimelineSegment[] {
  const segments: ViewportTimelineSegment[] = []
  let processBuf: TimelineGroupEntry[] = []
  let processIndex = 0

  const flushProcess = () => {
    if (processBuf.length === 0) return
    segments.push({
      kind: "process",
      key: `process:${processIndex}:${processBuf[0]?.key ?? processIndex}`,
      groups: [...processBuf],
    })
    processIndex++
    processBuf = []
  }

  for (const g of groups) {
    if (classify.isResponseGroup(g)) continue
    if (classify.isTodoPanelEntry(g)) {
      if (!classify.isVisibleTodoEntry(g)) continue
      flushProcess()
      segments.push({ kind: "todos", key: g.key, group: g })
      continue
    }
    if (classify.isDeliverableEntry(g)) {
      flushProcess()
      segments.push({ kind: "deliverable", key: g.key, group: g })
      continue
    }
    if (classify.isPendingActionEntry(g)) {
      flushProcess()
      segments.push({ kind: "action", key: g.key, group: g })
      continue
    }
    processBuf.push(g)
    if (isPlanExitGroupEntry(g)) flushProcess()
  }
  flushProcess()

  if (needsTrailingAwaitingProcessSegment(segments, options?.working ?? false)) {
    segments.push({
      kind: "process",
      key: `process:${processIndex}:awaiting`,
      groups: [],
    })
  }

  return coalesceAdjacentProcessSegments(segments)
}

/** 连续 process 段合并为单条「推理过程」视口（plan_enter 等多阶段 turn） */
export function coalesceAdjacentProcessSegments(
  segments: ViewportTimelineSegment[],
): ViewportTimelineSegment[] {
  const out: ViewportTimelineSegment[] = []
  for (const seg of segments) {
    if (seg.kind === "process" && out.at(-1)?.kind === "process") {
      const prev = out[out.length - 1] as Extract<ViewportTimelineSegment, { kind: "process" }>
      if (!processSegmentEndsWithPlanExit(prev)) {
        prev.groups.push(...seg.groups)
        continue
      }
    }
    out.push(
      seg.kind === "process"
        ? { kind: "process", key: seg.key, groups: [...seg.groups] }
        : { ...seg },
    )
  }
  return out
}

const INTERACTION_FORM_DELIVERABLE_TOOLS = new Set([
  "display_surface",
  "await_surface",
  "ask_question",
  "question",
])

/** A2UI / ask 表单常显段：不在其下方插入空「思考中」过程占位（等有真实 part 再切段） */
export function isSurfaceFormDeliverableSegment(segment: ViewportTimelineSegment): boolean {
  if (segment.kind !== "deliverable") return false
  const g = segment.group
  if (g.kind !== "part" || g.part.type !== "tool") return false
  const tool = (g.part as ToolPart).tool
  return INTERACTION_FORM_DELIVERABLE_TOOLS.has(tool)
}

/**
 * 交互类 deliverable（表单 / 填表后桥接语）：流式续跑时不插空 process 占位。
 */
export function isInteractionDeliverableSegment(segment: ViewportTimelineSegment): boolean {
  if (segment.kind !== "deliverable") return false
  if (isSurfaceFormDeliverableSegment(segment)) return true
  return isInteractBridgeTextGroup(segment.group)
}

/**
 * 交付/待办之后智能体继续思考但尚无新 part：保留尾部空过程段以展示「思考中」。
 * pending action（待填 ask 等）不在此列：用户在交互，勿在表单下方闪空「推理过程」。
 */
export function needsTrailingAwaitingProcessSegment(
  segments: ViewportTimelineSegment[],
  working: boolean,
): boolean {
  if (!working) return false
  if (segments.length === 0) return true
  const last = segments.at(-1)
  if (!last) return true
  // 交互常显区（A2UI / ask / 填表后桥接语）：勿在其下闪空「推理过程」
  if (last.kind === "deliverable" && isInteractionDeliverableSegment(last)) return false
  return last.kind === "deliverable" || last.kind === "todos"
}

export function findLastProcessSegmentIndex(segments: ViewportTimelineSegment[]): number {
  for (let i = segments.length - 1; i >= 0; i--) {
    if (segments[i]?.kind === "process") return i
  }
  return -1
}

/**
 * 过程段之后是否已有 ask/A2UI 等交互常显区（应收起推理面板让出空间）。
 * 待办 todos 段不在此列：过渡语仍在过程区内，收起会显得文案突然消失。
 */
export function hasInteractionSegmentsAfter(
  segments: ViewportTimelineSegment[],
  processSegmentIndex: number,
): boolean {
  for (let i = processSegmentIndex + 1; i < segments.length; i++) {
    const kind = segments[i]?.kind
    if (kind === "deliverable" || kind === "action") return true
  }
  return false
}

function isPlanExitGroupEntry(g: TimelineGroupEntry): boolean {
  return g.kind === "part" && g.part.type === "tool" && (g.part as ToolPart).tool === "plan_exit"
}

/** 过程段是否以 plan_exit 结束（规划/build 分界，禁止与下一段 process 合并） */
export function processSegmentEndsWithPlanExit(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
): boolean {
  for (let i = seg.groups.length - 1; i >= 0; i--) {
    const g = seg.groups[i]
    if (isPlanExitGroupEntry(g)) return true
    if (g.kind === "part" && g.part.type === "tool") return false
  }
  return false
}

/**
 * plan_exit 已完成且段内尚无 build 阶段 reasoning/工具：整轮仍在续跑但规划过程应收起。
 * 刷新后 session idle、待办尚未执行时亦适用。
 */
export function processSegmentPlanHandoffSettled(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
): boolean {
  let planExitIdx = -1
  for (let i = 0; i < seg.groups.length; i++) {
    const g = seg.groups[i]
    if (g.kind === "part" && isPlanExitGroupEntry(g) && (g.part as ToolPart).state?.status === "completed") {
      planExitIdx = i
    }
  }
  if (planExitIdx < 0) return false
  for (let i = planExitIdx + 1; i < seg.groups.length; i++) {
    const g = seg.groups[i]
    if (g.kind === "context" || g.kind === "mcp") return false
    if (g.kind !== "part") continue
    if (g.part.type === "text" && !g.part.text?.trim()) continue
    if (g.part.type === "reasoning" || g.part.type === "tool") return false
  }
  return true
}

/** 过程段内是否已有 reasoning / 工具步骤（相对空「思考中」占位） */
export function processSegmentHasStepContent(
  seg: Extract<ViewportTimelineSegment, { kind: "process" }>,
): boolean {
  for (const g of seg.groups) {
    if (g.kind === "context" || g.kind === "mcp") return true
    if (g.kind !== "part") continue
    const t = g.part.type
    if (t === "reasoning" || t === "tool") return true
  }
  return false
}

/**
 * 较早的过程段是否应收起：后续待办已开始执行，或后面出现了新的推理/工具过程。
 * 仅 todos + 空占位时仍保持展开（规划过渡语可见）。
 */
export function shouldSettleHistoricalProcessSegment(input: {
  segments: ViewportTimelineSegment[]
  segmentIndex: number
  lastProcessIdx: number
  turnWorking: boolean
  todoBatchExecuting?: boolean
  /** 最后一段过程区是否为当前活跃段（下方「思考中/处理中」） */
  subsequentProcessActive?: boolean
}): boolean {
  if (input.segmentIndex >= input.lastProcessIdx) return false
  if (hasInteractionSegmentsAfter(input.segments, input.segmentIndex)) return true
  if (input.todoBatchExecuting) return true

  const lastSeg = input.segments[input.lastProcessIdx]
  if (
    input.subsequentProcessActive &&
    lastSeg?.kind === "process" &&
    processSegmentHasStepContent(lastSeg)
  ) {
    return true
  }

  for (let i = input.segmentIndex + 1; i < input.lastProcessIdx; i++) {
    const seg = input.segments[i]
    if (seg?.kind === "process" && processSegmentHasStepContent(seg)) return true
  }

  if (!input.turnWorking) return true
  return false
}

export function collectProcessSegmentPartIds(groups: TimelineGroupEntry[]): Set<string> {
  const keys = new Set<string>()
  for (const g of groups) {
    if (g.kind === "part") keys.add(g.part.id)
    else for (const x of g.parts) keys.add(x.part.id)
  }
  return keys
}

export function flatItemsForProcessGroups(
  groups: TimelineGroupEntry[],
  allFlatItems: TimelineFlatItem[],
): TimelineFlatItem[] {
  const keys = collectProcessSegmentPartIds(groups)
  return allFlatItems.filter((x) => keys.has(x.part.id))
}

export function processHeaderGroupsFromSegment(
  groups: TimelineGroupEntry[],
): Array<{ kind: "context" | "mcp"; parts: { part: ContextToolPart }[] }> {
  return groups.flatMap((g) => {
    if (g.kind === "context" || g.kind === "mcp") return [{ kind: g.kind, parts: g.parts }]
    return []
  })
}

export function isProcessSegmentSettled(input: {
  segmentIndex: number
  segments: ViewportTimelineSegment[]
  working: boolean
  hasActiveProcess: boolean
  hasFinalResponse: boolean
  todoBatchExecuting?: boolean
  subsequentProcessActive?: boolean
}): boolean {
  const lastProcessIdx = findLastProcessSegmentIndex(input.segments)
  if (input.segmentIndex < lastProcessIdx) {
    return shouldSettleHistoricalProcessSegment({
      segments: input.segments,
      segmentIndex: input.segmentIndex,
      lastProcessIdx,
      turnWorking: input.working,
      todoBatchExecuting: input.todoBatchExecuting,
      subsequentProcessActive: input.subsequentProcessActive,
    })
  }
  if (input.segmentIndex !== lastProcessIdx) return true

  const lastSeg = input.segments[lastProcessIdx]
  if (lastSeg?.kind === "process" && processSegmentPlanHandoffSettled(lastSeg)) {
    return true
  }

  if (
    hasInteractionSegmentsAfter(input.segments, input.segmentIndex) &&
    !input.hasActiveProcess
  ) {
    return true
  }
  return isProcessSettled({
    working: input.working,
    hasFinalResponse: input.hasFinalResponse,
    hasActiveProcess: input.hasActiveProcess,
  })
}

export function resolveProcessSegmentHeaderState(input: {
  segmentIndex: number
  segments: ViewportTimelineSegment[]
  working: boolean
  hasContent: boolean
  flatItems: TimelineFlatItem[]
  processGroups: ReturnType<typeof processHeaderGroupsFromSegment>
  processSettled: boolean
  summaryLine: string
  hasLiveReasoning: boolean
  snapshotSummaryLine?: string
  compactPhase?: SessionCompactPhase | null
  userMessageCreated?: unknown
  tick?: number
  assistantMessages: AssistantMessage[]
  allPartsByMessage?: Record<string, import("../shared/sdk/client").Part[] | undefined>
  t: ProcessHeaderTranslator
}): ProcessHeaderState {
  const lastProcessIdx = findLastProcessSegmentIndex(input.segments)
  const isActiveSegment = input.segmentIndex === lastProcessIdx
  let summaryLine = input.hasLiveReasoning
    ? input.summaryLine
    : (input.snapshotSummaryLine ?? input.summaryLine)
  if (
    !isProcessSummaryEmptyLine(input.summaryLine, input.t) &&
    isProcessSummaryEmptyLine(summaryLine, input.t)
  ) {
    summaryLine = input.summaryLine
  } else if (
    isProcessSummaryEmptyLine(summaryLine, input.t) &&
    input.snapshotSummaryLine &&
    !isProcessSummaryEmptyLine(input.snapshotSummaryLine, input.t)
  ) {
    summaryLine = input.snapshotSummaryLine
  }

  return resolveProcessHeaderState({
    working: isActiveSegment ? input.working : false,
    hasContent: input.hasContent,
    flatItems: input.flatItems.map((x) => ({ part: x.part })),
    processGroups: input.processGroups,
    canCollapse: input.processSettled && (!input.working || !isActiveSegment),
    summaryLine,
    processFlatItems: input.flatItems,
    assistantMessages: input.assistantMessages,
    allPartsByMessage: input.allPartsByMessage,
    compactPhase: isActiveSegment ? input.compactPhase : null,
    userMessageCreated: input.userMessageCreated,
    tick: input.tick,
    t: input.t,
  })
}

export function isActiveProcessSegment(
  segmentIndex: number,
  segments: ViewportTimelineSegment[],
  working: boolean,
): boolean {
  if (!working) return false
  const lastProcessIdx = findLastProcessSegmentIndex(segments)
  if (segmentIndex !== lastProcessIdx) return false
  if (hasInteractionSegmentsAfter(segments, segmentIndex)) return false
  return true
}
