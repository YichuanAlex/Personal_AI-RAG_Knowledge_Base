/**
 * 「本轮用时」扣除逻辑 — 场景回归（纯函数级本地测试）
 */
import { describe, expect, test } from "vitest"

import type { AssistantMessage, ToolPart } from "../src/shared/sdk/client"
import type { SessionDataStore } from "../src/session/SessionDataContext"
import { computeTurnActiveWallClockSeconds } from "../src/sesturn/turnActivitySummary"
import {
  computeUserInteractionWaitSeconds,
  isTurnAwaitingUserAction,
  isTurnAwaitingUserInput,
} from "../src/sesturn/turnProcessInteraction"
import { isTurnWallClockLive } from "../src/sesturn/turnTimeUtils"

function makeStore(overrides: Partial<SessionDataStore> = {}): SessionDataStore {
  return {
    session_status: {},
    message: {},
    part: {},
    ...overrides,
  } as SessionDataStore
}

function assistantDone(completedMs: number): AssistantMessage[] {
  return [
    {
      id: "a1",
      sessionID: "s1",
      role: "assistant",
      finish: "end-turn",
      time: { created: 2_000, completed: completedMs },
    } as AssistantMessage,
  ]
}

describe("turn active duration scenarios", () => {
  test("无交互：有效用时等于墙钟", () => {
    const userCreated = 1_000
    const messages = assistantDone(61_000)
    const flatItems = [
      {
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 2_000, end: 20_000 },
        },
      },
      {
        part: {
          id: "g1",
          type: "tool",
          tool: "grep",
          state: { status: "completed", time: { start: 20_000, end: 35_000 } },
        } as ToolPart,
      },
    ]
    expect(
      computeTurnActiveWallClockSeconds(userCreated, messages, { flatItems }),
    ).toBe(60)
    expect(isTurnAwaitingUserAction(makeStore(), "s1", ["a1"], flatItems)).toBe(false)
  })

  test("await_surface 填表 300s：只计 Agent 有效 20s", () => {
    const userCreated = 1_000
    const messages = assistantDone(321_000)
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
        } as ToolPart,
      },
      {
        part: {
          id: "r2",
          type: "reasoning",
          time: { start: 312_000, end: 320_000 },
        },
      },
    ]
    expect(computeUserInteractionWaitSeconds(flatItems)).toBe(300)
    expect(
      computeTurnActiveWallClockSeconds(userCreated, messages, { flatItems }),
    ).toBe(20)
  })

  test("ask_question + question 旧名：累计扣除", () => {
    const flatItems = [
      {
        part: {
          id: "q1",
          type: "tool",
          tool: "ask_question",
          state: { status: "completed", time: { start: 10_000, end: 40_000 } },
        } as ToolPart,
      },
      {
        part: {
          id: "q2",
          type: "tool",
          tool: "question",
          state: { status: "completed", time: { start: 50_000, end: 80_000 } },
        } as ToolPart,
      },
    ]
    expect(computeUserInteractionWaitSeconds(flatItems)).toBe(60)
    expect(
      computeTurnActiveWallClockSeconds(1_000, assistantDone(100_000), { flatItems }),
    ).toBe(39)
  })

  test("task 运行中：不算等人，墙钟继续走", () => {
    const flatItems = [
      {
        part: {
          id: "t1",
          type: "tool",
          tool: "task",
          callID: "c-task",
          state: { status: "running", time: { start: 10_000 } },
        } as ToolPart,
      },
    ]
    expect(isTurnAwaitingUserAction(makeStore(), "s1", ["a1"], flatItems)).toBe(false)
    expect(isTurnAwaitingUserInput(makeStore(), "s1", ["a1"], flatItems)).toBe(true)
    expect(isTurnWallClockLive(true, false, false)).toBe(true)
    expect(computeUserInteractionWaitSeconds(flatItems)).toBe(0)
  })

  test("task 120s + 前后 Agent 各 10s：有效 140s（不误扣 task）", () => {
    const userCreated = 1_000
    const messages = assistantDone(141_000)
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
          id: "t1",
          type: "tool",
          tool: "task",
          state: { status: "completed", time: { start: 12_000, end: 132_000 } },
        } as ToolPart,
      },
      {
        part: {
          id: "r2",
          type: "reasoning",
          time: { start: 132_000, end: 140_000 },
        },
      },
    ]
    expect(
      computeTurnActiveWallClockSeconds(userCreated, messages, { flatItems }),
    ).toBe(140)
  })

  test("display_surface + surface store：不算等人", () => {
    const part = {
      id: "d1",
      type: "tool",
      tool: "display_surface",
      callID: "c-d",
      state: { status: "running" },
    } as ToolPart
    const store = makeStore({
      surface: {
        s1: [{
          id: "sf1",
          sessionID: "s1",
          surfaceId: "panel",
          tool: { messageID: "a1", callID: "c-d" },
        }],
      },
    })
    expect(isTurnAwaitingUserAction(store, "s1", ["a1"], [{ part }])).toBe(false)
    expect(isTurnWallClockLive(true, false, false)).toBe(true)
  })

  test("permission 进行中 + 结算保留 sessionExcluded：不跳变", () => {
    const userCreated = 1_000
    const messages = assistantDone(331_000)
    const store = makeStore()
    const flatItems = [
      {
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 2_000, end: 15_000 },
        },
      },
      {
        part: {
          id: "b1",
          type: "tool",
          tool: "bash",
          callID: "c-bash",
          state: { status: "completed", time: { start: 15_000, end: 25_000 } },
        } as ToolPart,
      },
      {
        part: {
          id: "r2",
          type: "reasoning",
          time: { start: 325_000, end: 330_000 },
        },
      },
    ]

    const liveExcludedMs = 300_000
    expect(isTurnAwaitingUserAction(
      makeStore({
        permission: {
          s1: [{ id: "p1", sessionID: "s1", permission: "bash", tool: { messageID: "a1", callID: "c-bash" } }],
        },
      }),
      "s1",
      ["a1"],
      flatItems,
    )).toBe(true)

    expect(
      computeTurnActiveWallClockSeconds(userCreated, messages, {
        flatItems,
        store,
        sessionID: "s1",
        additionalExcludedWaitMs: liveExcludedMs,
      }),
    ).toBe(30)
  })

  test("permission pending 的 running bash：live 扣除等人段", () => {
    const store = makeStore({
      permission: {
        s1: [{ id: "p1", sessionID: "s1", permission: "bash", tool: { messageID: "a1", callID: "c1" } }],
      },
    })
    const flatItems = [
      {
        part: {
          id: "b1",
          type: "tool",
          tool: "bash",
          callID: "c1",
          state: { status: "running", time: { start: 10_000 } },
        } as ToolPart,
      },
    ]
    expect(
      computeUserInteractionWaitSeconds(flatItems, {
        store,
        sessionID: "s1",
        useNowIfIncomplete: true,
        now: 310_000,
      }),
    ).toBe(300)
    // 墙钟 309s（用户发问→now）− permission 等待 300s ≈ 9s Agent 首段
    expect(
      computeTurnActiveWallClockSeconds(1_000, [
        { id: "a1", sessionID: "s1", role: "assistant", time: { created: 2_000 } } as AssistantMessage,
      ], {
        flatItems,
        store,
        sessionID: "s1",
        useNowIfIncomplete: true,
        now: 310_000,
      }),
    ).toBe(9)
  })

  test("多次交互：await + ask 顺序扣除", () => {
    const userCreated = 1_000
    const messages = assistantDone(501_000)
    const flatItems = [
      {
        part: {
          id: "s1",
          type: "tool",
          tool: "await_surface",
          state: { status: "completed", time: { start: 10_000, end: 110_000 } },
        } as ToolPart,
      },
      {
        part: {
          id: "q1",
          type: "tool",
          tool: "ask_question",
          state: { status: "completed", time: { start: 120_000, end: 170_000 } },
        } as ToolPart,
      },
      {
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 170_000, end: 500_000 },
        },
      },
    ]
    expect(computeUserInteractionWaitSeconds(flatItems)).toBe(150)
    expect(
      computeTurnActiveWallClockSeconds(userCreated, messages, { flatItems }),
    ).toBe(350)
  })
})
