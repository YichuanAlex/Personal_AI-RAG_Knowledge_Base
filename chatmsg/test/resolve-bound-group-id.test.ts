import { describe, expect, it } from "vitest"
import { resolveBoundGroupId } from "../src/session/SessionApi"

describe("resolveBoundGroupId", () => {
  it("prefers top-level groupId", () => {
    expect(
      resolveBoundGroupId({
        bound: true,
        groupId: "stock-team",
        group: { id: "other", displayName: "x" },
      }),
    ).toBe("stock-team")
  })

  it("falls back to group summary id when GSS cleared groupId", () => {
    expect(
      resolveBoundGroupId({
        bound: true,
        groupId: undefined,
        group: { id: "stock-team", displayName: "短线操盘" },
      }),
    ).toBe("stock-team")
  })
})
