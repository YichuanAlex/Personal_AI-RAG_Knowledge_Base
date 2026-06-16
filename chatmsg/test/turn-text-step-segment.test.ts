import { describe, expect, test } from "vitest"

import { resolveFinalTextPartID } from "../src/sesturn/turnProcessCollapse"
import {
  collectPriorTextSegmentsInTurn,
  findResponseTextPartId,
  resolvePartTextUiSegment,
  resolveTextMetadataSegment,
  resolveTextPartStepFinishReason,
} from "../src/sesturn/turnTextStepSegment"

const MSG = "msg_1"

function stepItems(parts: { id: string; type: string; reason?: string; text?: string; metadata?: object }[]) {
  return parts.map((part) => ({ messageID: MSG, part }))
}

describe("turnTextStepSegment", () => {
  test("resolveTextPartStepFinishReason returns tool-calls for transition step", () => {
    const items = stepItems([
      { id: "ss1", type: "step-start" },
      { id: "t1", type: "text", text: "我来逐步排查…" },
      { id: "tool1", type: "tool" },
      { id: "sf1", type: "step-finish", reason: "tool-calls" },
    ])
    expect(resolveTextPartStepFinishReason(items, "t1")).toBe("tool-calls")
  })

  test("resolveTextPartStepFinishReason returns end-turn for final step", () => {
    const items = stepItems([
      { id: "ss1", type: "step-start" },
      { id: "t1", type: "text", text: "病情摘要表单调用失败…" },
      { id: "sf1", type: "step-finish", reason: "end-turn" },
    ])
    expect(resolveTextPartStepFinishReason(items, "t1")).toBe("end-turn")
  })

  test("resolveTextPartStepFinishReason undefined before step-finish arrives", () => {
    const items = stepItems([
      { id: "ss1", type: "step-start" },
      { id: "t1", type: "text", text: "流式中…" },
    ])
    expect(resolveTextPartStepFinishReason(items, "t1")).toBeUndefined()
  })

  test("resolveTextMetadataSegment reads backend segment", () => {
    const items = stepItems([
      { id: "t1", type: "text", text: "x", metadata: { segment: "response" } },
    ])
    expect(resolveTextMetadataSegment(items, "t1")).toBe("response")
  })
})

describe("resolvePartTextUiSegment", () => {
  test("metadata.segment transition always stays in process", () => {
    const items = stepItems([
      { id: "t1", type: "text", text: "MCP 配置…", metadata: { segment: "transition" } },
    ])
    expect(
      resolvePartTextUiSegment({
        items,
        partId: "t1",
        working: true,
        legacyFinalTextPartID: "t1",
      }),
    ).toBe("transition")
  })

  test("metadata.segment response promotes to final when process idle", () => {
    const items = stepItems([
      { id: "t1", type: "text", text: "排查结果…", metadata: { segment: "response" } },
    ])
    expect(
      resolvePartTextUiSegment({
        items,
        partId: "t1",
        working: true,
        hasInProgressProcessSteps: false,
        legacyFinalTextPartID: "t1",
      }),
    ).toBe("final")
  })

  test("metadata.segment response stays in process when message aborted", () => {
    const items = stepItems([
      { id: "t1", type: "text", text: "半截…", metadata: { segment: "response" } },
    ])
    expect(
      resolvePartTextUiSegment({
        items,
        partId: "t1",
        working: false,
        messageFinish: "aborted",
        legacyFinalTextPartID: "t1",
      }),
    ).toBe("transition")
  })

  test("last text without segment stays in process while streaming", () => {
    const items = stepItems([
      { id: "ss1", type: "step-start" },
      { id: "t1", type: "text", text: "流式中…" },
    ])
    expect(
      resolvePartTextUiSegment({
        items,
        partId: "t1",
        working: true,
        hasInProgressProcessSteps: false,
        legacyFinalTextPartID: "t1",
      }),
    ).toBe("transition")
  })

  test("unsegmented text after plan_enter gap stays in process until turn ends", () => {
    const items = stepItems([
      { id: "pe1", type: "tool", tool: "plan_enter" },
      { id: "t1", type: "text", text: "我来按要求生成待办…" },
    ])
    expect(
      resolvePartTextUiSegment({
        items,
        partId: "t1",
        working: true,
        hasProcessStepsAfterTarget: false,
      }),
    ).toBe("transition")
  })

  test("text without segment defaults to external reply, not process transition", () => {
    const items = stepItems([
      { id: "t1", type: "text", text: "中间说明" },
      { id: "t2", type: "text", text: "最终正文" },
    ])
    expect(
      resolvePartTextUiSegment({
        items,
        partId: "t1",
        working: false,
        assistantTurnComplete: true,
        legacyFinalTextPartID: "t2",
      }),
    ).toBe("final")
  })

  test("middle transition with prior response candidate stays transition (ses_906cea2a)", () => {
    const items = stepItems([
      { id: "t1", type: "text", text: "过渡1", metadata: { segment: "transition" } },
      { id: "t2", type: "text", text: "过渡2", metadata: { segment: "transition" } },
      { id: "t3", type: "text", text: "MCP 配置…", metadata: { segment: "transition" } },
    ])
    expect(
      resolvePartTextUiSegment({
        items,
        partId: "t3",
        working: true,
        legacyFinalTextPartID: "t3",
      }),
    ).toBe("transition")
  })

  test("findResponseTextPartId picks segment=response not last transition", () => {
    const items = stepItems([
      { id: "t1", type: "text", text: "过渡", metadata: { segment: "transition" } },
      { id: "t2", type: "text", text: "正文", metadata: { segment: "response" } },
    ])
    expect(
      findResponseTextPartId({
        items,
        visibleTextPartIds: ["t1", "t2"],
        working: false,
        assistantTurnComplete: true,
        legacyFinalTextPartID: "t2",
      }),
    ).toBe("t2")
  })
})

describe("resolveFinalTextPartID with step boundaries", () => {
  test("legacy end-turn promotes while still working without segment (optimistic response)", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        stepFinishReason: "end-turn",
        hasInProgressProcessSteps: false,
        hasProcessStepsAfterTarget: false,
      }),
    ).toBe("t1")
  })

  test("keeps tool-calls step text in process after step closes", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        stepFinishReason: "tool-calls",
        hasInProgressProcessSteps: false,
      }),
    ).toBeUndefined()
  })

  test("keeps streaming text in process before step-finish", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        stepFinishReason: undefined,
        hasProcessStepsAfterTarget: false,
        textParts: [{ id: "t1", text: "我来从数据库…" }],
      }),
    ).toBeUndefined()
  })

  test("keeps transition when tools already follow in timeline", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        stepFinishReason: undefined,
        hasProcessStepsAfterTarget: true,
      }),
    ).toBeUndefined()
  })

  test("falls back to messageFinish end-turn when step marker missing", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: false,
        assistantTurnComplete: true,
        messageFinish: "end-turn",
      }),
    ).toBe("t1")
  })

  test("metadata.segment response promotes while working once segment is sealed", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        metadataSegment: "response",
        hasProcessStepsAfterTarget: false,
        hasInProgressProcessSteps: true,
      }),
    ).toBe("t1")
  })

  test("metadata.segment response stays in process when more steps follow after text", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        metadataSegment: "response",
        hasProcessStepsAfterTarget: true,
        hasInProgressProcessSteps: false,
      }),
    ).toBeUndefined()
  })

  test("afterSurfaceInteract bridge text stays in timeline deliverable, not reply zone", () => {
    const items = stepItems([
      { id: "t1", type: "text", text: "表单后总结", metadata: { segment: "response", afterSurfaceInteract: true } },
      { id: "tool1", type: "tool" },
    ])
    expect(
      resolvePartTextUiSegment({
        items,
        partId: "t1",
        working: true,
        hasProcessStepsAfterTarget: true,
        legacyFinalTextPartID: "t1",
      }),
    ).toBe("transition")
  })

  test("metadata.segment response stays in process while unrelated tools still running", () => {
    expect(
      resolvePartTextUiSegment({
        items: stepItems([
          { id: "t1", type: "text", text: "正文流式…", metadata: { segment: "response" } },
          { id: "tool1", type: "tool" },
        ]),
        partId: "t1",
        working: true,
        hasInProgressProcessSteps: true,
        hasProcessStepsAfterTarget: true,
        legacyFinalTextPartID: "t1",
      }),
    ).toBe("transition")
  })

  test("metadata.segment response stays in reply while unrelated tools still running", () => {
    expect(
      resolvePartTextUiSegment({
        items: stepItems([
          { id: "tool1", type: "tool" },
          { id: "t1", type: "text", text: "正文流式…", metadata: { segment: "response" } },
        ]),
        partId: "t1",
        working: true,
        hasInProgressProcessSteps: true,
        hasProcessStepsAfterTarget: false,
        legacyFinalTextPartID: "t1",
      }),
    ).toBe("final")
  })

  test("keeps third transition in process when only prior transitions (ses_906cea2a pattern)", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t3",
        working: true,
        metadataSegment: "transition",
        hasInProgressProcessSteps: false,
        hasProcessStepsAfterTarget: false,
      }),
    ).toBeUndefined()
  })

  test("keeps unsegmented text in process before step-finish reason arrives", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t3",
        working: true,
        hasInProgressProcessSteps: false,
        hasProcessStepsAfterTarget: false,
      }),
    ).toBeUndefined()
  })

  test("aborted message does not promote response segment", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: false,
        metadataSegment: "response",
        messageFinish: "aborted",
      }),
    ).toBeUndefined()
  })
})

describe("collectPriorTextSegmentsInTurn", () => {
  const MSG = "msg_1"

  test("reads store order", () => {
    const items = [
      { messageID: MSG, part: { id: "t1", type: "text", text: "过渡1", metadata: { segment: "transition" } } },
      { messageID: MSG, part: { id: "p1", type: "tool" } },
      { messageID: MSG, part: { id: "t2", type: "text", text: "过渡2", metadata: { segment: "transition" } } },
      { messageID: MSG, part: { id: "t3", type: "text", text: "正文流式中" } },
    ]
    expect(collectPriorTextSegmentsInTurn(items, "t3")).toEqual(["transition", "transition"])
  })
})
