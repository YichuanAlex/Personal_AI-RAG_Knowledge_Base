import { describe, expect, test } from "vitest"

import {
  isInlineTimelineGroupVisible,
  mergeProcessDisplayEntriesByGroupOrder,
  resolveInlineTimelineGroups,
} from "../src/sesturn/turnProcessDisplay"
import type { TimelineGroupEntry } from "../src/sesturn/TimelineGroupEntriesView"
import type { AssistantMessage, Part as PartType } from "../src/shared/sdk/client"

describe("turnProcessDisplay", () => {
  const msg = { id: "m1", sessionID: "s1", role: "assistant" } as AssistantMessage

  const partEntry = (id: string, type: string, extra?: Record<string, unknown>): TimelineGroupEntry => ({
    kind: "part",
    key: `part:m1:${id}`,
    messageID: msg.id,
    message: msg,
    part: { id, type, ...extra } as PartType,
  })

  test("resolveInlineTimelineGroups excludes pending action only", () => {
    const groups: TimelineGroupEntry[] = [
      partEntry("r1", "reasoning"),
      { ...partEntry("t-final", "text"), textSegment: "final" as const },
      partEntry("q1", "tool", { tool: "ask_question", state: { status: "pending" } }),
    ]
    const out = resolveInlineTimelineGroups(groups, (g) => g.key.includes("q1"))
    expect(out.map((g) => g.key)).toEqual(["part:m1:r1", "part:m1:t-final"])
  })

  test("mergeProcessDisplayEntriesByGroupOrder keeps archived reasoning before later tools", () => {
    const reasoning = partEntry("r1", "reasoning")
    const tool = partEntry("t1", "tool", { tool: "plan_enter" })
    const routed = [{ kind: "group" as const, group: tool, key: tool.key }]
    const archived = [{ kind: "group" as const, group: reasoning, key: reasoning.key }]
    const merged = mergeProcessDisplayEntriesByGroupOrder(
      [reasoning, tool],
      routed,
      archived,
    )
    expect(merged.map((e) => e.key)).toEqual(["part:m1:r1", "part:m1:t1"])
  })

  test("isInlineTimelineGroupVisible hides empty transition text", () => {
    const empty = {
      ...partEntry("tx", "text", { text: "  " }),
      textSegment: "transition" as const,
    }
    const visible = {
      ...partEntry("tx2", "text", { text: "正在处理" }),
      textSegment: "transition" as const,
    }
    expect(isInlineTimelineGroupVisible(empty)).toBe(false)
    expect(isInlineTimelineGroupVisible(visible)).toBe(true)
    expect(isInlineTimelineGroupVisible(partEntry("r1", "reasoning"))).toBe(true)
  })
})
