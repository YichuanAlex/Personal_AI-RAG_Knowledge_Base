import { describe, expect, test } from "vitest"

import {

  computeTurnActivityStats,

  countProbeFailures,

  detectTurnFailure,

  detectTurnFlowFailure,

  formatTurnDurationSeconds,

  hasTurnActivityProcess,

} from "../src/sesturn/turnActivitySummary"

import type { AssistantMessage, Part as PartType, ToolPart } from "../src/shared/sdk/client"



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



  test("detectTurnFailure is false for successful turn", () => {

    const readPart = { type: "tool", id: "p1", tool: "read", state: { status: "completed" } } as ToolPart

    const items = [{ messageID: msg.id, message: msg, part: readPart as PartType }]

    expect(detectTurnFailure(items, [msg])).toBe(false)

    expect(detectTurnFlowFailure(items, [msg])).toBe(false)

  })

})

