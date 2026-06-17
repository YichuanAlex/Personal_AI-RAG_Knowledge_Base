import { describe, expect, test } from "vitest"
import { readFileSync } from "node:fs"
import { resolve } from "node:path"

import {
  computeTurnActionsReady,
  resolveExportableBodyText,
} from "../src/sesturn/turnActionsVisibility"

describe("resolveExportableBodyText", () => {
  test("returns trimmed text from response part", () => {
    expect(
      resolveExportableBodyText({
        responseParts: [{ type: "text", text: "  你好  " }],
      }),
    ).toBe("你好")
  })

  test("falls back to final text part", () => {
    expect(
      resolveExportableBodyText({
        responseParts: [],
        finalTextPart: { type: "text", text: "最终回复" },
      }),
    ).toBe("最终回复")
  })

  test("reasoning-only reply is exportable when promoted to response", () => {
    expect(
      resolveExportableBodyText({
        responseParts: [{ type: "reasoning", text: "思考结论" }],
      }),
    ).toBe("思考结论")
  })

  test("empty or whitespace-only text is not exportable", () => {
    expect(
      resolveExportableBodyText({
        responseParts: [{ type: "text", text: "   " }],
        finalTextPart: { type: "text", text: "\n" },
      }),
    ).toBe("")
  })

  test("ignores tool parts", () => {
    expect(
      resolveExportableBodyText({
        responseParts: [{ type: "tool", text: "ignored" }],
      }),
    ).toBe("")
  })
})

describe("computeTurnActionsReady", () => {
  const settledTurn = {
    turnStillStreaming: false,
    timelineInProgress: false,
    hasExportableBody: false,
  }

  test("false while turn still streaming", () => {
    expect(
      computeTurnActionsReady({
        ...settledTurn,
        turnStillStreaming: true,
        hasExportableBody: true,
      }),
    ).toBe(false)
  })

  test("false while timeline has in-progress process steps", () => {
    expect(
      computeTurnActionsReady({
        ...settledTurn,
        timelineInProgress: true,
        hasExportableBody: true,
      }),
    ).toBe(false)
  })

  test("true when turn complete and has exportable body", () => {
    expect(
      computeTurnActionsReady({
        ...settledTurn,
        hasExportableBody: true,
      }),
    ).toBe(true)
  })

  test("false for process-only settled turn without body text", () => {
    expect(
      computeTurnActionsReady({
        ...settledTurn,
        hasExportableBody: false,
      }),
    ).toBe(false)
  })

  test("false during multi-step gap without body", () => {
    expect(
      computeTurnActionsReady({
        turnStillStreaming: true,
        timelineInProgress: false,
        hasExportableBody: false,
      }),
    ).toBe(false)
  })
})

describe("AssistantTimelineView turn-actions slot regression", () => {
  test("template declares turn-actions slot exactly once", () => {
    const source = readFileSync(
      resolve(import.meta.dirname, "../src/sesturn/AssistantTimelineView.vue"),
      "utf8",
    )
    const matches = source.match(/<slot name="turn-actions"\s*\/>/g) ?? []
    expect(matches).toHaveLength(1)
  })
})
