import { describe, expect, test } from "vitest"

import {
  hasReasoningDurationHint,
  isActiveReasoningPart,
  isOpenReasoningPart,
  isReasoningVisibleInProcessViewport,
  reasoningHasContentAfter,
  resolveReasoningDurationSeconds,
  shouldHideCompactProcessReasoningHeader,
  shouldRenderCompactProcessReasoningCard,
  shouldShowCompactProcessReasoningMarkdown,
} from "../src/sesturn/turnProcessReasoning"
import type { AssistantMessage, Part as PartType, ReasoningPart } from "../src/shared/sdk/client"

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

  test("reasoningHasContentAfter counts response-zone text while working", () => {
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
    expect(reasoningHasContentAfter(items, "r1", { working: true })).toBe(true)
    expect(reasoningHasContentAfter(items, "r1")).toBe(true)
  })

  test("reasoningHasContentAfter counts unmarked reply text while working", () => {
    const items = [
      { part: reasoning("r1") as PartType },
      {
        part: {
          id: "tx1",
          type: "text",
          text: "用户选择了团队 A",
        } as PartType,
      },
    ]
    expect(reasoningHasContentAfter(items, "r1", { working: true })).toBe(true)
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

  test("isActiveReasoningPart false when response text follows during working", () => {
    const items = [
      { part: reasoning("r1") as PartType },
      {
        part: {
          id: "tx1",
          type: "text",
          text: "用户选择了团队 A",
          metadata: { segment: "response" },
        } as PartType,
      },
    ]
    expect(isActiveReasoningPart(reasoning("r1") as PartType, items, true)).toBe(false)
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

  test("isActiveReasoningPart false when reasoning shell has no text yet", () => {
    const shell = { id: "r1", type: "reasoning", text: "" } as PartType
    expect(isActiveReasoningPart(shell, [{ part: shell }], true)).toBe(false)
  })

  test("isOpenReasoningPart true for empty shell while streaming", () => {
    const shell = { id: "r1", type: "reasoning", text: "" } as PartType
    expect(isOpenReasoningPart(shell, [{ part: shell }], true)).toBe(true)
    expect(isOpenReasoningPart(shell, [{ part: shell }], false)).toBe(false)
  })

  test("isReasoningVisibleInProcessViewport false when reply text already below", () => {
    expect(
      isReasoningVisibleInProcessViewport(
        reasoning("r1") as PartType,
        true,
        true,
      ),
    ).toBe(false)
  })

  test("isReasoningVisibleInProcessViewport true while streaming with text", () => {
    expect(
      isReasoningVisibleInProcessViewport(
        reasoning("r1") as PartType,
        false,
        true,
      ),
    ).toBe(true)
  })

  test("isReasoningVisibleInProcessViewport false when empty", () => {
    expect(
      isReasoningVisibleInProcessViewport(
        { id: "r1", type: "reasoning", text: "" } as PartType,
        false,
        true,
      ),
    ).toBe(false)
  })

  test("shouldRenderCompactProcessReasoningCard when panel open after finish", () => {
    expect(
      shouldRenderCompactProcessReasoningCard({
        compact: true,
        finished: true,
        processPanelExpanded: true,
        hasText: true,
        hasDurationHint: true,
      }),
    ).toBe(true)
    expect(
      shouldRenderCompactProcessReasoningCard({
        compact: true,
        finished: true,
        processPanelExpanded: true,
        hasText: false,
        hasDurationHint: true,
      }),
    ).toBe(true)
  })

  test("shouldRenderCompactProcessReasoningCard false when panel collapsed", () => {
    expect(
      shouldRenderCompactProcessReasoningCard({
        compact: true,
        finished: true,
        processPanelExpanded: false,
        hasText: true,
        hasDurationHint: true,
      }),
    ).toBe(false)
  })

  test("hasReasoningDurationHint falls back to message timing", () => {
    const part = { id: "r1", type: "reasoning", text: "" } as ReasoningPart
    const message = {
      id: "m1",
      time: { created: 1_000, completed: 13_000 },
    } as AssistantMessage
    expect(hasReasoningDurationHint(part, message)).toBe(true)
    expect(resolveReasoningDurationSeconds(part, message)).toBe(12)
  })

  test("shouldShowCompactProcessReasoningMarkdown only when card expanded", () => {
    expect(
      shouldShowCompactProcessReasoningMarkdown({
        compact: true,
        cardExpanded: true,
        hasText: true,
      }),
    ).toBe(true)
    expect(
      shouldShowCompactProcessReasoningMarkdown({
        compact: true,
        cardExpanded: false,
        hasText: true,
      }),
    ).toBe(false)
  })

  test("shouldHideCompactProcessReasoningHeader while streaming preview", () => {
    expect(
      shouldHideCompactProcessReasoningHeader({
        compact: true,
        finished: false,
        cardExpanded: false,
        processPanelExpanded: true,
      }),
    ).toBe(true)
  })

  test("shouldHideCompactProcessReasoningHeader shows row when panel open after finish", () => {
    expect(
      shouldHideCompactProcessReasoningHeader({
        compact: true,
        finished: true,
        cardExpanded: false,
        processPanelExpanded: true,
      }),
    ).toBe(false)
  })

  test("shouldHideCompactProcessReasoningHeader when process panel collapsed", () => {
    expect(
      shouldHideCompactProcessReasoningHeader({
        compact: true,
        finished: true,
        cardExpanded: false,
        processPanelExpanded: false,
      }),
    ).toBe(true)
  })
})
