import { describe, expect, test } from "vitest"

import {
  hasActiveToolInProcess,
  resolveProcessHeaderState,
} from "../src/sesturn/turnProcessHeader"
import type { Part as PartType } from "../src/shared/sdk/client"

const t = (key: string) => {
  const map: Record<string, string> = {
    "ui.sessionTurn.process.phase.awaiting": "思考中",
    "ui.sessionTurn.process.phase.awaitingTtft": "等待首帧",
    "ui.sessionTurn.process.phase.compacting": "压缩上下文中",
    "ui.sessionTurn.process.phase.reasoning": "推理中",
    "ui.sessionTurn.process.phase.tooling": "正在调用工具",
    "ui.sessionTurn.process.phase.continuing": "处理中",
  }
  return map[key] ?? key
}

describe("resolveProcessHeaderState", () => {
  test("shows compact subtitle when compaction is active", () => {
    const state = resolveProcessHeaderState({
      working: true,
      hasContent: false,
      flatItems: [],
      processGroups: [],
      canCollapse: false,
      compactPhase: { active: true, startedAt: Date.now() - 5000 },
      t,
    })
    expect(state.phase).toBe("compact")
    expect(state.subtitle).toContain("压缩上下文中")
  })

  test("shows awaiting subtitle when working without content", () => {
    const state = resolveProcessHeaderState({
      working: true,
      hasContent: false,
      flatItems: [],
      processGroups: [],
      canCollapse: false,
      t,
    })
    expect(state.phase).toBe("awaiting")
    expect(state.subtitle).toBe("思考中")
    expect(state.showSubtitleShimmer).toBe(true)
  })

  test("shows tooling subtitle when mcp group is busy", () => {
    const state = resolveProcessHeaderState({
      working: true,
      hasContent: true,
      flatItems: [
        { part: { id: "r1", type: "reasoning", text: "x", time: { start: 1, end: 2 } } as PartType },
      ],
      processGroups: [
        {
          kind: "mcp",
          parts: [{ part: { id: "m1", type: "tool", tool: "mcp_call", state: { status: "running" } } as PartType }],
        },
      ],
      canCollapse: false,
      t,
    })
    expect(state.phase).toBe("tooling")
    expect(state.subtitle).toBe("正在调用工具")
    expect(state.showSubtitleShimmer).toBe(true)
  })

  test("shows continuing subtitle when mcp finished but turn still working", () => {
    const state = resolveProcessHeaderState({
      working: true,
      hasContent: true,
      flatItems: [
        { part: { id: "r1", type: "reasoning", text: "x", time: { start: 1, end: 6 } } as PartType },
        { part: { id: "m1", type: "tool", tool: "mcp_call", state: { status: "completed" } } as PartType },
      ],
      processGroups: [
        {
          kind: "mcp",
          parts: [{ part: { id: "m1", type: "tool", tool: "mcp_call", state: { status: "completed" } } as PartType }],
        },
      ],
      canCollapse: false,
      t,
    })
    expect(state.phase).toBe("continuing")
    expect(state.subtitle).toBe("处理中")
    expect(state.showSubtitleShimmer).toBe(false)
    expect(state.headerDotActive).toBe(true)
  })

  test("prefers live summary stats over generic phase label while streaming", () => {
    const state = resolveProcessHeaderState({
      working: true,
      hasContent: true,
      flatItems: [
        { part: { id: "r1", type: "reasoning", text: "x", time: { start: 1, end: 6 } } as PartType },
        { part: { id: "m1", type: "tool", tool: "mcp_call", state: { status: "completed" } } as PartType },
      ],
      processGroups: [
        {
          kind: "mcp",
          parts: [{ part: { id: "m1", type: "tool", tool: "mcp_call", state: { status: "completed" } } as PartType }],
        },
      ],
      canCollapse: false,
      summaryLine: "首帧 2 秒、已思考 10 秒、工具 40 秒、技能 1 次、总耗时 49 秒",
      t: (key) => {
        if (key === "ui.sessionTurn.process.summaryEmpty") return "已执行若干步骤"
        return t(key)
      },
    })
    expect(state.subtitle).toBe("首帧 2 秒、已思考 10 秒、工具 40 秒、技能 1 次、总耗时 49 秒")
    expect(state.showSubtitleShimmer).toBe(false)
  })
})

describe("hasActiveToolInProcess", () => {
  test("detects running tool inside mcp group", () => {
    expect(
      hasActiveToolInProcess({
        working: true,
        flatItems: [],
        processGroups: [
          {
            kind: "mcp",
            parts: [{ part: { id: "m1", type: "tool", state: { status: "pending" } } as PartType }],
          },
        ],
      }),
    ).toBe(true)
  })
})
