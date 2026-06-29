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

  test("completed read with error-shaped output does not show process error", () => {
    const tp = {
      id: "read-ok",
      type: "tool",
      tool: "read",
      input: { path: "隋唐历史.md" },
      state: {
        status: "completed",
        output: JSON.stringify({ content: "hello", path: "隋唐历史.md", chars_read: 5, truncated: false }),
      },
    } as ToolPart

    expect(resolveToolPartProcessError(tp, {} as any, t)).toBeUndefined()
  })

  test("completed read does not treat JSON file content as tool error", () => {
    const tp = {
      id: "read-json-file",
      type: "tool",
      tool: "read",
      input: { path: "api-response.json" },
      state: {
        status: "completed",
        output: '{"error":"upstream failed","code":500}',
      },
    } as ToolPart

    expect(resolveToolPartProcessError(tp, {} as any, t)).toBeUndefined()
  })

  test("error status read still shows process error", () => {
    const tp = {
      id: "read-bad",
      type: "tool",
      tool: "read",
      input: { path: "missing.md" },
      state: {
        status: "error",
        error: "Not a file: missing.md",
      },
    } as ToolPart

    expect(resolveToolPartProcessError(tp, {} as any, t)).toBe("Not a file: missing.md")
  })
})
