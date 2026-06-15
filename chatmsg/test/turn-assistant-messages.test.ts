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
})
