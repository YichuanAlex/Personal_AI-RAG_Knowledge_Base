import { describe, expect, test } from "vitest"

import type { SessionDataStore } from "../src/session/SessionDataContext"
import { isTimelineDeliverableGroup } from "../src/sesturn/turnDeliverables"
import { isPendingActionGroup } from "../src/sesturn/turnProcessInteraction"
import {
  buildViewportTimelineSegments,
  coalesceAdjacentProcessSegments,
  findLastProcessSegmentIndex,
  isProcessSegmentSettled,
  needsTrailingAwaitingProcessSegment,
} from "../src/sesturn/turnViewportSegments"
import type { ToolPart } from "../src/shared/sdk/client"
import type { TimelineGroupEntry } from "../src/sesturn/TimelineGroupEntriesView"

function makeStore(overrides: Partial<SessionDataStore> = {}): SessionDataStore {
  return {
    session_status: {},
    message: {},
    part: {},
    ...overrides,
  } as SessionDataStore
}

function toolGroup(tool: string, id: string, status: string, callID?: string): TimelineGroupEntry {
  const part = {
    id,
    type: "tool",
    tool,
    callID: callID ?? id,
    state: { status },
  } as ToolPart
  return {
    kind: "part",
    key: `part:m1:${id}`,
    messageID: "m1",
    message: { id: "m1", sessionID: "s1" },
    part,
  } as TimelineGroupEntry
}

function reasoningGroup(id: string): TimelineGroupEntry {
  return {
    kind: "part",
    key: `part:m1:${id}`,
    messageID: "m1",
    message: { id: "m1", sessionID: "s1" },
    part: { id, type: "reasoning", text: "thinking" },
  } as TimelineGroupEntry
}

const store = makeStore()

function classify(groups: TimelineGroupEntry[]) {
  const sid = "s1"
  return {
    isResponseGroup: () => false,
    isPendingActionEntry: (g: TimelineGroupEntry) => isPendingActionGroup(g, store, sid),
    isDeliverableEntry: (g: TimelineGroupEntry) => isTimelineDeliverableGroup(g, store, sid),
    isTodoPanelEntry: (g: TimelineGroupEntry) =>
      g.kind === "part" && g.part.type === "tool" && (g.part as ToolPart).tool === "todo_add",
    isVisibleTodoEntry: () => true,
  }
}

describe("turnViewportSegments", () => {
  test("splits process and deliverable in chronological order", () => {
    const groups = [
      reasoningGroup("r1"),
      toolGroup("read", "t1", "completed"),
      toolGroup("await_surface", "s1", "completed", "c1"),
      reasoningGroup("r2"),
      toolGroup("bash", "t2", "completed"),
    ]
    const segments = buildViewportTimelineSegments(groups, classify(groups))
    expect(segments.map((s) => s.kind)).toEqual([
      "process",
      "deliverable",
      "process",
    ])
    expect(segments[0]?.kind === "process" && segments[0].groups).toHaveLength(2)
    expect(segments[1]?.kind === "deliverable" && segments[1].group.part.id).toBe("s1")
    expect(segments[2]?.kind === "process" && segments[2].groups).toHaveLength(2)
  })

  test("pending await_surface goes to deliverable segment (not action)", () => {
    const groups = [
      reasoningGroup("r1"),
      toolGroup("await_surface", "s1", "running", "c1"),
    ]
    const segments = buildViewportTimelineSegments(groups, classify(groups))
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable"])
  })

  test("pending await_surface with surface store goes to deliverable not action", () => {
    const storeWithSurface = makeStore({
      surface: {
        s1: [{
          id: "sur1",
          sessionID: "s1",
          surfaceId: "4.排班确认",
          tool: { messageID: "m1", callID: "c1" },
        }],
      },
    })
    const classifyWithSurface = (groups: TimelineGroupEntry[]) => ({
      isResponseGroup: () => false,
      isPendingActionEntry: (g: TimelineGroupEntry) => isPendingActionGroup(g, storeWithSurface, "s1"),
      isDeliverableEntry: (g: TimelineGroupEntry) => isTimelineDeliverableGroup(g, storeWithSurface, "s1"),
      isTodoPanelEntry: (g: TimelineGroupEntry) =>
        g.kind === "part" && g.part.type === "tool" && (g.part as ToolPart).tool === "todo_add",
      isVisibleTodoEntry: () => true,
    })
    const groups = [
      reasoningGroup("r1"),
      toolGroup("await_surface", "s1", "running", "c1"),
    ]
    const segments = buildViewportTimelineSegments(groups, classifyWithSurface(groups))
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable"])
    expect(segments.some((s) => s.kind === "action")).toBe(false)
  })

  test("needsTrailingAwaitingProcessSegment after surface deliverable while working", () => {
    const segments = buildViewportTimelineSegments(
      [reasoningGroup("r1"), toolGroup("await_surface", "s1", "completed", "c1")],
      classify([]),
      { working: true },
    )
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable"])
  })

  test("needsTrailingAwaitingProcessSegment after display_surface while working", () => {
    const segments = buildViewportTimelineSegments(
      [reasoningGroup("r1"), toolGroup("display_surface", "d1", "running")],
      classify([]),
      { working: true },
    )
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable"])
    expect(needsTrailingAwaitingProcessSegment(segments, true)).toBe(false)
  })

  test("needsTrailingAwaitingProcessSegment after non-surface deliverable while working", () => {
    const segments = buildViewportTimelineSegments(
      [reasoningGroup("r1"), toolGroup("ask_question", "q1", "completed", "c1")],
      classify([]),
      { working: true },
    )
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable", "process"])
    expect(segments[2]?.kind === "process" && segments[2].groups).toHaveLength(0)
  })

  test("historical process segment is settled while last segment is active", () => {
    const segments = buildViewportTimelineSegments(
      [
        reasoningGroup("r1"),
        toolGroup("await_surface", "s1", "completed", "c1"),
        reasoningGroup("r2"),
      ],
      classify([]),
    )
    expect(findLastProcessSegmentIndex(segments)).toBe(2)
    expect(
      isProcessSegmentSettled({
        segmentIndex: 0,
        segments,
        working: true,
        hasActiveProcess: true,
        hasFinalResponse: false,
      }),
    ).toBe(true)
    expect(
      isProcessSegmentSettled({
        segmentIndex: 2,
        segments,
        working: true,
        hasActiveProcess: true,
        hasFinalResponse: false,
      }),
    ).toBe(false)
  })

  test("empty groups while working yields awaiting process segment", () => {
    const segments = buildViewportTimelineSegments([], classify([]), { working: true })
    expect(segments).toHaveLength(1)
    expect(segments[0]?.kind).toBe("process")
    expect(needsTrailingAwaitingProcessSegment([], true)).toBe(true)
  })

  test("running display_surface goes to deliverable not process", () => {
    const groups = [
      reasoningGroup("r1"),
      toolGroup("display_surface", "d1", "running"),
    ]
    const segments = buildViewportTimelineSegments(groups, classify(groups))
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable"])
  })

  test("display_surface with pending surface store goes to deliverable not action or process", () => {
    const storeWithSurface = makeStore({
      surface: {
        s1: [{
          id: "sur1",
          sessionID: "s1",
          surfaceId: "4.排班确认",
          tool: { messageID: "m1", callID: "d1" },
        }],
      },
    })
    const classifyWithSurface = (groups: TimelineGroupEntry[]) => ({
      isResponseGroup: () => false,
      isPendingActionEntry: (g: TimelineGroupEntry) => isPendingActionGroup(g, storeWithSurface, "s1"),
      isDeliverableEntry: (g: TimelineGroupEntry) => isTimelineDeliverableGroup(g, storeWithSurface, "s1"),
      isTodoPanelEntry: (g: TimelineGroupEntry) =>
        g.kind === "part" && g.part.type === "tool" && (g.part as ToolPart).tool === "todo_add",
      isVisibleTodoEntry: () => true,
    })
    const groups = [
      reasoningGroup("r1"),
      toolGroup("display_surface", "d1", "completed", "d1"),
    ]
    const segments = buildViewportTimelineSegments(groups, classifyWithSurface(groups))
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable"])
    expect(segments.some((s) => s.kind === "action")).toBe(false)
  })

  test("coalesceAdjacentProcessSegments merges back-to-back process chunks", () => {
    const g = reasoningGroup("r1")
    const merged = coalesceAdjacentProcessSegments([
      { kind: "process", key: "p0", groups: [g] },
      { kind: "process", key: "p1", groups: [reasoningGroup("r2")] },
    ])
    expect(merged).toHaveLength(1)
    expect(merged[0]?.kind === "process" && merged[0].groups).toHaveLength(2)
  })
})
