import { describe, expect, test } from "vitest"
import { isBatchExecutionActive } from "../src/session/sessionTodoUiState"
import type { Todo } from "../src/shared/sdk"

describe("sessionTodoUiState — orchestratorState", () => {
  function todo(id: string, status: Todo["status"]): Todo {
    return { id, content: `task-${id}`, status, source: "skill" }
  }

  test("orchestratorState=RUNNING 时 session idle 仍视为批量执行活跃", () => {
    const sid = "sess-orch-running"
    const store = {
      todo: { [sid]: [todo("1", "completed"), todo("2", "pending")] },
      session_status: { [sid]: { type: "idle" as const } },
      orchestratorState: "RUNNING",
    }
    expect(isBatchExecutionActive(store, sid)).toBe(true)
  })

  test("orchestratorState=IDLE 且 session idle、尚未开始执行 → 非活跃", () => {
    const sid = "sess-orch-idle"
    const store = {
      todo: { [sid]: [todo("1", "pending")] },
      session_status: { [sid]: { type: "idle" as const } },
      orchestratorState: "IDLE",
    }
    expect(isBatchExecutionActive(store, sid)).toBe(false)
  })

  test("orchestratorState=IDLE 且 session idle、已有 completed → 条间仍活跃", () => {
    const sid = "sess-orch-gap"
    const store = {
      todo: { [sid]: [todo("1", "completed"), todo("2", "pending")] },
      session_status: { [sid]: { type: "idle" as const } },
      orchestratorState: "IDLE",
    }
    expect(isBatchExecutionActive(store, sid)).toBe(true)
  })
})
