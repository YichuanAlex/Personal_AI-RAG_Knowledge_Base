import { describe, expect, it } from "vitest"
import { resolveToolPartError } from "../src/msgpart/tools/shared/resolveToolPartError"

const t = (key: string) => key

describe("resolveToolPartError", () => {
  it("returns dismiss for surface rejected", () => {
    const result = resolveToolPartError({
      status: "error",
      error: "SurfaceRejected: user closed",
      toolName: "await_surface",
      translate: t,
    })
    expect(result).toEqual({ kind: "dismiss", body: "ui.surface.dismissed" })
  })

  it("returns critical for db query failure", () => {
    const result = resolveToolPartError({
      status: "error",
      error: "Query execution failed: ORA-00942: table or view does not exist",
      toolName: "db_query",
      translate: t,
    })
    expect(result?.kind).toBe("critical")
    expect(result && "body" in result && result.body).toContain("ORA-00942")
  })

  it("returns critical from embedded output error when status is completed", () => {
    const result = resolveToolPartError({
      status: "completed",
      output: JSON.stringify({ error: "Query execution failed: ORA-00904" }),
      toolName: "db_query",
      translate: t,
    })
    expect(result).toEqual({ kind: "critical", body: "Query execution failed: ORA-00904" })
  })

  it("returns null when no error", () => {
    expect(
      resolveToolPartError({
        status: "completed",
        output: '{"rows":[]}',
        toolName: "db_query",
        translate: t,
      }),
    ).toBeNull()
  })
})
