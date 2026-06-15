import { describe, expect, test } from "vitest"

import type { ToolPart } from "../src/shared/sdk/client"
import { buildProcessPartErrorSeed, resolveToolPartProcessError } from "../src/sesturn/turnProcessToolErrors"

const t = (key: string, params?: Record<string, string>) => {
  if (key === "ui.sessionTurn.surface.error.placeholder") {
    return `无效 ${params?.formId}`
  }
  return key
}

describe("turnProcessToolErrors", () => {
  test("resolveToolPartProcessError for unknown formId", () => {
    const tp = {
      type: "tool",
      tool: "display_surface",
      input: { formId: "unknown" },
      state: { status: "completed" },
    } as ToolPart

    expect(resolveToolPartProcessError(tp, {} as any, t)).toContain("unknown")
  })

  test("buildProcessPartErrorSeed maps part id to message", () => {
    const tp = {
      id: "part-1",
      type: "tool",
      tool: "display_surface",
      input: { formId: "unknown" },
      state: { status: "completed" },
    } as ToolPart

    const map = buildProcessPartErrorSeed([{ part: tp }], {} as any, t)
    expect(map["part-1"]).toContain("unknown")
  })
})
