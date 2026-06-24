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

  test("maps durationMs from batch results to durationSeconds", () => {
    const items = buildBatchItems(
      {
        tool_calls: [
          { tool: "mcp_help", arguments: { tool_key: "foo" } },
          { tool: "mcp_call", arguments: { tool_key: "foo", arguments: "{}" } },
        ],
      },
      JSON.stringify({
        results: [
          { tool: "mcp_help", status: "success", result: "{}", durationMs: 500 },
          { tool: "mcp_call", status: "success", result: "ok", durationMs: 2500 },
        ],
      }),
    )

    expect(items[0]?.durationSeconds).toBe(1)
    expect(items[1]?.durationSeconds).toBe(3)
  })

  test("distributes parent duration when per-item durationMs is missing", () => {
    const items = buildBatchItems(
      {
        tool_calls: [
          { tool: "mcp_call", arguments: { tool_key: "a" } },
          { tool: "mcp_call", arguments: { tool_key: "b" } },
          { tool: "mcp_help", arguments: { tool_key: "c" } },
          { tool: "mcp_help", arguments: { tool_key: "d" } },
        ],
      },
      JSON.stringify({
        results: [
          { tool: "mcp_call", status: "success", result: "ok" },
          { tool: "mcp_call", status: "success", result: "ok" },
          { tool: "mcp_help", status: "success", result: "{}" },
          { tool: "mcp_help", status: "success", result: "{}" },
        ],
      }),
      { fallbackTotalSeconds: 2 },
    )

    expect(items.map((it) => it.durationSeconds)).toEqual([1, 1, 1, 1])
  })

  test("prefers per-item durationMs over parent fallback", () => {
    const items = buildBatchItems(
      {
        tool_calls: [
          { tool: "read", arguments: { path: "/a" } },
          { tool: "read", arguments: { path: "/b" } },
        ],
      },
      JSON.stringify({
        results: [
          { tool: "read", status: "success", result: "a", durationMs: 3000 },
          { tool: "read", status: "success", result: "b" },
        ],
      }),
      { fallbackTotalSeconds: 10 },
    )

    expect(items[0]?.durationSeconds).toBe(3)
    expect(items[1]?.durationSeconds).toBe(7)
  })
})
