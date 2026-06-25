import { describe, expect, test } from "vitest"

import type { SessionDataStore } from "../src/session/SessionDataContext"
import {
  hasActiveInteractiveToolInTurn,
  hasPendingInteraction,
  hasTurnPendingInteraction,
  isPendingActionGroup,
  isTurnAwaitingUserInput,
} from "../src/sesturn/turnProcessInteraction"
import { isTurnWallClockLive } from "../src/sesturn/turnTimeUtils"
import type { Part as PartType, ToolPart } from "../src/shared/sdk/client"
import type { TimelineGroupEntry } from "../src/sesturn/TimelineGroupEntriesView"

function makeStore(overrides: Partial<SessionDataStore> = {}): SessionDataStore {
  return {
    session_status: {},
    message: {},
    part: {},
    ...overrides,
  } as SessionDataStore
}

describe("turnProcessInteraction", () => {
  test("hasPendingInteraction is session-wide", () => {
    const store = makeStore({
      question: {
        s1: [{ id: "q1", sessionID: "s1", questions: [], tool: { messageID: "other-turn", callID: "c1" } }],
      },
    })
    expect(hasPendingInteraction(store, "s1")).toBe(true)
  })

  test("hasTurnPendingInteraction ignores other turns in same session", () => {
    const store = makeStore({
      question: {
        s1: [{ id: "q1", sessionID: "s1", questions: [], tool: { messageID: "other-turn", callID: "c1" } }],
      },
    })
    expect(hasTurnPendingInteraction(store, "s1", ["m-current"])).toBe(false)
  })

  test("hasTurnPendingInteraction detects current turn pending question", () => {
    const store = makeStore({
      question: {
        s1: [{ id: "q1", sessionID: "s1", questions: [], tool: { messageID: "m-current", callID: "c1" } }],
      },
    })
    expect(hasTurnPendingInteraction(store, "s1", ["m-current"])).toBe(true)
  })

  test("hasActiveInteractiveToolInTurn detects running interactive tool", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "ask_question",
      callID: "c1",
      state: { status: "running" },
    } as ToolPart
    expect(hasActiveInteractiveToolInTurn([{ part }])).toBe(true)
  })

  test("hasActiveInteractiveToolInTurn ignores completed interactive tool", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "ask_question",
      callID: "c1",
      state: { status: "completed" },
    } as ToolPart
    expect(hasActiveInteractiveToolInTurn([{ part }])).toBe(false)
  })

  test("hasActiveInteractiveToolInTurn ignores non-interactive running tool", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "skill",
      callID: "c1",
      state: { status: "running" },
    } as ToolPart
    expect(hasActiveInteractiveToolInTurn([{ part: part as PartType }])).toBe(false)
  })

  test("isTurnAwaitingUserInput true for running await_surface in turn", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "await_surface",
      callID: "c1",
      state: { status: "running" },
    } as ToolPart
    expect(
      isTurnAwaitingUserInput(makeStore(), "s1", ["m1"], [{ part }]),
    ).toBe(true)
  })

  test("isTurnAwaitingUserInput true when surface store pending for current turn", () => {
    const store = makeStore({
      surface: {
        s1: [{ id: "sf1", sessionID: "s1", tool: { messageID: "m1", callID: "c1" } }],
      },
    })
    expect(isTurnAwaitingUserInput(store, "s1", ["m1"], [])).toBe(true)
  })

  test("isTurnAwaitingUserInput false when agent still streaming tools only", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "grep",
      callID: "c1",
      state: { status: "running" },
    } as ToolPart
    expect(
      isTurnAwaitingUserInput(makeStore(), "s1", ["m1"], [{ part: part as PartType }]),
    ).toBe(false)
  })

  test("wall clock live only when session working on this turn", () => {
    expect(isTurnWallClockLive(false, false, false)).toBe(false)
    expect(isTurnWallClockLive(false, false, true)).toBe(false)
    expect(isTurnWallClockLive(true, false, false)).toBe(true)
    expect(isTurnWallClockLive(true, false, true)).toBe(false)
    expect(isTurnWallClockLive(true, true, false)).toBe(false)
  })

  test("isPendingActionGroup keeps await_surface in deliverable zone", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "await_surface",
      callID: "c1",
      state: { status: "running" },
    } as ToolPart
    const entry = {
      kind: "part",
      key: "part:m1:p1",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part,
    } as TimelineGroupEntry
    expect(isPendingActionGroup(entry, makeStore(), "s1")).toBe(false)
  })

  test("isPendingActionGroup keeps completed await_surface in process zone", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "await_surface",
      callID: "c1",
      state: { status: "completed" },
    } as ToolPart
    const entry = {
      kind: "part",
      key: "part:m1:p1",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part,
    } as TimelineGroupEntry
    expect(isPendingActionGroup(entry, makeStore(), "s1")).toBe(false)
  })

  test("isPendingActionGroup keeps running task in process zone", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "task",
      callID: "c1",
      state: { status: "running" },
    } as ToolPart
    const entry = {
      kind: "part",
      key: "part:m1:p1",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part,
    } as TimelineGroupEntry
    expect(isPendingActionGroup(entry, makeStore(), "s1")).toBe(false)
  })

  test("isPendingActionGroup keeps await_surface in deliverable zone even with store surface request", () => {
    const part = {
      id: "p1",
      type: "tool",
      tool: "await_surface",
      callID: "c1",
      state: { status: "completed" },
    } as ToolPart
    const entry = {
      kind: "part",
      key: "part:m1:p1",
      messageID: "m1",
      message: { id: "m1", sessionID: "s1" },
      part,
    } as TimelineGroupEntry
    const store = makeStore({
      surface: {
        s1: [{ id: "sf1", sessionID: "s1", tool: { callID: "c1" } }],
      },
    })
    expect(isPendingActionGroup(entry, store, "s1")).toBe(false)
  })
})
