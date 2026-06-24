import { describe, expect, test } from "vitest"

import {

  appendProcessSummaryHint,

  buildProcessCollapsedSummary,
  buildProcessPhaseSummaryLine,
  computeProcessWallClockSeconds,

  computeTurnActivityStats,

  countProbeFailures,

  detectTurnFailure,

  detectTurnFlowFailure,

  formatTurnDurationSeconds,

  hasTurnActivityProcess,

  resolveCollapsedProcessSummary,

  resolveInlinePhaseSummary,

  summaryLineHasElapsedWallClock,

} from "../src/sesturn/turnActivitySummary"

import type { AssistantMessage, Part as PartType, ReasoningPart, ToolPart } from "../src/shared/sdk/client"



describe("turnActivitySummary", () => {

  const msg = { id: "m1", sessionID: "s1", role: "assistant", time: { created: 1000 } } as AssistantMessage



  test("aggregates tool counts and plan steps from todo_add", () => {

    const todoPart = {

      type: "tool",

      id: "p1",

      tool: "todo_add",

      state: {

        status: "completed",

        input: {

          todos: [

            { content: "步骤一", status: "pending" },

            { content: "步骤二", status: "pending" },

          ],

        },

      },

    } as ToolPart

    const readPart = { type: "tool", id: "p2", tool: "read", state: { status: "completed" } } as ToolPart

    const writePart = { type: "tool", id: "p3", tool: "write", state: { status: "completed" } } as ToolPart

    const bashPart = { type: "tool", id: "p4", tool: "bash", state: { status: "completed" } } as ToolPart



    const items = [todoPart, readPart, writePart, bashPart].map((part) => ({

      messageID: msg.id,

      message: msg,

      part: part as PartType,

    }))



    const stats = computeTurnActivityStats(items, [msg])

    expect(stats.planSteps).toBe(2)

    expect(stats.filesRead).toBe(1)

    expect(stats.filesCreated).toBe(1)

    expect(stats.commandsRun).toBe(1)

    expect(hasTurnActivityProcess(stats)).toBe(true)

  })



  test("counts plan steps when todo_add todos is a JSON string", () => {

    const todoPart = {

      type: "tool",

      id: "p1",

      tool: "todo_add",

      state: {

        status: "completed",

        input: {

          todos: JSON.stringify([

            { content: "步骤一", status: "pending" },

            { content: "步骤二", status: "pending" },

            { content: "步骤三", status: "pending" },

          ]),

        },

      },

    } as ToolPart



    const items = [{ messageID: msg.id, message: msg, part: todoPart as PartType }]

    const stats = computeTurnActivityStats(items, [msg])

    expect(stats.planSteps).toBe(3)

  })



  test("formatTurnDurationSeconds", () => {

    expect(formatTurnDurationSeconds(45)).toBe("45 秒")

    expect(formatTurnDurationSeconds(90)).toBe("1 分 30 秒")

    expect(formatTurnDurationSeconds(120)).toBe("2 分")

  })



  test("detectTurnFailure when tool part has error status", () => {

    const bashPart = {

      type: "tool",

      id: "p1",

      tool: "bash",

      state: { status: "error", error: "connection refused" },

    } as ToolPart

    const items = [{ messageID: msg.id, message: msg, part: bashPart as PartType }]

    expect(detectTurnFailure(items, [msg])).toBe(true)

  })



  test("detectTurnFlowFailure ignores probe bash failures", () => {

    const bashPart = {

      type: "tool",

      id: "p1",

      tool: "bash",

      state: { status: "error", error: "connection refused" },

    } as ToolPart

    const items = [{ messageID: msg.id, message: msg, part: bashPart as PartType }]

    expect(detectTurnFlowFailure(items, [msg])).toBe(false)

    expect(countProbeFailures(items)).toBe(1)

  })



  test("detectTurnFlowFailure when surface tool fails", () => {

    const surfacePart = {

      type: "tool",

      id: "p1",

      tool: "display_surface",

      state: { status: "error", error: "404" },

    } as ToolPart

    const items = [{ messageID: msg.id, message: msg, part: surfacePart as PartType }]

    expect(detectTurnFlowFailure(items, [msg])).toBe(true)

  })



  test("user scenario: two reasoning cards + context tool group uses wall clock not sum", () => {
    const msg = {
      id: "msg_asst",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_700_000_000_000, completed: 1_700_000_040_000 },
    } as AssistantMessage

    // 模拟 UI：已思考 11 秒 + grep/list 工具组 + 已思考 9 秒
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          text: "first thought",
          time: { start: 1_700_000_000_000, end: 1_700_000_011_000 },
        } as ReasoningPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          type: "tool",
          id: "grep1",
          tool: "grep",
          state: {
            status: "completed",
            time: { start: 1_700_000_011_000, end: 1_700_000_018_000 },
          },
        } as ToolPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          type: "tool",
          id: "list1",
          tool: "list",
          state: {
            status: "completed",
            time: { start: 1_700_000_018_000, end: 1_700_000_025_000 },
          },
        } as ToolPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r2",
          type: "reasoning",
          text: "second thought",
          time: { start: 1_700_000_025_000, end: 1_700_000_034_000 },
        } as ReasoningPart,
      },
    ]

    const stats = computeTurnActivityStats(items, [msg])
    expect(stats.reasoningSeconds).toBe(20) // 11 + 9，仅纯思考累计
    expect(stats.processSeconds).toBe(34) // 首段 start → 末段 end，含工具 7+7 秒
    expect(stats.filesRead).toBe(0)

    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.process.elapsedFor" && params?.seconds) {
        return `总耗时 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
        return `已思考 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.process.toolsFor" && params?.seconds) {
        return `工具 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      return key
    }
    const summary = buildProcessCollapsedSummary(items, [msg], t, {
      userMessageCreated: 1_700_000_000_000,
    })
    expect(summary).toBe("已思考 20 秒、工具 14 秒、总耗时 40 秒")
  })

  test("elapsed in summary spans reasoning through text output", () => {
    const msg = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000, completed: 12_000 },
    } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 2_000, end: 5_000 },
        } as ReasoningPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "t1",
          type: "text",
          text: "hello",
          time: { start: 5_000, end: 10_000 },
        } as PartType,
      },
    ]
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.process.elapsedFor" && params?.seconds) {
        return `总耗时 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
        return `已思考 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.process.textFor" && params?.seconds) {
        return `输出 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      return key
    }
    const summary = buildProcessCollapsedSummary(items, [msg], t)
    expect(summary).toBe("已思考 3 秒、输出 5 秒、总耗时 11 秒")
  })

  test("summary lists model wait before elapsed wall clock", () => {
    const msg = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000, completed: 12_000 },
    } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 3_000, end: 5_000 },
        } as ReasoningPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "t1",
          type: "text",
          text: "hello",
          time: { start: 5_000, end: 10_000 },
        } as PartType,
      },
    ]
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.process.modelWait") {
        return `模型等待 ${params?.items} / 共 ${params?.totalSeconds}s`
      }
      if (key === "ui.sessionTurn.process.elapsedFor" && params?.seconds) {
        return `总耗时 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      return key
    }
    const summary = buildProcessCollapsedSummary(items, [msg], t, {
      allPartsByMessage: {
        [msg.id]: [
          {
            id: "ss1",
            type: "step-start",
            metadata: { ttftMs: 2_000 },
          } as PartType,
        ],
      },
    })
    expect(summary.startsWith("模型等待 2s / 共 2s")).toBe(true)
    expect(summary).toContain("总耗时 11 秒")
  })

  test("elapsed appears after activity segments such as skill calls", () => {
    const msg = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000, completed: 12_000 },
    } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 2_000, end: 5_000 },
        } as ReasoningPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          type: "tool",
          id: "s1",
          tool: "skill",
          state: { status: "completed", input: { name: "mdt-record" } },
        } as ToolPart,
      },
    ]
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
        return `已思考 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.process.elapsedFor" && params?.seconds) {
        return `总耗时 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.activityBand.calledSkills" && params?.count) {
        return `技能 ${params.count} 次`
      }
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      return key
    }
    const summary = buildProcessCollapsedSummary(items, [msg], t, {
      userMessageCreated: 1_000,
    })
    expect(summary).toBe("已思考 3 秒、技能 1 次、总耗时 11 秒")
  })

  test("total elapsed is wall clock from user message, not sum of phase segments", () => {
    const userCreated = 1_000
    const msg = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 16_000, completed: 46_000 },
    } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 16_000, end: 22_000 },
        } as ReasoningPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          type: "tool",
          id: "mcp1",
          tool: "mcp",
          state: {
            status: "completed",
            time: { start: 22_000, end: 25_000 },
          },
        } as ToolPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "t1",
          type: "text",
          text: "done",
          time: { start: 25_000, end: 26_000 },
        } as PartType,
      },
    ]
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.process.modelWait") {
        return `模型等待 ${params?.items} / 共 ${params?.totalSeconds}s`
      }
      if (key === "ui.sessionTurn.process.elapsedFor" && params?.seconds) {
        return `总耗时 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
        return `已思考 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.process.toolsFor" && params?.seconds) {
        return `工具 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.process.textFor" && params?.seconds) {
        return `输出 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      return key
    }
    const summary = buildProcessCollapsedSummary(items, [msg], t, {
      userMessageCreated: userCreated,
      allPartsByMessage: {
        [msg.id]: [
          {
            id: "ss1",
            type: "step-start",
            metadata: { ttftMs: 15_000 },
          } as PartType,
        ],
      },
    })
    // 分项可见累计约 15+6+3+1=25 秒，总耗时应为发问→完成的墙钟 45 秒
    expect(summary).toContain("模型等待 15s / 共 15s")
    expect(summary).toContain("已思考 6 秒")
    expect(summary).toContain("工具 3 秒")
    expect(summary).toContain("输出 1 秒")
    expect(summary).toContain("总耗时 45 秒")
    expect(summary).not.toContain("总耗时 25 秒")
  })

  test("buildProcessCollapsedSummary omits elapsed when includeElapsedWallClock is false", () => {
    const msg = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000, completed: 46_000 },
    } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 2_000, end: 8_000 },
        } as ReasoningPart,
      },
    ]
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.process.elapsedFor" && params?.seconds) {
        return `总耗时 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
        return `已思考 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      return key
    }
    const summary = buildProcessCollapsedSummary(items, [msg], t, {
      userMessageCreated: 1_000,
      includeElapsedWallClock: false,
    })
    expect(summary).toBe("已思考 6 秒")
    expect(summary).not.toContain("总耗时")
  })

  test("UI header summary keeps counts only", () => {
    const msg = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000, completed: 46_000 },
    } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 2_000, end: 8_000 },
        } as ReasoningPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          type: "tool",
          id: "t1",
          tool: "read",
          state: { status: "completed" },
        } as ToolPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          type: "tool",
          id: "t2",
          tool: "skill",
          state: { status: "completed" },
        } as ToolPart,
      },
    ]
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
        return `已思考 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.contextGroup.readFiles" && params?.count) {
        return `读取 ${params.count} 个文件`
      }
      if (key === "ui.sessionTurn.activityBand.calledSkills" && params?.count) {
        return `技能 ${params.count} 次`
      }
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      if (key === "ui.sessionTurn.process.summaryEmpty") return "已执行若干步骤"
      return key
    }
    const header = buildProcessCollapsedSummary(items, [msg], t, {
      includePhaseStats: false,
      includeActivityCounts: true,
      includeElapsedWallClock: false,
    })
    expect(header).toBe("读取 1 个文件、技能 1 次")
    expect(header).not.toContain("已思考")

    const phaseLine = buildProcessPhaseSummaryLine(items, [msg], t)
    expect(phaseLine).toBe("已思考 6 秒")
    expect(phaseLine).not.toContain("读取")
    expect(phaseLine).not.toContain("输出")
  })

  test("appendProcessSummaryHint adds elapsed explanation for wall clock label", () => {
    const t = (key: string) => {
      if (key === "ui.sessionTurn.process.elapsedHint") {
        return "墙钟说明"
      }
      return key
    }
    expect(summaryLineHasElapsedWallClock("首帧 2 秒、总耗时 45 秒")).toBe(true)
    expect(summaryLineHasElapsedWallClock("已思考 3 秒")).toBe(false)
    expect(appendProcessSummaryHint("总耗时 45 秒", t)).toBe("总耗时 45 秒\n墙钟说明")
    expect(appendProcessSummaryHint("已思考 3 秒", t)).toBe("已思考 3 秒")
  })

  test("computeProcessWallClockSeconds spans reasoning gaps and tool execution", () => {
    const msg = { id: "m1", sessionID: "s1", role: "assistant", time: { created: 1000 } } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          text: "a",
          time: { start: 1_000, end: 12_000 },
        } as ReasoningPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          type: "tool",
          id: "t1",
          tool: "grep",
          state: { status: "completed", time: { start: 12_000, end: 26_000 } },
        } as ToolPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r2",
          type: "reasoning",
          text: "b",
          time: { start: 26_000, end: 35_000 },
        } as ReasoningPart,
      },
    ]

    expect(computeProcessWallClockSeconds(items)).toBe(34)
    const stats = computeTurnActivityStats(items, [msg])
    expect(stats.reasoningSeconds).toBe(20)
    expect(stats.processSeconds).toBe(34)
  })

  test("computeTurnActivityStats uses assistant message duration when no timed parts", () => {
    const assistant = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000, completed: 5_000 },
    } as AssistantMessage
    const stats = computeTurnActivityStats(
      [
        {
          messageID: assistant.id,
          message: assistant,
          part: { id: "txt1", type: "text", text: "ok" } as PartType,
        },
      ],
      [assistant],
    )
    expect(stats.reasoningSeconds).toBe(0)
    expect(stats.processSeconds).toBe(4)
  })

  test("computeProcessWallClockSeconds uses message bounds when parts lack timestamps", () => {
    const assistant = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000, completed: 45_000 },
    } as AssistantMessage
    const items = [
      {
        messageID: assistant.id,
        message: assistant,
        part: { id: "r1", type: "reasoning", text: "" } as ReasoningPart,
      },
    ]
    expect(computeProcessWallClockSeconds(items, [assistant])).toBe(44)
  })

  test("detectTurnFailure is false for successful turn", () => {
    const readPart = { type: "tool", id: "p1", tool: "read", state: { status: "completed" } } as ToolPart
    const items = [{ messageID: msg.id, message: msg, part: readPart as PartType }]
    expect(detectTurnFailure(items, [msg])).toBe(false)
    expect(detectTurnFlowFailure(items, [msg])).toBe(false)
  })

  test("resolveCollapsedProcessSummary prefers first non-empty line and skips summaryEmpty", () => {
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.process.summaryEmpty") return "已执行若干步骤"
      if (key === "ui.sessionTurn.activityBand.calledSkills" && params?.count) {
        return `技能 ${params.count} 次`
      }
      return key
    }
    expect(
      resolveCollapsedProcessSummary(
        [t("ui.sessionTurn.process.summaryEmpty"), "耗时 137 秒、技能 1 次", undefined],
        t,
      ),
    ).toBe("耗时 137 秒、技能 1 次")
    expect(
      resolveCollapsedProcessSummary([undefined, "耗时 90 秒", "耗时 137 秒"], t),
    ).toBe("耗时 90 秒")
  })

  test("resolveInlinePhaseSummary shows awaiting ttft before first content", () => {
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.process.phase.awaitingTtft" && params?.seconds) {
        return `等待首帧 · ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.process.summaryEmpty") return "已执行若干步骤"
      return key
    }
    const result = resolveInlinePhaseSummary([], [], t, {
      working: true,
      userMessageCreated: Date.now() - 2_500,
    })
    expect(result.line).toMatch(/^等待首帧 · \d+ 秒$/)
    expect(result.shimmer).toBe(false)
  })

  test("resolveInlinePhaseSummary shows phase placeholder when only timed parts (counts in footer)", () => {
    const userCreated = Date.now() - 3_000
    const msg = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: userCreated + 500 },
    } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: { id: "r1", type: "reasoning", time: { start: Date.now() - 1_000 } } as ReasoningPart,
      },
    ]
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.process.elapsedFor" && params?.seconds) {
        return `总耗时 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
        return `已思考 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.process.phase.reasoning") return "思考中"
      if (key === "ui.sessionTurn.process.summaryEmpty") return "已执行若干步骤"
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      return key
    }
    const result = resolveInlinePhaseSummary(items, [msg], t, {
      working: true,
      userMessageCreated: userCreated,
    })
    expect(result.line).toBe("思考中")
    expect(result.shimmer).toBe(true)
    expect(buildProcessPhaseSummaryLine(items, [msg], t, { useNowIfIncomplete: true })).toContain("已思考")
  })

  test("resolveInlinePhaseSummary inline header uses count summary when present", () => {
    const t = (key: string, params?: Record<string, string | number>) => {
      if (key === "ui.sessionTurn.reasoning.thoughtFor" && params?.seconds) {
        return `已思考 ${params.seconds} 秒`
      }
      if (key === "ui.sessionTurn.contextGroup.readFiles" && params?.count) {
        return `读取 ${params.count} 个文件`
      }
      if (key === "ui.sessionTurn.process.phase.reasoning") return "思考中"
      if (key === "ui.sessionTurn.process.summaryEmpty") return "已执行若干步骤"
      if (key === "ui.sessionTurn.contextGroup.separator") return "、"
      return key
    }
    const msg = {
      id: "m1",
      sessionID: "s1",
      role: "assistant",
      time: { created: 1_000 },
    } as AssistantMessage
    const items = [
      {
        messageID: msg.id,
        message: msg,
        part: {
          id: "r1",
          type: "reasoning",
          time: { start: 2_000, end: 5_000 },
        } as ReasoningPart,
      },
      {
        messageID: msg.id,
        message: msg,
        part: {
          type: "tool",
          id: "t1",
          tool: "read",
          state: { status: "completed" },
        } as ToolPart,
      },
    ]
    const result = resolveInlinePhaseSummary(items, [msg], t, {
      working: true,
      userMessageCreated: 1_000,
    })
    expect(result.line).toBe("读取 1 个文件")
    expect(result.shimmer).toBe(false)
    expect(buildProcessPhaseSummaryLine(items, [msg], t)).toContain("已思考")
  })

})
