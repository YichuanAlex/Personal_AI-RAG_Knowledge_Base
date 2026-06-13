import { describe, expect, test } from "vitest"
import {
  countExplorationArchiveUnits,
  hasContentAfterExplorationPhase,
  hasSpecificExplorationProgress,
  shouldShowExplorationSoloInline,
  shouldShowExplorationSummaryRow,
} from "../src/sesturn/explorationPhase"
import type { TimelineGroupEntry } from "../src/sesturn/TimelineGroupEntriesView"

function reasoningEntry(id: string, ended: boolean): TimelineGroupEntry {
  return {
    kind: "part",
    key: `part:msg:${id}`,
    messageID: "msg",
    message: { id: "msg" } as TimelineGroupEntry & { message: unknown } extends { message: infer M } ? { message: M } : never,
    part: {
      id,
      type: "reasoning",
      text: "思考内容",
      time: ended ? { start: 0, end: 17_000 } : { start: 0 },
    },
  } as TimelineGroupEntry
}

function contextEntry(id: string): TimelineGroupEntry {
  return {
    kind: "context",
    key: `context:${id}`,
    parts: [{
      messageID: "msg",
      message: { id: "msg" } as never,
      part: { id, type: "tool", tool: "read", state: { status: "completed" } },
    }],
  }
}

function bashEntry(id: string): TimelineGroupEntry {
  return {
    kind: "part",
    key: `part:msg:${id}`,
    messageID: "msg",
    message: { id: "msg" } as never,
    part: {
      id,
      type: "tool",
      tool: "bash",
      state: { status: "completed", input: { command: "echo test" } },
    },
  } as TimelineGroupEntry
}

describe("exploration phase solo archive", () => {
  test("single completed reasoning is solo inline", () => {
    const groups = [reasoningEntry("r1", true)]
    expect(countExplorationArchiveUnits(groups)).toBe(1)
    expect(shouldShowExplorationSoloInline(groups)).toBe(true)
    expect(shouldShowExplorationSummaryRow(groups, { working: false, isActive: false })).toBe(false)
  })

  test("two reasoning rounds are not solo inline", () => {
    const groups = [reasoningEntry("r1", true), reasoningEntry("r2", true)]
    expect(countExplorationArchiveUnits(groups)).toBe(2)
    expect(shouldShowExplorationSoloInline(groups)).toBe(false)
    expect(shouldShowExplorationSummaryRow(groups, { working: false, isActive: false })).toBe(true)
  })

  test("single context group is solo inline", () => {
    const groups = [contextEntry("t1")]
    expect(shouldShowExplorationSoloInline(groups)).toBe(true)
    expect(shouldShowExplorationSummaryRow(groups, { working: false, isActive: false })).toBe(false)
  })

  test("single bash is solo inline", () => {
    const groups = [bashEntry("b1")]
    expect(shouldShowExplorationSoloInline(groups)).toBe(true)
    expect(shouldShowExplorationSummaryRow(groups, { working: false, isActive: false })).toBe(false)
  })

  test("multiple bash in one unit use summary not solo inline", () => {
    const groups = [bashEntry("b1"), bashEntry("b2")]
    expect(countExplorationArchiveUnits(groups)).toBe(1)
    expect(shouldShowExplorationSoloInline(groups)).toBe(false)
    expect(shouldShowExplorationSummaryRow(groups, { working: false, isActive: false })).toBe(true)
  })

  test("reasoning plus tools are not solo inline", () => {
    const groups = [reasoningEntry("r1", true), contextEntry("t1")]
    expect(shouldShowExplorationSoloInline(groups)).toBe(false)
    expect(shouldShowExplorationSummaryRow(groups, { working: false, isActive: false })).toBe(true)
  })
})

describe("exploration phase progress stability", () => {
  test("completed tools alone do not count as in-progress", () => {
    const groups = [contextEntry("t1")]
    expect(hasSpecificExplorationProgress(groups)).toBe(false)
  })

  test("detached streaming reasoning after phase does not supersede it", () => {
    const streaming = reasoningEntry("r2", false)
    const entries = [
      { kind: "exploration-phase", key: "exploration-phase:anchor" },
      { kind: "group", group: streaming },
    ]
    expect(hasContentAfterExplorationPhase(entries, "exploration-phase:anchor")).toBe(false)
  })

  test("transition after phase still supersedes it", () => {
    const transition = {
      kind: "part" as const,
      key: "part:msg:tx",
      messageID: "msg",
      message: { id: "msg" } as never,
      part: { id: "tx", type: "text" as const, text: "好的" },
      textSegment: "transition" as const,
    }
    const entries = [
      { kind: "exploration-phase", key: "exploration-phase:anchor" },
      { kind: "group", group: transition },
    ]
    expect(hasContentAfterExplorationPhase(entries, "exploration-phase:anchor")).toBe(true)
  })
})
