import { describe, expect, test, beforeEach } from "vitest"
import type { AssistantMessage, ReasoningPart, TextPart, ToolPart } from "../src/shared/sdk/client"
import {
  captureTurnProcessSnapshot,
  clearTurnProcessSnapshots,
  ensureProcessSegmentForSettledTurn,
  flatItemsWithSnapshotFallback,
  getTurnProcessSnapshot,
  shouldCaptureTurnProcessSnapshot,
} from "../src/sesturn/turnProcessTurnSnapshot"
import { computeTurnActivityStats } from "../src/sesturn/turnActivitySummary"

const t = (key: string, params?: Record<string, string | number>) => {
  if (key === "ui.sessionTurn.process.elapsedFor" && params?.seconds) {
    return `总耗时 ${params.seconds} 秒`
  }
  if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
    return `已思考 ${params.seconds} 秒`
  }
  if (key === "ui.sessionTurn.process.summaryEmpty") {
    return "已执行若干步骤"
  }
  return key
}

const assistant = {
  id: "msg_asst",
  sessionID: "sess",
  role: "assistant",
  time: { created: 1_000, completed: 5_000 },
} as AssistantMessage

beforeEach(() => clearTurnProcessSnapshots())

describe("turnProcessTurnSnapshot — step-only todo turns", () => {
  test("shouldCapture when turn has text but no reasoning part", () => {
    const flat = [
      {
        messageID: assistant.id,
        message: assistant,
        part: { id: "step1", type: "step-start" as const },
      },
      {
        messageID: assistant.id,
        message: assistant,
        part: { id: "txt1", type: "text", text: "## h2" } as TextPart,
      },
    ]
    expect(shouldCaptureTurnProcessSnapshot(flat, [assistant])).toBe(true)
  })

  test("capture + fallback for step-only turn without reasoning part", () => {
    const userId = "msg_user_h2"
    const flat = [
      {
        messageID: assistant.id,
        message: assistant,
        part: { id: "step1", type: "step-start" as const },
      },
      {
        messageID: assistant.id,
        message: assistant,
        part: { id: "txt1", type: "text", text: "## h2" } as TextPart,
      },
    ]
    captureTurnProcessSnapshot({
      userMessageId: userId,
      flatItems: flat,
      assistantMessages: [assistant],
      t,
    })
    const snap = getTurnProcessSnapshot(userId)
    expect(snap?.processSeconds).toBeGreaterThan(0)
    expect(snap?.summaryLine).toBeDefined()
    expect(snap?.summaryLine).not.toContain("总耗时")

    const withFallback = flatItemsWithSnapshotFallback([], userId, [assistant])
    expect(withFallback).toHaveLength(1)
    expect(withFallback[0]?.part.type).toBe("reasoning")
  })

  test("computeTurnActivityStats uses assistant message duration when no timed parts", () => {
    const stats = computeTurnActivityStats(
      [
        {
          messageID: assistant.id,
          message: assistant,
          part: { id: "txt1", type: "text", text: "ok" } as TextPart,
        },
      ],
      [assistant],
    )
    expect(stats.reasoningSeconds).toBe(0)
    expect(stats.processSeconds).toBe(4)
  })

  test("does not overwrite snapshot when compaction strips part timestamps", () => {
    const userId = "msg_user_compact"
    const flatRich = [
      {
        messageID: assistant.id,
        message: assistant,
        part: {
          id: "r1",
          type: "reasoning",
          text: "thought",
          time: { start: 1_000, end: 12_000 },
        } as ReasoningPart,
      },
      {
        messageID: assistant.id,
        message: assistant,
        part: {
          type: "tool",
          id: "t1",
          tool: "grep",
          state: { status: "completed", time: { start: 12_000, end: 30_000 } },
        } as ToolPart,
      },
    ]
    captureTurnProcessSnapshot({
      userMessageId: userId,
      flatItems: flatRich,
      assistantMessages: [assistant],
      t,
    })
    const snap = getTurnProcessSnapshot(userId)
    expect(snap?.summaryLine).toBeDefined()
    expect(snap?.summaryLine).not.toContain("已思考")
    expect(snap?.summaryLine).not.toContain("总耗时")

    captureTurnProcessSnapshot({
      userMessageId: userId,
      flatItems: [
        {
          messageID: assistant.id,
          message: assistant,
          part: { id: "r1", type: "reasoning", text: "" } as ReasoningPart,
        },
      ],
      assistantMessages: [assistant],
      t,
    })
    const after = getTurnProcessSnapshot(userId)
    expect(after?.summaryLine).toBe(snap?.summaryLine)
    expect(after?.processSeconds).toBe(snap?.processSeconds)
  })

  test("flatItemsWithSnapshotFallback works before snapshot is captured", () => {
    const userId = "msg_user_pre_snap"
    const flat = [
      {
        messageID: assistant.id,
        message: assistant,
        part: { id: "step1", type: "step-start" as const },
      },
      {
        messageID: assistant.id,
        message: assistant,
        part: { id: "txt1", type: "text", text: "ok" } as TextPart,
      },
    ]
    const withFallback = flatItemsWithSnapshotFallback([], userId, [assistant], flat)
    expect(withFallback).toHaveLength(1)
    expect(withFallback[0]?.part.type).toBe("reasoning")
  })

  test("ensureProcessSegmentForSettledTurn inserts process segment for step-only turn", () => {
    const userId = "msg_user_seg"
    const flat = [
      {
        messageID: assistant.id,
        message: assistant,
        part: { id: "txt1", type: "text", text: "ok" } as TextPart,
      },
    ]
    const segments = ensureProcessSegmentForSettledTurn([], {
      userMessageId: userId,
      flatItems: flat,
      assistantMessages: [assistant],
      working: false,
    })
    expect(segments).toHaveLength(1)
    expect(segments[0]?.kind).toBe("process")
  })
})
