import { describe, expect, test } from "vitest"
import type { ToolPart } from "../src/shared/sdk/client"
import {
  dedupeTaskToolMirrorParts,
  isAuthoritativeTaskToolPart,
  shouldHideLoopSubtaskMirrorTaskPart,
} from "../src/sesturn/turnTaskToolDedup"
import type { TimelineFlatItem } from "../src/sesturn/turnProcessArchive"

function taskItem(
  id: string,
  messageID: string,
  input: Record<string, unknown>,
  metadata?: Record<string, unknown> | null,
  finish?: string,
): TimelineFlatItem {
  const part = {
    id,
    type: "tool",
    tool: "task",
    state: {
      status: "completed",
      input,
      metadata: metadata ?? undefined,
    },
  } as ToolPart
  return {
    messageID,
    message: {
      id: messageID,
      role: "assistant",
      sessionID: "s1",
      finish,
      agent: "build",
    } as TimelineFlatItem["message"],
    part,
  }
}

const snakePrompt = "编写贪吃蛇 prompt 正文"
const breakoutPrompt = "编写打砖块 prompt 正文"

describe("turnTaskToolDedup", () => {
  test("authoritative part detected with camelCase executionMode", () => {
    const part = taskItem("p1", "m1", {
      description: "编写贪吃蛇小游戏",
      prompt: snakePrompt,
      subagentType: "build",
      executionMode: "parallel",
    }, { sessionId: "child_1" }).part as ToolPart
    expect(isAuthoritativeTaskToolPart(part)).toBe(true)
  })

  test("hides LoopSubtask mirror matched by prompt", () => {
    const items = [
      taskItem("p1", "m1", {
        description: "编写贪吃蛇小游戏",
        prompt: snakePrompt,
        subagentType: "build",
        executionMode: "parallel",
      }, { sessionId: "child_1" }),
      taskItem("p2", "m1", {
        description: "编写打砖块小游戏",
        prompt: breakoutPrompt,
        subagentType: "build",
        executionMode: "parallel",
      }, { sessionId: "child_2" }),
      taskItem("mirror1", "m2", { prompt: snakePrompt }, null, "tool-calls"),
      taskItem("mirror2", "m3", { prompt: breakoutPrompt }, null, "tool-calls"),
    ]

    expect(shouldHideLoopSubtaskMirrorTaskPart(items[2], items)).toBe(true)
    expect(shouldHideLoopSubtaskMirrorTaskPart(items[3], items)).toBe(true)
    expect(dedupeTaskToolMirrorParts(items).map((x) => x.part.id)).toEqual(["p1", "p2"])
  })

  test("keeps single task part without mirror pair", () => {
    const items = [
      taskItem("p1", "m1", { subagentType: "build", description: "only one", prompt: "x" }),
    ]
    expect(dedupeTaskToolMirrorParts(items)).toHaveLength(1)
  })
})
