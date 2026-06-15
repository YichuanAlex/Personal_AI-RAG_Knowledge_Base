import { describe, expect, test } from "vitest"

import type { ToolPart } from "../src/shared/sdk/client"
import type { SessionDataStore } from "../src/session/SessionDataContext"
import {
  collectSurfaceFormIssues,
  resolveSurfaceToolFormId,
} from "../src/sesturn/turnSurfaceErrors"

const t = (key: string, params?: Record<string, string>) => {
  if (key === "ui.sessionTurn.surface.error.placeholder") {
    return `无效表单 ${params?.formId}`
  }
  return key
}

describe("turnSurfaceErrors", () => {
  test("resolveSurfaceToolFormId rejects placeholder unknown", () => {
    const tp = {
      type: "tool",
      tool: "display_surface",
      input: { formId: "unknown", surfaceId: "unknown" },
      metadata: { surfaceId: "unknown" },
      state: { status: "completed" },
    } as ToolPart

    expect(resolveSurfaceToolFormId(tp)).toBe("unknown")
    const issues = collectSurfaceFormIssues([{ part: tp }], {} as SessionDataStore, "s1")
    expect(issues).toHaveLength(1)
    expect(issues[0].kind).toBe("placeholder")
  })

  test("resolveSurfaceToolFormId uses payload when input missing", () => {
    const tp = {
      type: "tool",
      tool: "display_surface",
      input: {},
      metadata: { callID: "call-1" },
      state: { status: "completed" },
    } as ToolPart

    const store = {
      surface: {
        s1: [
          {
            tool: { callID: "call-1" },
            payload: { formId: "8.门诊记录" },
          },
        ],
      },
    } as SessionDataStore

    expect(resolveSurfaceToolFormId(tp, store)).toBe("8.门诊记录")
    expect(collectSurfaceFormIssues([{ part: tp }], store, "s1")).toHaveLength(0)
  })
})
