import { describe, expect, test } from "vitest"
import { computeTurnPhaseStats, buildPhaseStatSegments, FOOTER_PHASE_SEGMENT_OPTIONS, resolveAwaitingFirstFrameSubtitle, resolveTtftWallClockSeconds, isAwaitingFirstFrame } from "../src/sesturn/turnPhaseStats"
import type { AssistantMessage } from "../shared/sdk/client"

const t = (key: string, params?: Record<string, string | number>) => {
  if (key === "ui.sessionTurn.process.compactFor") return `压缩 ${params?.seconds} 秒`
  if (key === "ui.sessionTurn.process.toolsFor") return `工具 ${params?.seconds} 秒`
  if (key === "ui.sessionTurn.reasoning.thoughtFor") return `已思考 ${params?.seconds} 秒`
  if (key === "ui.sessionTurn.process.textFor") return `输出 ${params?.seconds} 秒`
  return key
}

describe("turnPhaseStats", () => {
  test("aggregates ttft, reasoning, tool, text, and compact durations", () => {
    const messages = [{ id: "m1" }] as AssistantMessage[]
    const items = [
      {
        messageID: "m1",
        message: messages[0],
        part: {
          id: "r1",
          type: "reasoning" as const,
          text: "think",
          time: { start: 1000, end: 6000 },
        },
      },
      {
        messageID: "m1",
        message: messages[0],
        part: {
          id: "tool1",
          type: "tool" as const,
          tool: "bash",
          callID: "c1",
          state: {
            status: "completed" as const,
            time: { start: 7000, end: 19000 },
          },
        },
      },
      {
        messageID: "m1",
        message: messages[0],
        part: {
          id: "t1",
          type: "text" as const,
          text: "hi",
          time: { start: 20000, end: 26000 },
        },
      },
    ]

    const stats = computeTurnPhaseStats(items, messages, {
      allPartsByMessage: {
        m1: [
          {
            id: "ss1",
            type: "step-start",
            metadata: { ttftMs: 1200 },
          } as any,
        ],
      },
      compactPhase: { lastDurationMs: 8000 },
    })

    expect(stats.ttftSeconds).toBe(2)
    expect(stats.reasoningSeconds).toBe(5)
    expect(stats.toolSeconds).toBe(12)
    expect(stats.textSeconds).toBe(6)
    expect(stats.compactSeconds).toBe(8)

    const segments = buildPhaseStatSegments(stats, t)
    expect(segments).toContain("压缩 8 秒")
    expect(segments).toContain("工具 12 秒")
  })

  test("uses live elapsed for active compact phase", () => {
    const now = Date.now()
    const stats = computeTurnPhaseStats([], [], {
      compactPhase: { active: true, startedAt: now - 3500 },
      useNowIfIncomplete: true,
    })
    expect(stats.compactSeconds).toBeGreaterThanOrEqual(3)
  })

  test("freezes text duration at message completed when session idle", () => {
    const messages = [{
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000, completed: 11_000 },
    }] as AssistantMessage[]
    const items = [{
      messageID: "m1",
      message: messages[0],
      part: {
        id: "t1",
        type: "text" as const,
        text: "hello",
        time: { start: 5_000 },
      },
    }]
    const live = computeTurnPhaseStats(items, messages, { useNowIfIncomplete: true })
    expect(live.textSeconds).toBeGreaterThan(1000)
    const settled = computeTurnPhaseStats(items, messages, { useNowIfIncomplete: false })
    expect(settled.textSeconds).toBe(6)
  })

  test("resolveAwaitingFirstFrameSubtitle before first content arrives", () => {
    const userCreated = Date.now() - 8_000
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const line = resolveAwaitingFirstFrameSubtitle([], messages, (key, params) => {
      if (key === "ui.sessionTurn.process.phase.awaitingTtft") {
        return `等待首帧 · ${params?.seconds} 秒`
      }
      return key
    }, {
      working: true,
      userMessageCreated: userCreated,
    })
    expect(line).toMatch(/^等待首帧 · \d+ 秒$/)
  })

  test("buildPhaseStatSegments omits text for footer options", () => {
    const stats = {
      ttftSeconds: 3,
      reasoningSeconds: 10,
      toolSeconds: 5,
      textSeconds: 99,
      compactSeconds: 0,
      processSeconds: 20,
    }
    const segments = buildPhaseStatSegments(stats, t, FOOTER_PHASE_SEGMENT_OPTIONS)
    expect(segments[0]).toBe("已思考 10 秒")
    expect(segments).toContain("已思考 10 秒")
    expect(segments).toContain("工具 5 秒")
    expect(segments).not.toContain("输出 99 秒")
  })

  test("resolveTtftWallClockSeconds from user message to first reasoning", () => {
    const messages = [{
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 12_000 },
    }] as AssistantMessage[]
    const items = [{
      messageID: "m1",
      message: messages[0],
      part: {
        id: "r1",
        type: "reasoning" as const,
        time: { start: 17_000, end: 20_000 },
      },
    }]
    expect(resolveTtftWallClockSeconds(items, messages, 10_000)).toBe(2)
  })

  test("computeTurnPhaseStats falls back to wall clock ttft without step-start metadata", () => {
    const messages = [{
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 15_000 },
    }] as AssistantMessage[]
    const items = [{
      messageID: "m1",
      message: messages[0],
      part: {
        id: "r1",
        type: "reasoning" as const,
        time: { start: 20_000, end: 25_000 },
      },
    }]
    const stats = computeTurnPhaseStats(items, messages, { userMessageCreated: 10_000 })
    expect(stats.ttftSeconds).toBe(5)
  })

  test("isAwaitingFirstFrame before first content", () => {
    const userCreated = Date.now() - 3_000
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    expect(isAwaitingFirstFrame([], messages, {
      working: true,
      userMessageCreated: userCreated,
    })).toBe(true)
    expect(isAwaitingFirstFrame([], messages, { working: false, userMessageCreated: userCreated })).toBe(false)
  })

  test("isAwaitingFirstFrame true between tool rounds when last step-start already has ttft", () => {
    const userCreated = Date.now() - 3_000
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const allPartsByMessage = {
      m1: [
        {
          id: "ss1",
          type: "step-start" as const,
          metadata: { ttftMs: 2000 },
        },
      ],
    }
    expect(isAwaitingFirstFrame([], messages, {
      working: true,
      userMessageCreated: userCreated,
      allPartsByMessage,
    })).toBe(true)
  })
})
