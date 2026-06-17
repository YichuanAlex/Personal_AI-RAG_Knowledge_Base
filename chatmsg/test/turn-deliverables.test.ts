import { describe, expect, test } from "vitest"

import type { SessionDataStore } from "../src/session/SessionDataContext"
import {
  isCompletedAskDeliverableGroup,
  isAwaitSurfaceFormDeliverableGroup,
  isCompletedAwaitSurfaceDeliverableGroup,
  isDisplaySurfaceDeliverableGroup,
  isInteractBridgeTextGroup,
  isTimelineDeliverableGroup,
  resolveToolPartMetadata,
} from "../src/sesturn/turnDeliverables"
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

function askEntry(status: string, callID = "c1"): TimelineGroupEntry {
  const part = {
    id: "p1",
    type: "tool",
    tool: "ask_question",
    callID,
    state: { status },
  } as ToolPart
  return {
    kind: "part",
    key: "part:m1:p1",
    messageID: "m1",
    message: { id: "m1", sessionID: "s1" },
    part,
  } as TimelineGroupEntry
}

describe("turnDeliverables", () => {
  test("isCompletedAskDeliverableGroup promotes completed ask to main timeline", () => {
    const entry = askEntry("completed")
    expect(isCompletedAskDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("isCompletedAskDeliverableGroup keeps pending ask in interaction zone", () => {
    const entry = askEntry("pending")
    expect(isCompletedAskDeliverableGroup(entry, makeStore(), "s1")).toBe(false)
  })

  test("isCompletedAskDeliverableGroup keeps running ask in interaction zone", () => {
    const entry = askEntry("running")
    expect(isCompletedAskDeliverableGroup(entry, makeStore(), "s1")).toBe(false)
  })

  test("isCompletedAskDeliverableGroup keeps store pending question in interaction zone", () => {
    const entry = askEntry("completed")
    const store = makeStore({
      question: {
        s1: [{ id: "q1", sessionID: "s1", questions: [], tool: { messageID: "m1", callID: "c1" } }],
      },
    })
    expect(isCompletedAskDeliverableGroup(entry, store, "s1")).toBe(false)
  })

  test("isCompletedAskDeliverableGroup ignores non-ask tools", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p2",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p2",
        type: "tool",
        tool: "await_surface",
        callID: "c2",
        state: { status: "completed" },
      } as ToolPart,
    } as TimelineGroupEntry
    expect(isCompletedAskDeliverableGroup(entry, makeStore(), "s1")).toBe(false)
  })

  test("isDisplaySurfaceDeliverableGroup promotes completed display_surface", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p3",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p3",
        type: "tool",
        tool: "display_surface",
        callID: "c3",
        state: { status: "completed" },
      } as ToolPart,
    } as TimelineGroupEntry
    expect(isDisplaySurfaceDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("isDisplaySurfaceDeliverableGroup accepts redirectedMode display on completed tool", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p4",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p4",
        type: "tool",
        tool: "await_surface",
        callID: "c4",
        metadata: { redirectedMode: "display" },
        state: { status: "completed" },
      } as ToolPart,
    } as TimelineGroupEntry
    expect(isDisplaySurfaceDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("isDisplaySurfaceDeliverableGroup reads redirectedMode from state.metadata", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p4b",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p4b",
        type: "tool",
        tool: "await_surface",
        callID: "c4b",
        state: {
          status: "completed",
          metadata: { redirectedMode: "display" },
        },
      } as ToolPart,
    } as TimelineGroupEntry
    expect(isDisplaySurfaceDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("isDisplaySurfaceDeliverableGroup promotes running display_surface to deliverable", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p3r",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p3r",
        type: "tool",
        tool: "display_surface",
        callID: "c3r",
        state: { status: "running" },
      } as ToolPart,
    } as TimelineGroupEntry
    expect(isDisplaySurfaceDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("isDisplaySurfaceDeliverableGroup promotes invalid formId to deliverable for visible error", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p7",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p7",
        type: "tool",
        tool: "display_surface",
        input: { formId: "unknown" },
        state: { status: "completed" },
      } as ToolPart,
    } as TimelineGroupEntry
    expect(isDisplaySurfaceDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("isDisplaySurfaceDeliverableGroup accepts input.mode display on await_surface", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p8",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p8",
        type: "tool",
        tool: "await_surface",
        callID: "c8",
        state: {
          status: "completed",
          input: { mode: "display", formId: "4.排班确认" },
        },
      } as ToolPart,
    } as TimelineGroupEntry
    expect(isDisplaySurfaceDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("isDisplaySurfaceDeliverableGroup promotes display_surface even with pending surface request in store", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p9",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p9",
        type: "tool",
        tool: "display_surface",
        callID: "c9",
        state: { status: "completed" },
      } as ToolPart,
    } as TimelineGroupEntry
    const store = makeStore({
      surface: {
        s1: [{
          id: "sur1",
          sessionID: "s1",
          surfaceId: "4.排班确认",
          tool: { messageID: "m1", callID: "c9" },
        }],
      },
    })
    expect(isDisplaySurfaceDeliverableGroup(entry, store, "s1")).toBe(true)
    expect(isTimelineDeliverableGroup(entry, store, "s1")).toBe(true)
  })

  test("isAwaitSurfaceFormDeliverableGroup promotes pending blocking await_surface", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p6p",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p6p",
        type: "tool",
        tool: "await_surface",
        callID: "c6p",
        state: { status: "running" },
      } as ToolPart,
    } as TimelineGroupEntry
    const store = makeStore({
      surface: {
        s1: [{ id: "sf1", sessionID: "s1", tool: { callID: "c6p" } }],
      },
    })
    expect(isAwaitSurfaceFormDeliverableGroup(entry, store, "s1")).toBe(true)
    expect(isTimelineDeliverableGroup(entry, store, "s1")).toBe(true)
  })

  test("isCompletedAwaitSurfaceDeliverableGroup promotes completed blocking await_surface", () => {
    const entry = {
      kind: "part",
      key: "part:m1:p6",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p6",
        type: "tool",
        tool: "await_surface",
        callID: "c6",
        state: { status: "completed" },
      } as ToolPart,
    } as TimelineGroupEntry
    expect(isCompletedAwaitSurfaceDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("resolveToolPartMetadata merges part and state metadata", () => {
    const tp = {
      id: "p",
      type: "tool",
      tool: "await_surface",
      metadata: { header: "h1" },
      state: { status: "completed", metadata: { redirectedMode: "display" } },
    } as ToolPart
    expect(resolveToolPartMetadata(tp)).toMatchObject({
      header: "h1",
      redirectedMode: "display",
    })
  })

  test("isInteractBridgeTextGroup promotes afterSurfaceInteract text to deliverable timeline", () => {
    const entry = {
      kind: "part",
      key: "part:m1:t1",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "t1",
        type: "text",
        text: "表单后总结",
        metadata: { afterSurfaceInteract: true, segment: "response" },
      },
    } as TimelineGroupEntry
    expect(isInteractBridgeTextGroup(entry)).toBe(true)
    expect(isTimelineDeliverableGroup(entry, makeStore(), "s1")).toBe(true)
  })

  test("isTimelineDeliverableGroup unions ask and display_surface", () => {
    const ask = askEntry("completed")
    const display = {
      kind: "part",
      key: "part:m1:p5",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part: {
        id: "p5",
        type: "tool",
        tool: "display_surface",
        state: { status: "completed" },
      } as ToolPart,
    } as TimelineGroupEntry
    const store = makeStore()
    expect(isTimelineDeliverableGroup(ask, store, "s1")).toBe(true)
    expect(isTimelineDeliverableGroup(display, store, "s1")).toBe(true)
  })
})
