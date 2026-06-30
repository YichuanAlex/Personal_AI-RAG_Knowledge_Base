import { describe, expect, test } from "vitest"

import {
  coerceEpochMs,
  computePartWallClockSeconds,
  isTurnWallClockLive,
  isTurnWallClockSettled,
  normalizeEpochMs,
  resolveTurnEndMs,
} from "../src/sesturn/turnTimeUtils"
import { computeTurnTotalWallClockSeconds, computeTurnActiveWallClockSeconds } from "../src/sesturn/turnActivitySummary"
import type { AssistantMessage } from "../src/shared/sdk/client"

describe("turnTimeUtils", () => {
  test("normalizeEpochMs keeps relative millisecond offsets", () => {
    expect(normalizeEpochMs(1000)).toBe(1000)
    expect(normalizeEpochMs(45_000)).toBe(45_000)
  })

  test("normalizeEpochMs converts 10-digit epoch seconds", () => {
    expect(normalizeEpochMs(1_700_000_000)).toBe(1_700_000_000_000)
  })

  test("normalizeEpochMs keeps 13-digit epoch milliseconds", () => {
    expect(normalizeEpochMs(1_700_000_000_000)).toBe(1_700_000_000_000)
  })

  test("coerceEpochMs parses numeric strings", () => {
    expect(coerceEpochMs("1700000000")).toBe(1_700_000_000_000)
    expect(coerceEpochMs("1700000000000")).toBe(1_700_000_000_000)
  })

  test("computePartWallClockSeconds from relative part timestamps", () => {
    const seconds = computePartWallClockSeconds([
      {
        part: {
          id: "r1",
          type: "reasoning",
          text: "a",
          time: { start: 1_000, end: 12_000 },
        },
      },
      {
        part: {
          type: "tool",
          id: "t1",
          tool: "grep",
          state: { status: "completed", time: { start: 12_000, end: 35_000 } },
        },
      },
    ])
    expect(seconds).toBe(34)
  })

  test("computePartWallClockSeconds uses now for running tools when requested", () => {
    const seconds = computePartWallClockSeconds(
      [
        {
          part: {
            type: "tool",
            id: "t1",
            tool: "mcp_call",
            state: { status: "running", time: { start: 10_000 } },
          },
        },
        {
          part: {
            type: "tool",
            id: "t2",
            tool: "mcp_help",
            state: { status: "completed", time: { start: 10_000, end: 20_000 } },
          },
        },
      ],
      { useNowIfIncomplete: true, now: 50_000 },
    )
    expect(seconds).toBe(40)
  })
})

describe("computeTurnTotalWallClockSeconds", () => {
  test("user message to assistant completed", () => {
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        time: { created: 1_700_000_000_000, completed: 1_700_000_012_000 },
      },
    ] as AssistantMessage[]

    expect(computeTurnTotalWallClockSeconds(1_700_000_000_000, messages)).toBe(12)
  })

  test("supports second-precision epoch timestamps", () => {
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        time: { created: 1_700_000_000, completed: 1_700_000_012 },
      },
    ] as AssistantMessage[]

    expect(computeTurnTotalWallClockSeconds(1_700_000_000, messages)).toBe(12)
  })

  test("resolveTurnEndMs uses now for incomplete assistant messages when streaming", () => {
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        time: { created: 10_000 },
      },
    ] as AssistantMessage[]

    expect(resolveTurnEndMs(messages, { useNowIfIncomplete: true, now: 25_000 })).toBe(25_000)
    expect(resolveTurnEndMs(messages)).toBe(10_000)
  })

  test("computeTurnTotalWallClockSeconds grows while assistant message is incomplete", () => {
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        time: { created: 5_000 },
      },
    ] as AssistantMessage[]

    expect(
      computeTurnTotalWallClockSeconds(1_000, messages, { useNowIfIncomplete: true, now: 9_000 }),
    ).toBe(8)
  })

  test("resolveTurnEndMs keeps ticking after step-finish while turn still open", () => {
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        finish: "tool-calls",
        time: { created: 1_000, completed: 24_000 },
      },
    ] as AssistantMessage[]

    expect(isTurnWallClockSettled(messages)).toBe(false)
    expect(resolveTurnEndMs(messages, { useNowIfIncomplete: true, now: 39_000 })).toBe(39_000)
    expect(resolveTurnEndMs(messages)).toBe(24_000)
  })

  test("isTurnWallClockLive only when working and not settled or awaiting user", () => {
    expect(isTurnWallClockLive(false, false, false)).toBe(false)
    expect(isTurnWallClockLive(true, false, false)).toBe(true)
    expect(isTurnWallClockLive(true, true, false)).toBe(false)
    expect(isTurnWallClockLive(true, false, true)).toBe(false)
  })

  test("resolveTurnEndMs stops at completed when turn is end-turn", () => {
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        finish: "end-turn",
        time: { created: 1_000, completed: 132_000 },
      },
    ] as AssistantMessage[]

    expect(isTurnWallClockSettled(messages)).toBe(true)
    expect(resolveTurnEndMs(messages, { useNowIfIncomplete: true, now: 200_000 })).toBe(132_000)
  })

  test("multi-step turn wall clock exceeds first step completed while streaming", () => {
    const userCreated = 1_000
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        finish: "tool-calls",
        time: { created: 2_000, completed: 24_000 },
      },
    ] as AssistantMessage[]

    expect(
      computeTurnTotalWallClockSeconds(userCreated, messages, {
        useNowIfIncomplete: true,
        now: 45_000,
      }),
    ).toBe(44)
  })

  test("multi-step turn wall clock freezes at last completed when not live", () => {
    const userCreated = 1_000
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        finish: "tool-calls",
        time: { created: 2_000, completed: 24_000 },
      },
    ] as AssistantMessage[]

    expect(
      computeTurnTotalWallClockSeconds(userCreated, messages, {
        useNowIfIncomplete: false,
        now: 120_000,
      }),
    ).toBe(23)
  })

  test("computeTurnActiveWallClockSeconds excludes user interaction wait", () => {
    const userCreated = 1_000
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        finish: "end-turn",
        time: { created: 2_000, completed: 321_000 },
      },
    ] as AssistantMessage[]

    const flatItems = [
      {
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 2_000, end: 12_000 },
        },
      },
      {
        part: {
          id: "s1",
          type: "tool",
          tool: "await_surface",
          state: { status: "completed", time: { start: 12_000, end: 312_000 } },
        },
      },
      {
        part: {
          id: "r2",
          type: "reasoning",
          time: { start: 312_000, end: 320_000 },
        },
      },
    ]

    expect(computeTurnTotalWallClockSeconds(userCreated, messages)).toBe(320)
    expect(
      computeTurnActiveWallClockSeconds(userCreated, messages, { flatItems }),
    ).toBe(20)
  })

  test("computeTurnActiveWallClockSeconds keeps sessionExcluded through settle", () => {
    const userCreated = 1_000
    const messages = [
      {
        id: "a1",
        sessionID: "s1",
        role: "assistant",
        finish: "end-turn",
        time: { created: 2_000, completed: 321_000 },
      },
    ] as AssistantMessage[]

    expect(
      computeTurnActiveWallClockSeconds(userCreated, messages, {
        flatItems: [],
        additionalExcludedWaitMs: 300_000,
      }),
    ).toBe(20)
  })
})
