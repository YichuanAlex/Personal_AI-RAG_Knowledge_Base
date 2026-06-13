import { describe, expect, test } from "vitest"

import {
  buildTurnCurrentAction,
  findLatestActiveToolPart,
  resolveTurnCurrentAction,
} from "../src/sesturn/turnCurrentAction"
import type { ToolPart } from "../src/shared/sdk/client"

const t = (key: string, params?: Record<string, string | number>) => {
  if (key === "ui.sessionTurn.currentAction.reading") return `正在读取 ${params?.target ?? ""}`
  if (key === "ui.sessionTurn.currentAction.callingServer") return `正在调用 ${params?.server ?? ""}`
  if (key === "ui.sessionTurn.currentAction.fileFallback") return "文件"
  return key
}

describe("turnCurrentAction", () => {
  test("findLatestActiveToolPart prefers the last running tool", () => {
    const items = [
      {
        messageID: "m1",
        part: {
          type: "tool",
          id: "p1",
          tool: "read",
          state: { status: "completed" },
        } as ToolPart,
      },
      {
        messageID: "m1",
        part: {
          type: "tool",
          id: "p2",
          tool: "read",
          state: { status: "running" },
          input: { filePath: "/repo/a.md" },
        } as ToolPart,
      },
    ]

    const part = findLatestActiveToolPart(items)
    expect(part?.id).toBe("p2")
  })

  test("buildTurnCurrentAction formats read and mcp labels", () => {
    const read = buildTurnCurrentAction(
      {
        type: "tool",
        id: "r1",
        tool: "read",
        state: { status: "running" },
        input: { filePath: "/repo/clinical.md" },
      } as ToolPart,
      t,
    )
    expect(read.statusText).toBe("正在读取 clinical.md")
    expect(read.icon).toBe("glasses")

    const mcp = buildTurnCurrentAction(
      {
        type: "tool",
        id: "m1",
        tool: "rest_query",
        metadata: { kind: "mcp", mcpServer: "rest" },
        state: { status: "pending" },
      } as ToolPart,
      t,
    )
    expect(mcp.statusText).toBe("正在调用 rest")
    expect(mcp.icon).toBe("mcp")
  })

  test("resolveTurnCurrentAction returns undefined when no active tool", () => {
    expect(
      resolveTurnCurrentAction(
        [
          {
            messageID: "m1",
            part: {
              type: "tool",
              id: "p1",
              tool: "read",
              state: { status: "completed" },
            } as ToolPart,
          },
        ],
        t,
      ),
    ).toBeUndefined()
  })
})
