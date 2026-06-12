import { describe, expect, test } from "vitest"
import { extractUserTurnPreview } from "../src/sesturn/turnRailPreview"
import type { SessionDataStore } from "../src/session/SessionDataContext"

describe("turnRailPreview", () => {
  test("extractUserTurnPreview returns first visible text part", () => {
    const store = {
      part: {
        u1: [
          { type: "text", id: "t1", text: "  生成 PPT 报告  ", ignored: false },
        ],
      },
    } as unknown as SessionDataStore

    expect(extractUserTurnPreview("u1", store)).toBe("生成 PPT 报告")
  })

  test("extractUserTurnPreview skips ignored parts", () => {
    const store = {
      part: {
        u1: [
          { type: "text", id: "t1", text: "hidden", ignored: true },
          { type: "text", id: "t2", text: "可见问题" },
        ],
      },
    } as unknown as SessionDataStore

    expect(extractUserTurnPreview("u1", store)).toBe("可见问题")
  })
})
