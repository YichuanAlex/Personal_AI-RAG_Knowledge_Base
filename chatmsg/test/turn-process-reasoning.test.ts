import { describe, expect, test } from "vitest"

import { isActiveReasoningPart, reasoningHasContentAfter } from "../src/sesturn/turnProcessReasoning"
import type { Part as PartType, ReasoningPart } from "../src/shared/sdk/client"

const reasoning = (id: string, end?: number): ReasoningPart =>
  ({
    id,
    type: "reasoning",
    text: "line",
    time: { start: 1, end },
  }) as ReasoningPart

describe("turnProcessReasoning", () => {
  test("reasoningHasContentAfter detects tool after reasoning", () => {
    const items = [
      { part: reasoning("r1") as PartType },
      { part: { id: "t1", type: "tool", tool: "skill" } as PartType },
    ]
    expect(reasoningHasContentAfter(items, "r1")).toBe(true)
  })

  test("reasoningHasContentAfter ignores optimistic response-zone text", () => {
    const items = [
      { part: reasoning("r1") as PartType },
      {
        part: {
          id: "tx1",
          type: "text",
          text: "正文流式中",
          metadata: { segment: "response" },
        } as PartType,
      },
    ]
    expect(reasoningHasContentAfter(items, "r1")).toBe(false)
  })

  test("reasoningHasContentAfter detects transition text after reasoning when turn ended", () => {
    const items = [
      { part: reasoning("r1") as PartType },
      {
        part: {
          id: "tx1",
          type: "text",
          text: "我先查一下",
          metadata: { segment: "transition" },
        } as PartType,
      },
    ]
    expect(reasoningHasContentAfter(items, "r1")).toBe(true)
  })

  test("reasoningHasContentAfter ignores transition text while still working (tool not yet arrived)", () => {
    const items = [
      { part: reasoning("r1") as PartType },
      {
        part: {
          id: "tx1",
          type: "text",
          text: "我先查一下",
          metadata: { segment: "transition" },
        } as PartType,
      },
    ]
    expect(reasoningHasContentAfter(items, "r1", { working: true })).toBe(false)
  })

  test("isActiveReasoningPart stays true when only transition text follows during working", () => {
    const items = [
      { part: reasoning("r1") as PartType },
      {
        part: {
          id: "tx1",
          type: "text",
          text: "我先查一下",
          metadata: { segment: "transition" },
        } as PartType,
      },
    ]
    expect(isActiveReasoningPart(reasoning("r1") as PartType, items, true)).toBe(true)
  })

  test("isActiveReasoningPart true when streaming without follow-up", () => {
    const items = [{ part: reasoning("r1") as PartType }]
    expect(isActiveReasoningPart(reasoning("r1") as PartType, items, true)).toBe(true)
  })

  test("isActiveReasoningPart false when time.end set", () => {
    const items = [{ part: reasoning("r1", 100) as PartType }]
    expect(isActiveReasoningPart(reasoning("r1", 100) as PartType, items, true)).toBe(false)
  })
})
