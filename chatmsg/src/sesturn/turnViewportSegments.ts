import type { AssistantMessage, Part as PartType, ToolPart } from "../shared/sdk/client"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"
import { isProcessSettled } from "./turnProcessCollapse"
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
      prev.groups.push(...seg.groups)
      continue
    }
    out.push(
      seg.kind === "process"
        ? { kind: "process", key: seg.key, groups: [...seg.groups] }
        : { ...seg },
    )
  }
  return out
}

/** A2UI 表单常显段：不在其下方插入空「思考中」过程占位（等有真实 part 再切段） */
export function isSurfaceFormDeliverableSegment(segment: ViewportTimelineSegment): boolean {
  if (segment.kind !== "deliverable") return false
  const g = segment.group
  if (g.kind !== "part" || g.part.type !== "tool") return false
  const tool = (g.part as ToolPart).tool
  return tool === "display_surface" || tool === "await_surface"
}

/** 交互/交付之后智能体继续思考但尚无新 part：保留尾部空过程段以展示「思考中」 */
export function needsTrailingAwaitingProcessSegment(
  segments: ViewportTimelineSegment[],
  working: boolean,
): boolean {
  if (!working) return false
  if (segments.length === 0) return true
  const last = segments.at(-1)
  if (!last) return true
  // A2UI 表单已常显：勿在表单下闪空「推理过程」，后续步骤到达时会自然新开 process 段
  if (last.kind === "deliverable" && isSurfaceFormDeliverableSegment(last)) return false
  return last.kind === "deliverable" || last.kind === "action" || last.kind === "todos"
}

export function findLastProcessSegmentIndex(segments: ViewportTimelineSegment[]): number {
  for (let i = segments.length - 1; i >= 0; i--) {
    if (segments[i]?.kind === "process") return i
  }
  return -1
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
}): boolean {
  const lastProcessIdx = findLastProcessSegmentIndex(input.segments)
  if (input.segmentIndex < lastProcessIdx) return true
  if (input.segmentIndex !== lastProcessIdx) return true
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
  t: ProcessHeaderTranslator
}): ProcessHeaderState {
  const lastProcessIdx = findLastProcessSegmentIndex(input.segments)
  const isActiveSegment = input.segmentIndex === lastProcessIdx
  const summaryLine = input.hasLiveReasoning
    ? input.summaryLine
    : (input.snapshotSummaryLine ?? input.summaryLine)

  return resolveProcessHeaderState({
    working: isActiveSegment ? input.working : false,
    hasContent: input.hasContent,
    flatItems: input.flatItems.map((x) => ({ part: x.part })),
    processGroups: input.processGroups,
    canCollapse: input.processSettled && (!input.working || !isActiveSegment),
    summaryLine,
    t: input.t,
  })
}

export function isActiveProcessSegment(
  segmentIndex: number,
  segments: ViewportTimelineSegment[],
  working: boolean,
): boolean {
  if (!working) return false
  return segmentIndex === findLastProcessSegmentIndex(segments)
}
