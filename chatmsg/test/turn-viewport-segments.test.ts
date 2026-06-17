import { describe, expect, test } from "vitest"

import type { SessionDataStore } from "../src/session/SessionDataContext"
import { isTimelineDeliverableGroup } from "../src/sesturn/turnDeliverables"
import { isPendingActionGroup } from "../src/sesturn/turnProcessInteraction"
import {
  buildViewportTimelineSegments,
  coalesceAdjacentProcessSegments,
  findLastProcessSegmentIndex,
  hasInteractionSegmentsAfter,
  isActiveProcessSegment,
  isProcessSegmentSettled,
  needsTrailingAwaitingProcessSegment,
  processSegmentEndsWithPlanExit,
  processSegmentPlanHandoffSettled,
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

function todoGroup(id: string): TimelineGroupEntry {
  const part = {
    id,
    type: "tool",
    tool: "todo_add",
    callID: id,
    state: { status: "completed", input: { todos: "[]" } },
  } as ToolPart
  return {
    kind: "part",
    key: `part:m1:${id}`,
    messageID: "m1",
    message: { id: "m1", sessionID: "s1", agent: "build" },
    part,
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

  test("needsTrailingAwaitingProcessSegment after completed ask_question while working", () => {
    const segments = buildViewportTimelineSegments(
      [reasoningGroup("r1"), toolGroup("ask_question", "q1", "completed", "c1")],
      classify([]),
      { working: true },
    )
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable"])
    expect(needsTrailingAwaitingProcessSegment(segments, true)).toBe(false)
  })

  test("needsTrailingAwaitingProcessSegment after interact bridge text while working", () => {
    const bridge = {
      kind: "part",
      key: "part:m1:t-bridge",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "t-bridge",
        type: "text",
        text: "第一个表单已收到",
        metadata: { afterSurfaceInteract: true, segment: "response" },
      },
    } as TimelineGroupEntry
    const segments = buildViewportTimelineSegments(
      [
        reasoningGroup("r1"),
        toolGroup("ask_question", "q1", "completed", "c1"),
        bridge,
      ],
      classify([]),
      { working: true },
    )
    expect(segments.map((s) => s.kind)).toEqual(["process", "deliverable", "deliverable"])
    expect(needsTrailingAwaitingProcessSegment(segments, true)).toBe(false)
  })

  test("needsTrailingAwaitingProcessSegment after non-interaction deliverable while working", () => {
    const segments = [
      { kind: "process" as const, key: "p0", groups: [reasoningGroup("r1")] },
      {
        kind: "deliverable" as const,
        key: "d1",
        group: toolGroup("read", "t1", "completed"),
      },
    ]
    expect(needsTrailingAwaitingProcessSegment(segments, true)).toBe(true)
  })

  test("does not add trailing process after pending ask action while working", () => {
    const segments = buildViewportTimelineSegments(
      [reasoningGroup("r1"), toolGroup("ask_question", "q1", "running", "c1")],
      classify([]),
      { working: true },
    )
    expect(segments.map((s) => s.kind)).toEqual(["process", "action"])
    expect(needsTrailingAwaitingProcessSegment(segments, true)).toBe(false)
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

  test("interact bridge text stays between completed ask and next pending ask", () => {
    const bridge = {
      kind: "part",
      key: "part:m1:t-bridge",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "t-bridge",
        type: "text",
        text: "表单①已完成，现在调用第 2 个表单",
        metadata: { afterSurfaceInteract: true, segment: "response" },
      },
    } as TimelineGroupEntry
    const groups = [
      reasoningGroup("r1"),
      toolGroup("ask_question", "q1", "completed", "c1"),
      bridge,
      toolGroup("ask_question", "q2", "running", "c2"),
    ]
    const segments = buildViewportTimelineSegments(groups, classify(groups))
    expect(segments.map((s) => s.kind)).toEqual([
      "process",
      "deliverable",
      "deliverable",
      "action",
    ])
    expect(segments[1]?.kind === "deliverable" && segments[1].group.part.id).toBe("q1")
    expect(segments[2]?.kind === "deliverable" && segments[2].group.part.id).toBe("t-bridge")
    expect(segments[3]?.kind === "action" && segments[3].group.part.id).toBe("q2")
  })

  test("process segment settles when deliverable segments follow", () => {
    const segments = buildViewportTimelineSegments(
      [
        reasoningGroup("r1"),
        toolGroup("ask_question", "q1", "completed", "c1"),
      ],
      classify([]),
      { working: true },
    )
    expect(
      isProcessSegmentSettled({
        segmentIndex: 0,
        segments,
        working: true,
        hasActiveProcess: false,
        hasFinalResponse: false,
      }),
    ).toBe(true)
  })

  test("active process segment false when deliverables already visible below", () => {
    const segments = buildViewportTimelineSegments(
      [reasoningGroup("r1"), toolGroup("ask_question", "q1", "running", "c1")],
      classify([]),
      { working: true },
    )
    expect(isActiveProcessSegment(0, segments, true)).toBe(false)
  })

  test("process segment unsettled during plan handoff gap with coalesced process", () => {
    const segments = buildViewportTimelineSegments(
      [reasoningGroup("r1"), toolGroup("plan_enter", "pe1", "completed")],
      classify([]),
      { working: false },
    )
    expect(
      isProcessSegmentSettled({
        segmentIndex: 0,
        segments,
        working: true,
        hasActiveProcess: false,
        hasFinalResponse: false,
      }),
    ).toBe(false)
  })

  test("historical process settles when later process segment has reasoning", () => {
    const segments = [
      { kind: "process" as const, key: "p0", groups: [reasoningGroup("r1")] },
      { kind: "todos" as const, key: "t1", group: todoGroup("todo1") },
      { kind: "process" as const, key: "p2", groups: [reasoningGroup("r2")] },
    ]
    expect(
      isProcessSegmentSettled({
        segmentIndex: 0,
        segments,
        working: true,
        hasActiveProcess: true,
        hasFinalResponse: false,
        subsequentProcessActive: true,
      }),
    ).toBe(true)
  })

  test("historical process settles when todo batch execution starts", () => {
    const segments = [
      { kind: "process" as const, key: "p0", groups: [reasoningGroup("r1")] },
      { kind: "todos" as const, key: "t1", group: todoGroup("todo1") },
      { kind: "process" as const, key: "p2:awaiting", groups: [] },
    ]
    expect(
      isProcessSegmentSettled({
        segmentIndex: 0,
        segments,
        working: true,
        hasActiveProcess: true,
        hasFinalResponse: false,
        todoBatchExecuting: true,
      }),
    ).toBe(true)
  })

  test("process segment stays active when only todos segment follows", () => {
    const segments = buildViewportTimelineSegments(
      [reasoningGroup("r1"), todoGroup("todo1")],
      classify([]),
      { working: true },
    )
    expect(segments[0]?.kind).toBe("process")
    expect(segments.some((s) => s.kind === "todos")).toBe(true)
    expect(hasInteractionSegmentsAfter(segments, 0)).toBe(false)
    expect(
      isProcessSegmentSettled({
        segmentIndex: 0,
        segments,
        working: true,
        hasActiveProcess: true,
        hasFinalResponse: false,
      }),
    ).toBe(false)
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

  test("coalesceAdjacentProcessSegments does not merge across plan_exit boundary", () => {
    const planSeg = {
      kind: "process" as const,
      key: "p0",
      groups: [reasoningGroup("r1"), toolGroup("plan_exit", "px", "completed")],
    }
    const buildSeg = {
      kind: "process" as const,
      key: "p1",
      groups: [reasoningGroup("r2")],
    }
    expect(processSegmentEndsWithPlanExit(planSeg)).toBe(true)
    const merged = coalesceAdjacentProcessSegments([planSeg, buildSeg])
    expect(merged).toHaveLength(2)
  })

  test("plan_exit splits build reasoning into separate process segment", () => {
    const groups = [
      reasoningGroup("r1"),
      toolGroup("plan_enter", "pe", "completed"),
      toolGroup("plan_exit", "px", "completed"),
      reasoningGroup("r2"),
    ]
    const segments = buildViewportTimelineSegments(groups, classify(groups), { working: true })
    const processSegs = segments.filter((s) => s.kind === "process")
    expect(processSegs).toHaveLength(2)
    expect(processSegs[0]?.kind === "process" && processSegmentEndsWithPlanExit(processSegs[0])).toBe(true)
  })

  test("plan handoff segment is settled while turn still streaming before build starts", () => {
    const seg = {
      kind: "process" as const,
      key: "p0",
      groups: [
        reasoningGroup("r1"),
        toolGroup("todo_add", "t1", "completed"),
        toolGroup("plan_exit", "px", "completed"),
      ],
    }
    expect(processSegmentPlanHandoffSettled(seg)).toBe(true)
    expect(
      isProcessSegmentSettled({
        segmentIndex: 0,
        segments: [seg],
        working: true,
        hasActiveProcess: true,
        hasFinalResponse: false,
      }),
    ).toBe(true)
  })
})
