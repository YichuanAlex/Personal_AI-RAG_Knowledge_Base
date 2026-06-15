import { describe, expect, test } from "vitest"
import { resolveAssistantMessagesForUserTurn } from "../src/sesturn/turnAssistantMessages"
import type { Message } from "../src/shared/sdk/client"

function user(id: string): Message {
  return { id, sessionID: "s1", role: "user", time: { created: 1 } } as Message
}

function assistant(id: string, parentID?: string): Message {
  return {
    id,
    sessionID: "s1",
    role: "assistant",
    parentID,
    time: { created: 1 },
  } as Message
}

describe("resolveAssistantMessagesForUserTurn", () => {
  test("includes assistant with matching parentID", () => {
    const messages = [user("u1"), assistant("a1", "u1")]
    expect(resolveAssistantMessagesForUserTurn("u1", messages, 0).map((m) => m.id)).toEqual(["a1"])
  })

  test("includes assistant with empty parentID by message order", () => {
    const messages = [user("u1"), assistant("a1", ""), user("u2"), assistant("a2", "u2")]
    expect(resolveAssistantMessagesForUserTurn("u1", messages, 0).map((m) => m.id)).toEqual(["a1"])
  })

  test("includes assistant without parentID by message order", () => {
    const messages = [user("u1"), assistant("a1"), user("u2"), assistant("a2", "u2")]
    expect(resolveAssistantMessagesForUserTurn("u1", messages, 0).map((m) => m.id)).toEqual(["a1"])
  })

  test("excludes assistant explicitly parented to another user turn", () => {
    const messages = [user("u1"), user("u2"), assistant("a2", "u2")]
    expect(resolveAssistantMessagesForUserTurn("u1", messages, 0)).toEqual([])
    expect(resolveAssistantMessagesForUserTurn("u2", messages, 1).map((m) => m.id)).toEqual(["a2"])
  })

  test("each synthetic todo turn gets its own assistant slice", () => {
    const messages = [
      user("u-plan"),
      assistant("a-plan", "u-plan"),
      user("u-t1"),
      assistant("a-t1", ""),
      user("u-t2"),
      assistant("a-t2"),
      user("u-t3"),
      assistant("a-t3", "u-t3"),
    ]
    expect(resolveAssistantMessagesForUserTurn("u-t1", messages, 2).map((m) => m.id)).toEqual(["a-t1"])
    expect(resolveAssistantMessagesForUserTurn("u-t2", messages, 4).map((m) => m.id)).toEqual(["a-t2"])
    expect(resolveAssistantMessagesForUserTurn("u-t3", messages, 6).map((m) => m.id)).toEqual(["a-t3"])
  })

  test("folds plan_enter synthetic user assistants into real user turn", () => {
    const messages = [
      user("u-real"),
      assistant("a-build", "u-real"),
      user("u-plan-synthetic"),
      assistant("a-plan", "u-plan-synthetic"),
      user("u-todo"),
      assistant("a-todo", "u-todo"),
    ]
    const getParts = (id: string) => {
      if (id === "u-plan-synthetic") {
        return [
          {
            id: "p1",
            type: "text",
            text: "用户已通过 plan_enter 进入规划模式。请完成以下规划任务：",
            synthetic: true,
          },
        ]
      }
      if (id === "u-todo") {
        return [
          {
            id: "p2",
            type: "text",
            text: "你现在只执行第 1/3 条待办。",
            synthetic: true,
          },
        ]
      }
      return [{ id: "p0", type: "text", text: "hello" }]
    }

    expect(
      resolveAssistantMessagesForUserTurn("u-real", messages, 0, { getParts }).map((m) => m.id),
    ).toEqual(["a-build", "a-plan"])
    expect(
      resolveAssistantMessagesForUserTurn("u-todo", messages, 4, { getParts }).map((m) => m.id),
    ).toEqual(["a-todo"])
  })
})
