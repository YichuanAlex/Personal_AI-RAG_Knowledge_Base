import { describe, expect, test } from "vitest"
import { PartUtils } from "../src/sesturn/PartUtils"
import {
  shouldPromoteReasoningAsReply,
  shouldPromoteReasoningInTimeline,
} from "../src/sesturn/turnProcessCollapse"
import type { ReasoningPart } from "../src/shared/sdk/client"

describe("todo execution — process viewport visibility", () => {
  test("reasoning with time.start but empty text remains visible after compaction", () => {
    const part: ReasoningPart = {
      id: "r1",
      type: "reasoning",
      text: "",
      time: { start: 1_000, end: 2_000 },
    }
    expect(PartUtils.isVisibleAssistantPart(part)).toBe(true)
  })

  test("reasoning without text still visible (compacted shell)", () => {
    const part: ReasoningPart = {
      id: "r1",
      type: "reasoning",
      text: "   ",
    }
    expect(PartUtils.isVisibleAssistantPart(part)).toBe(true)
  })

  test("viewport mode never promotes reasoning to reply zone", () => {
    expect(
      shouldPromoteReasoningInTimeline({
        viewportMode: true,
        batchExecutionActive: false,
        working: false,
        hasFinalText: false,
        lastReasoningPartId: "r1",
        visibleItems: [{ part: { id: "r1", type: "reasoning", text: "思考" } }],
      }),
    ).toBe(false)
  })

  test("batch execution should not promote sole reasoning into reply zone", () => {
    expect(
      shouldPromoteReasoningInTimeline({
        viewportMode: false,
        batchExecutionActive: true,
        working: false,
        hasFinalText: false,
        lastReasoningPartId: "r1",
        visibleItems: [{ part: { id: "r1", type: "reasoning", text: "思考" } }],
      }),
    ).toBe(false)
  })

  test("reasoning with text stays in process when final response text exists", () => {
    expect(
      shouldPromoteReasoningAsReply({
        working: false,
        hasFinalText: true,
        lastReasoningPartId: "r1",
        visibleItems: [
          { part: { id: "r1", type: "reasoning", text: "思考" } },
          { part: { id: "t1", type: "text", text: "执行待办 1/3：输出 ok1" } },
        ],
      }),
    ).toBe(false)
  })

  test("completed todo turn with only reasoning stays in process under viewport mode", () => {
    expect(
      shouldPromoteReasoningInTimeline({
        viewportMode: true,
        batchExecutionActive: false,
        working: false,
        hasFinalText: false,
        lastReasoningPartId: "r1",
        visibleItems: [{ part: { id: "r1", type: "reasoning", text: "", time: { start: 1, end: 2 } } }],
      }),
    ).toBe(false)
  })
})
