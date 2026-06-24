import { describe, expect, test } from "vitest"
import type { AssistantMessage } from "../shared/sdk/client"
import {
  MODEL_WAIT_FOOTER_VISIBLE_LIMIT,
  computeModelWaitStats,
  formatModelWaitFooterLine,
  isAwaitingModelResponse,
} from "../src/sesturn/turnModelWaitStats"

const t = (key: string, params?: Record<string, string | number>) => {
  if (key === "ui.sessionTurn.process.modelWait") {
    return `首帧 ${params?.items}/共${params?.totalSeconds}s${params?.suffix ?? ""}`
  }
  return key
}

describe("turnModelWaitStats", () => {
  test("aggregates multiple step-start ttft waits", () => {
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const allPartsByMessage = {
      m1: [
        { id: "ss1", type: "step-start", metadata: { ttftMs: 3000 } },
        { id: "ss2", type: "step-start", metadata: { ttftMs: 12_000 } },
        { id: "ss3", type: "step-start", metadata: { ttftMs: 8000 } },
      ],
    }
    const stats = computeModelWaitStats(messages, { allPartsByMessage })
    expect(stats.waitsSeconds).toEqual([3, 12, 8])
    expect(stats.totalSeconds).toBe(23)
    expect(formatModelWaitFooterLine(stats, t)).toBe("首帧 3s·12s·8s/共23s")
  })

  test("formats first eight waits and truncates with count", () => {
    const waitsSeconds = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]
    const totalSeconds = waitsSeconds.reduce((a, b) => a + b, 0)
    const line = formatModelWaitFooterLine({ waitsSeconds, totalSeconds }, t)
    expect(MODEL_WAIT_FOOTER_VISIBLE_LIMIT).toBe(8)
    expect(line).toBe("首帧 1s·2s·3s·4s·5s·6s·7s·8s …/共55s（10次）")
  })

  test("live wait before first step-start uses user message clock", () => {
    const userCreated = 10_000
    const now = 13_500
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const stats = computeModelWaitStats(messages, {
      userMessageCreated: userCreated,
      useNowIfIncomplete: true,
      now,
      allPartsByMessage: { m1: [] },
    })
    expect(stats.waitsSeconds).toEqual([4])
    expect(stats.totalSeconds).toBe(4)
  })

  test("live wait on open first step-start keeps user message anchor", () => {
    const userCreated = 10_000
    const now = 17_000
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const allPartsByMessage = {
      m1: [
        { id: "ss1", type: "step-start", time: { start: 16_500 } },
      ],
    }
    const stats = computeModelWaitStats(messages, {
      userMessageCreated: userCreated,
      useNowIfIncomplete: true,
      now,
      allPartsByMessage,
    })
    expect(stats.waitsSeconds).toEqual([7])
    expect(stats.totalSeconds).toBe(7)
  })

  test("live wait on open step-start without ttftMs", () => {
    const started = 20_000
    const now = 32_000
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const allPartsByMessage = {
      m1: [
        { id: "ss1", type: "step-start", metadata: { ttftMs: 2000 }, time: { start: 10_000 } },
        { id: "ss2", type: "step-start", time: { start: started } },
      ],
    }
    const stats = computeModelWaitStats(messages, {
      useNowIfIncomplete: true,
      now,
      allPartsByMessage,
    })
    expect(stats.waitsSeconds).toEqual([2, 12])
    expect(stats.totalSeconds).toBe(14)
  })

  test("isAwaitingModelResponse when last step-start has no ttft", () => {
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const allPartsByMessage = {
      m1: [
        { id: "ss1", type: "step-start", metadata: { ttftMs: 1000 } },
        { id: "ss2", type: "step-start", time: { start: Date.now() - 5000 } },
      ],
    }
    expect(isAwaitingModelResponse([], messages, {
      working: true,
      allPartsByMessage,
    })).toBe(true)
    expect(isAwaitingModelResponse([], messages, {
      working: true,
      allPartsByMessage: {
        m1: [
          { id: "ss1", type: "step-start", metadata: { ttftMs: 1000 } },
          { id: "ss2", type: "step-start", metadata: { ttftMs: 2000 } },
        ],
      },
    })).toBe(true)
  })

  test("isAwaitingModelResponse before any step-start while working", () => {
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    expect(isAwaitingModelResponse([], messages, {
      working: true,
      userMessageCreated: Date.now() - 2000,
      allPartsByMessage: { m1: [] },
    })).toBe(true)
    expect(isAwaitingModelResponse([], messages, { working: false, userMessageCreated: Date.now() })).toBe(false)
  })

  test("isAwaitingModelResponse false while tool is running", () => {
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const items = [{
      messageID: "m1",
      message: messages[0],
      part: {
        id: "tool1",
        type: "tool" as const,
        state: { status: "running" as const },
      },
    }]
    expect(isAwaitingModelResponse(items, messages, {
      working: true,
      allPartsByMessage: {
        m1: [
          { id: "ss1", type: "step-start", metadata: { ttftMs: 1000 } },
        ],
      },
    })).toBe(false)
  })

  test("isAwaitingModelResponse true with empty reasoning shell after ttft", () => {
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const items = [{
      messageID: "m1",
      message: messages[0],
      part: { id: "r2", type: "reasoning" as const, text: "" },
    }]
    expect(isAwaitingModelResponse(items, messages, {
      working: true,
      allPartsByMessage: {
        m1: [
          { id: "ss1", type: "step-start", metadata: { ttftMs: 1000 } },
          { id: "ss2", type: "step-start" },
          { id: "r2", type: "reasoning", text: "" },
        ],
      },
    })).toBe(true)
  })

  test("isAwaitingModelResponse true between tool rounds", () => {
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const items = [{
      messageID: "m1",
      message: messages[0],
      part: {
        id: "tool1",
        type: "tool" as const,
        state: { status: "completed" as const },
      },
    }]
    expect(isAwaitingModelResponse(items, messages, {
      working: true,
      allPartsByMessage: {
        m1: [
          { id: "ss1", type: "step-start", metadata: { ttftMs: 1000 } },
          { id: "tool1", type: "tool", state: { status: "completed" } },
        ],
      },
    })).toBe(true)
  })

  test("isAwaitingModelResponse false when final response has started", () => {
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const items = [{
      messageID: "m1",
      message: messages[0],
      part: {
        id: "r1",
        type: "reasoning" as const,
        text: "done thinking",
        time: { start: 1, end: 2 },
      },
    }]
    expect(isAwaitingModelResponse(items, messages, {
      working: true,
      hasFinalResponse: true,
      allPartsByMessage: {
        m1: [
          { id: "ss1", type: "step-start", metadata: { ttftMs: 1000 } },
          items[0].part,
          { id: "t1", type: "text", text: "hello", metadata: { segment: "response" } },
        ],
      },
    })).toBe(false)
  })

  test("isAwaitingModelResponse false after reasoning ends without another model round", () => {
    const messages = [{ id: "m1", sessionID: "s1", role: "assistant" }] as AssistantMessage[]
    const items = [{
      messageID: "m1",
      message: messages[0],
      part: {
        id: "r1",
        type: "reasoning" as const,
        text: "thought",
        time: { start: 1, end: 2 },
      },
    }]
    expect(isAwaitingModelResponse(items, messages, {
      working: true,
      allPartsByMessage: {
        m1: [
          { id: "ss1", type: "step-start", metadata: { ttftMs: 1000 } },
          items[0].part,
        ],
      },
    })).toBe(false)
  })
})
