import { describe, expect, test } from "vitest"

import type { SessionDataStore } from "../src/session/SessionDataContext"
import {
  isCompletedAskDeliverableGroup,
  isCompletedAwaitSurfaceDeliverableGroup,
  isDisplaySurfaceDeliverableGroup,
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

  test("isDisplaySurfaceDeliverableGroup skips invalid formId (stays in process viewport)", () => {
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
    expect(isDisplaySurfaceDeliverableGroup(entry, makeStore(), "s1")).toBe(false)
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
