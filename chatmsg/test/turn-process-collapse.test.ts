import { describe, expect, test } from "vitest"

import {
  hasFinalResponseStarted,
  hasInProgressProcessSteps,
  hasProcessStepsAfterPart,
  isProcessSettled,
  isToolPartInProgress,
  isUserTurnStillStreaming,
  resolveFinalTextPartID,
  shouldPromoteReasoningAsReply,
} from "../src/sesturn/turnProcessCollapse"

describe("turnProcessCollapse", () => {
  test("isUserTurnStillStreaming true after plan_enter while session idle", () => {
    expect(
      isUserTurnStillStreaming(
        [{ time: { completed: 1 }, finish: "tool-calls" }],
        false,
      ),
    ).toBe(true)
  })

  test("isUserTurnStillStreaming false when last assistant ends turn", () => {
    expect(
      isUserTurnStillStreaming(
        [{ time: { completed: 1 }, finish: "end-turn" }],
        false,
      ),
    ).toBe(false)
  })

  test("isProcessSettled false during plan handoff gap", () => {
    expect(
      isProcessSettled({
        working: isUserTurnStillStreaming(
          [{ time: { completed: 1 }, finish: "tool-calls" }],
          false,
        ),
        hasFinalResponse: false,
        hasActiveProcess: false,
      }),
    ).toBe(false)
  })

  test("resolveFinalTextPartID returns undefined for lone transition text while working", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        metadataSegment: "transition",
      }),
    ).toBeUndefined()
  })

  test("resolveFinalTextPartID keeps unsegmented text in process while step open", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        hasInProgressProcessSteps: false,
        hasProcessStepsAfterTarget: false,
      }),
    ).toBeUndefined()
  })

  test("resolveFinalTextPartID keeps transition text when tools follow it", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        hasProcessStepsAfterTarget: true,
      }),
    ).toBeUndefined()
  })

  test("resolveFinalTextPartID keeps last text as transition when turn ends on ask_question after it", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t2",
        working: false,
        assistantTurnComplete: true,
        hasProcessStepsAfterTarget: true,
      }),
    ).toBeUndefined()
  })

  test("hasInProgressProcessSteps detects running task tool", () => {
    expect(
      hasInProgressProcessSteps(
        [
          { part: { id: "r1", type: "reasoning", text: "a", time: { start: 1, end: 2 } } as never },
          { part: { id: "p1", type: "tool", state: { status: "running" } } },
        ],
        true,
      ),
    ).toBe(true)
  })

  test("hasInProgressProcessSteps detects running tool even when session not working", () => {
    expect(
      hasInProgressProcessSteps(
        [{ part: { id: "p1", type: "tool", state: { status: "running" } } }],
        false,
      ),
    ).toBe(true)
  })

  test("hasProcessStepsAfterPart detects task after text", () => {
    expect(
      hasProcessStepsAfterPart(
        [
          { part: { id: "t1", type: "text" } },
          { part: { id: "p1", type: "tool" } },
        ],
        "t1",
      ),
    ).toBe(true)
  })

  test("isToolPartInProgress true for running status", () => {
    expect(isToolPartInProgress({ type: "tool", state: { status: "running" } })).toBe(true)
  })

  test("hasFinalResponseStarted true while working when end-turn text routed", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [{ id: "t1", text: "正文" }],
        finalTextPartID: "t1",
        hasResponseEntry: true,
        working: true,
      }),
    ).toBe(true)
  })

  test("resolveFinalTextPartID returns id after turn ends with end-turn step", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: false,
        assistantTurnComplete: true,
        stepFinishReason: "end-turn",
      }),
    ).toBe("t1")
  })

  test("resolveFinalTextPartID returns undefined when session idle but message not completed", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: false,
        assistantTurnComplete: false,
      }),
    ).toBeUndefined()
  })

  test("returns true when response entry exists", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [],
        hasResponseEntry: true,
      }),
    ).toBe(true)
  })

  test("returns true when finalTextPartID is set after turn ends", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [{ id: "t1", text: "" }],
        finalTextPartID: "t1",
        hasResponseEntry: false,
        working: false,
      }),
    ).toBe(true)
  })

  test("returns false when effectiveFinalTextPartID unset while still working", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [{ id: "t2", text: "最终回复..." }],
        finalTextPartID: undefined,
        hasResponseEntry: false,
        working: true,
      }),
    ).toBe(false)
  })

  test("returns false when multiple text parts but none routed to response", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [
          { id: "t1", text: "我先查一下" },
          { id: "t2", text: "过渡语" },
        ],
        hasResponseEntry: false,
        working: false,
      }),
    ).toBe(false)
  })

  test("returns false when multiple text parts while still working", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [
          { id: "t1", text: "我先查一下" },
          { id: "t2", text: "正在整理" },
        ],
        hasResponseEntry: false,
        working: true,
      }),
    ).toBe(false)
  })

  test("returns false for single transition text while still working", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [{ id: "t1", text: "我先查一下" }],
        hasResponseEntry: false,
        working: true,
      }),
    ).toBe(false)
  })

  test("returns false for transition text after turn ends if not routed", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [{ id: "t1", text: "需要先获取会诊申请信息…" }],
        hasResponseEntry: false,
        working: false,
      }),
    ).toBe(false)
  })

  test("returns false when no text parts", () => {
    expect(
      hasFinalResponseStarted({
        textParts: [],
        hasResponseEntry: false,
      }),
    ).toBe(false)
  })

  test("shouldPromoteReasoningAsReply when only one reasoning part", () => {
    expect(
      shouldPromoteReasoningAsReply({
        working: false,
        hasFinalText: false,
        lastReasoningPartId: "r1",
        visibleItems: [{ part: { id: "r1", type: "reasoning", text: "思考" } }],
      }),
    ).toBe(true)
  })

  test("shouldPromoteReasoningAsReply false when tools exist (e.g. after stop)", () => {
    expect(
      shouldPromoteReasoningAsReply({
        working: false,
        hasFinalText: false,
        lastReasoningPartId: "r2",
        visibleItems: [
          { part: { id: "r1", type: "reasoning", text: "a" } },
          { part: { id: "t1", type: "tool" } },
          { part: { id: "r2", type: "reasoning", text: "b" } },
        ],
      }),
    ).toBe(false)
  })

  test("isProcessSettled false when final response exists but process still active", () => {
    expect(
      isProcessSettled({
        working: true,
        hasFinalResponse: true,
        hasActiveProcess: true,
      }),
    ).toBe(false)
  })

  test("isProcessSettled false while working even when optimistic response streams", () => {
    expect(
      isProcessSettled({
        working: true,
        hasFinalResponse: true,
        hasActiveProcess: false,
      }),
    ).toBe(false)
  })

  test("isProcessSettled true when turn ends", () => {
    expect(
      isProcessSettled({
        working: false,
        hasFinalResponse: false,
        hasActiveProcess: false,
      }),
    ).toBe(true)
  })

  test("shouldPromoteReasoningAsReply false while still working", () => {
    expect(
      shouldPromoteReasoningAsReply({
        working: true,
        hasFinalText: false,
        lastReasoningPartId: "r1",
        visibleItems: [{ part: { id: "r1", type: "reasoning" } }],
      }),
    ).toBe(false)
  })
})
