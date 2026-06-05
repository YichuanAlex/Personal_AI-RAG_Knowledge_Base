import { describe, expect, test } from "vitest"
import {
  applyHistoricalPlanExitConsumption,
  extractPlanExitAutoRunSignal,
} from "../src/session/planExitAutoRun"
import {
  dockProgressTitle,
  dockBadgeText,
  dockHeaderTitle,
  executionStepSummary,
  getSessionTodosForUi,
  isTodoFinalReportPhase,
  isTodoTransitionProgressActive,
  setPersistedSessionTodos,
  shouldHideTodoTransitionLine,
} from "../src/session/sessionTodoUiState"
import type { Todo } from "../src/shared/sdk"

describe("planExitAutoRun — applyHistoricalPlanExitConsumption", () => {
  test("历史 plan_exit 全部标记已消费", () => {
    const consumed = applyHistoricalPlanExitConsumption(
      ["msg1:p1", "msg2:p2"],
      new Set(["old"]),
      null,
    )
    expect([...consumed].sort()).toEqual(["msg1:p1", "msg2:p2", "old"].sort())
  })

  test("当次 live 键不被历史 bootstrap 误消费", () => {
    const consumed = applyHistoricalPlanExitConsumption(
      ["msg_live:p_live", "msg_old:p_old"],
      new Set(),
      ["msg_live:p_live"],
    )
    expect(consumed.has("msg_live:p_live")).toBe(false)
    expect(consumed.has("msg_old:p_old")).toBe(true)
  })

  test("Dock 未 flush 的 buffer 键不被历史 bootstrap 误消费", () => {
    const consumed = applyHistoricalPlanExitConsumption(
      ["msg_buffered:p_exit", "msg_old:p_old"],
      new Set(),
      ["msg_buffered:p_exit"],
    )
    expect(consumed.has("msg_buffered:p_exit")).toBe(false)
    expect(consumed.has("msg_old:p_old")).toBe(true)
  })

  test("pendingLive 与 buffer 键同时存在时均受保护", () => {
    const consumed = applyHistoricalPlanExitConsumption(
      ["msg_live:p_live", "msg_buffered:p_exit", "msg_old:p_old"],
      new Set(),
      ["msg_live:p_live", "msg_buffered:p_exit"],
    )
    expect(consumed.has("msg_live:p_live")).toBe(false)
    expect(consumed.has("msg_buffered:p_exit")).toBe(false)
    expect(consumed.has("msg_old:p_old")).toBe(true)
  })
})

describe("planExitAutoRun — extractPlanExitAutoRunSignal", () => {
  test("auto chain: plan_enter origin present → auto execute signal", () => {
    const signal = extractPlanExitAutoRunSignal("msg_auto", {
      id: "prt_exit",
      type: "tool",
      tool: "plan_exit",
      state: {
        status: "completed",
        metadata: {
          trigger: "plan_exit",
          autoSwitch: true,
          autoExecutePlanTodos: true,
          originAgent: "dev",
        },
      },
    })
    expect(signal).toEqual({ key: "msg_auto:prt_exit", targetAgent: "dev" })
  })

  test("manual chain: requiresManualExecution → no signal", () => {
    const signal = extractPlanExitAutoRunSignal("msg_manual", {
      id: "prt_exit",
      type: "tool",
      tool: "plan_exit",
      state: {
        status: "completed",
        metadata: {
          trigger: "plan_exit",
          autoSwitch: false,
          autoExecutePlanTodos: false,
          requiresManualExecution: true,
        },
      },
    })
    expect(signal).toBeNull()
  })

  test("running/error part → no signal", () => {
    expect(
      extractPlanExitAutoRunSignal("m1", {
        id: "p1",
        type: "tool",
        tool: "plan_exit",
        state: { status: "running", metadata: { autoSwitch: true, autoExecutePlanTodos: true } },
      }),
    ).toBeNull()
    expect(
      extractPlanExitAutoRunSignal("m1", {
        id: "p1",
        type: "tool",
        tool: "plan_exit",
        state: { status: "error", metadata: { autoSwitch: true, autoExecutePlanTodos: true } },
      }),
    ).toBeNull()
  })
})

describe("sessionTodoUiState — 3/3 completion consistency", () => {
  function todo(id: string, status: Todo["status"]): Todo {
    return { id, content: `task-${id}`, status, source: "plan" }
  }

  test("all completed → dock title 已完成 3/3", () => {
    const todos = [todo("1", "completed"), todo("2", "completed"), todo("3", "completed")]
    const summary = executionStepSummary(todos)
    expect(summary.completed).toBe(3)
    expect(summary.total).toBe(3)
    expect(summary.allDone).toBe(true)
    expect(summary.currentStep).toBe(3)
    expect(dockProgressTitle(todos)).toBe("已完成 3/3")
  })

  test("first todo in_progress → 执行中 1/3（currentStep，非 completed）", () => {
    const todos = [todo("1", "in_progress"), todo("2", "pending"), todo("3", "pending")]
    expect(dockProgressTitle(todos)).toBe("执行中 1/3")
    expect(executionStepSummary(todos).completed).toBe(0)
    expect(executionStepSummary(todos).currentStep).toBe(1)
  })

  test("in_progress on step 2 → badge 2/3, header 为当前待办正文", () => {
    const todos = [
      todo("1", "completed"),
      { id: "2", content: "调研工作区目录结构并列出关键模块", status: "in_progress" as const, source: "plan" as const },
      todo("3", "pending"),
    ]
    expect(dockBadgeText(todos)).toBe("2/3")
    expect(dockHeaderTitle(todos)).toContain("调研工作区")
    expect(dockProgressTitle(todos)).toBe("执行中 2/3")
  })

  test("multiple in_progress → 执行中同步 2/3", () => {
    const todos = [todo("1", "completed"), todo("2", "in_progress"), todo("3", "in_progress")]
    expect(dockProgressTitle(todos)).toBe("执行中同步 2/3")
  })

  test("全部 completed 后 15s 等待期内仍显示 3/3", () => {
    const allCompleted = [todo("1", "completed"), todo("2", "completed"), todo("3", "completed")]
    expect(dockProgressTitle(allCompleted)).toBe("已完成 3/3")
    expect(executionStepSummary(allCompleted).allDone).toBe(true)
  })

  test("全部 completed 15s 内 SSE 与 DB reconcile 仍保留完整列表", () => {
    const sid = "sess-batch-wait"
    const allCompleted = [todo("1", "completed"), todo("2", "completed"), todo("3", "completed")]
    setPersistedSessionTodos(sid, allCompleted)
    const store = { todo: { [sid]: allCompleted } }
    const ui = getSessionTodosForUi(store, sid)
    expect(ui).toHaveLength(3)
    expect(dockProgressTitle(ui)).toBe("已完成 3/3")
  })

  test("SSE 空列表表示 15s 后整表物理删除，忽略 DB 缓存并隐藏 Dock", () => {
    const sid = "sess-empty-test"
    setPersistedSessionTodos(sid, [todo("1", "completed"), todo("2", "completed")])
    const store = { todo: { [sid]: [] as Todo[] } }
    expect(getSessionTodosForUi(store, sid)).toEqual([])
  })
})

describe("sessionTodoUiState — todo transition line visibility", () => {
  function todo(id: string, status: Todo["status"]): Todo {
    return { id, content: `task-${id}`, status, source: "plan" }
  }

  const allCompleted = [todo("1", "completed"), todo("2", "completed"), todo("3", "completed")]

  test("全部 completed 且 session idle → 隐藏过渡行", () => {
    const sid = "sess-done-idle"
    const store = {
      todo: { [sid]: allCompleted },
      session_status: { [sid]: { type: "idle" as const } },
    }
    expect(shouldHideTodoTransitionLine(store, sid)).toBe(true)
    expect(isTodoTransitionProgressActive(store, sid)).toBe(false)
  })

  test("全部 completed 但 session busy → 最终报告阶段，仍显示过渡行", () => {
    const sid = "sess-done-busy"
    const store = {
      todo: { [sid]: allCompleted },
      session_status: { [sid]: { type: "busy" as const } },
    }
    expect(shouldHideTodoTransitionLine(store, sid)).toBe(false)
    expect(isTodoFinalReportPhase(store, sid)).toBe(true)
    expect(isTodoTransitionProgressActive(store, sid)).toBe(true)
  })

  test("SSE 空列表 → 隐藏过渡行", () => {
    const sid = "sess-sse-cleared"
    setPersistedSessionTodos(sid, allCompleted)
    const store = {
      todo: { [sid]: [] as Todo[] },
      session_status: { [sid]: { type: "idle" as const } },
    }
    expect(shouldHideTodoTransitionLine(store, sid)).toBe(true)
  })

  test("执行中 in_progress → 不隐藏过渡行", () => {
    const sid = "sess-running"
    const running = [todo("1", "completed"), todo("2", "completed"), todo("3", "in_progress")]
    const store = {
      todo: { [sid]: running },
      session_status: { [sid]: { type: "busy" as const } },
    }
    expect(shouldHideTodoTransitionLine(store, sid)).toBe(false)
    expect(isTodoTransitionProgressActive(store, sid)).toBe(true)
  })
})
