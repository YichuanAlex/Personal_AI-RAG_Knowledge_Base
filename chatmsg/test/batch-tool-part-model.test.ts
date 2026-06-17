import { describe, expect, test } from "vitest"

import { buildBatchItems } from "../src/msgpart/tools/interact/batchToolPartModel"

describe("batchToolPartModel", () => {
  test("extracts read path from batch child arguments", () => {
    const items = buildBatchItems(
      {
        tool_calls: [
          {
            tool: "read",
            arguments: {
              path: "/repo/src/MemoryStore.java",
            },
          },
        ],
      },
      JSON.stringify({
        results: [
          {
            tool: "read",
            status: "success",
            result: "ok",
          },
        ],
      }),
    )

    expect(items).toHaveLength(1)
    expect(items[0]?.tool).toBe("read")
    expect(items[0]?.input).toEqual({ path: "/repo/src/MemoryStore.java" })
  })

  test("extracts read path from JSON string arguments", () => {
    const items = buildBatchItems(
      {
        tool_calls: [
          {
            name: "read",
            arguments: JSON.stringify({
              path: "/repo/src/MemoryWorkspaceScope.java",
            }),
          },
        ],
      },
      undefined,
    )

    expect(items[0]?.tool).toBe("read")
    expect(items[0]?.input).toEqual({ path: "/repo/src/MemoryWorkspaceScope.java" })
  })
})
