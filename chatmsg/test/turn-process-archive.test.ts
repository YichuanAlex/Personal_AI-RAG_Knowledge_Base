import { describe, expect, test } from "vitest"
import type { AssistantMessage, ReasoningPart, ToolPart } from "../src/shared/sdk/client"
import {
  hasDurableProcessParts,
  isDurableProcessPart,
  mergeProcessViewportFlatItems,
} from "../src/sesturn/turnProcessArchive"

const msg = { id: "msg_a", sessionID: "s1" } as AssistantMessage

function flatItem(id: string, part: ReasoningPart) {
  return { messageID: "msg_a", message: msg, part }
}

describe("turnProcessArchive", () => {
  test("compacted reasoning shell is durable", () => {
    const part: ReasoningPart = { id: "r1", type: "reasoning", text: "" }
    expect(isDurableProcessPart(part)).toBe(true)
  })

  test("mergeProcessViewportFlatItems keeps archived reasoning for summary", () => {
    const part: ReasoningPart = {
      id: "r1",
      type: "reasoning",
      text: "",
      time: { start: 1, end: 5_000 },
    }
    const all = [flatItem("r1", part)]
    const merged = mergeProcessViewportFlatItems([], all)
    expect(merged).toHaveLength(1)
    expect(merged[0]?.part.id).toBe("r1")
  })

  test("mergeProcessViewportFlatItems does not pull parts from other process segments", () => {
    const r1: ReasoningPart = { id: "r1", type: "reasoning", text: "", time: { start: 1, end: 2_000 } }
    const r2: ReasoningPart = { id: "r2", type: "reasoning", text: "", time: { start: 3, end: 8_000 } }
    const all = [flatItem("r1", r1), flatItem("r2", r2)]
    const merged = mergeProcessViewportFlatItems([], all, new Set(["r1"]))
    expect(merged.map((x) => x.part.id)).toEqual(["r1"])
  })

  test("empty segment scope does not merge whole turn durable parts", () => {
    const r1: ReasoningPart = { id: "r1", type: "reasoning", text: "" }
    const all = [flatItem("r1", r1)]
    expect(mergeProcessViewportFlatItems([], all, new Set())).toHaveLength(0)
  })

  test("hasDurableProcessParts detects reasoning in flat list", () => {
    const part: ReasoningPart = { id: "r1", type: "reasoning" }
    expect(hasDurableProcessParts([flatItem("r1", part)])).toBe(true)
  })

  test("completed await_surface is not merged back into process viewport", () => {
    const surface: ToolPart = {
      id: "s1",
      type: "tool",
      tool: "await_surface",
      callID: "c1",
      state: { status: "completed" },
    }
    expect(isDurableProcessPart(surface)).toBe(false)
    const all = [{ messageID: "msg_a", message: msg, part: surface }]
    expect(mergeProcessViewportFlatItems([], all)).toHaveLength(0)
  })
})
