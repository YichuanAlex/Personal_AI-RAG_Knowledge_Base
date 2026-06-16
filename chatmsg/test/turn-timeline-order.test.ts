import { describe, expect, test } from "vitest"

import { isLastContentPartInTimeline, sortTimelinePartRefs } from "../src/sesturn/turnTimelineOrder"
import { hasProcessStepsAfterPart, resolveFinalTextPartID } from "../src/sesturn/turnProcessCollapse"

describe("turnTimelineOrder", () => {
  test("sortTimelinePartRefs orders by time.start", () => {
    const items = [
      { part: { id: "z", type: "tool", time: { start: 300 } } },
      { part: { id: "a", type: "text", time: { start: 100 } } },
      { part: { id: "m", type: "reasoning", time: { start: 200 } } },
    ]
    expect(sortTimelinePartRefs(items).map((x) => x.part.id)).toEqual(["a", "m", "z"])
  })

  test("sortTimelinePartRefs keeps append order when reasoning lacks timestamp", () => {
    const items = [
      { part: { id: "r1", type: "reasoning", text: "thinking" } },
      {
        part: {
          id: "q1",
          type: "tool",
          tool: "ask_question",
          time: {},
          state: { status: "running", time: { start: 100 } },
        },
      },
    ]
    expect(sortTimelinePartRefs(items).map((x) => x.part.id)).toEqual(["r1", "q1"])
  })

  test("hasProcessStepsAfterPart uses chronological order not part id order", () => {
    const items = [
      { part: { id: "text1", type: "text", time: { start: 200 } } },
      { part: { id: "aaa_tool", type: "tool", time: { start: 300 } } },
    ]
    expect(hasProcessStepsAfterPart(items, "text1")).toBe(true)
  })

  test("tool state.time sorts before following text", () => {
    const items = [
      {
        part: {
          id: "tool1",
          type: "tool",
          time: {},
          state: { time: { start: 100, end: 150 } },
        },
      },
      { part: { id: "text1", type: "text", time: { start: 200 } } },
    ]
    expect(hasProcessStepsAfterPart(items, "text1")).toBe(false)
    expect(isLastContentPartInTimeline(items, "text1")).toBe(true)
  })

  test("resolveFinalTextPartID keeps single text in process while step open", () => {
    expect(
      resolveFinalTextPartID({
        finalTextPartID: "t1",
        working: true,
        textParts: [{ id: "t1", text: "需要先获取…" }],
        hasInProgressProcessSteps: false,
        hasProcessStepsAfterTarget: false,
        isLastContentPart: true,
      }),
    ).toBeUndefined()
  })

  test("isLastContentPartInTimeline", () => {
    const items = [
      { part: { id: "t1", type: "text", time: { start: 1 } } },
      { part: { id: "p1", type: "tool", time: { start: 2 } } },
    ]
    expect(isLastContentPartInTimeline(items, "t1")).toBe(false)
    expect(isLastContentPartInTimeline(items, "p1")).toBe(true)
  })
})
