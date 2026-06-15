import { describe, expect, test } from "vitest"
import {
  dockProgressTitle,
  dockBadgeText,
  dockHeaderTitle,
  dockHeaderTitleForView,
  PLAN_MODE_DOCK_BLOCKED_TITLE,
  executionStepSummary,
  getSessionTodosForUi,
  isTodoFinalReportPhase,
  isTodoTransitionProgressActive,
  setPersistedSessionTodos,
  shouldHideTodoTransitionLine,
  shouldPreferMessageStreamTodoList,
  parseSyntheticExecutionPrompt,
  formatCompletedTodoTransitionLabel,
  isCompletedTodoTransitionText,
} from "../src/session/sessionTodoUiState"
import type { Todo } from "../src/shared/sdk"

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

  test("新 Plan 列表写入消息流但 SSE 仍为旧列表时，Dock 优先采用消息流", () => {
    const sid = "sess-new-plan"
    const oldSse = [
      todo("old-1", "pending", "输出 he1"),
      todo("old-2", "pending", "输出 he2"),
      todo("old-3", "pending", "输出 he3"),
    ]
    const newPlan = [
      todo("new-1", "pending", "输出 h1"),
      todo("new-2", "pending", "输出 h2"),
      todo("new-3", "pending", "输出 h3"),
    ]
    const store = { todo: { [sid]: oldSse } }
    const ui = getSessionTodosForUi(store, sid, newPlan)
    expect(ui.map((t) => t.content)).toEqual(["输出 h1", "输出 h2", "输出 h3"])
    expect(dockHeaderTitle(ui)).toContain("输出 h1")
    expect(dockBadgeText(ui)).toBe("0/3")
  })

  test("执行中 in_progress 时仍保留 SSE 进度，不被消息流覆盖", () => {
    const sid = "sess-running"
    const sseRunning = [
      todo("1", "completed"),
      todo("2", "in_progress", "正在执行第二条"),
      todo("3", "pending"),
    ]
    const messageSnapshot = [
      todo("1", "pending"),
      todo("2", "pending"),
      todo("3", "pending"),
    ]
    const store = { todo: { [sid]: sseRunning } }
    expect(shouldPreferMessageStreamTodoList(sseRunning, messageSnapshot)).toBe(false)
    const ui = getSessionTodosForUi(store, sid, messageSnapshot)
    expect(ui[1].status).toBe("in_progress")
    expect(dockHeaderTitle(ui)).toContain("正在执行第二条")
  })
})

describe("sessionTodoUiState — plan mode dock title", () => {
  function todo(id: string, status: Todo["status"], content?: string): Todo {
    return { id, content: content ?? `task-${id}`, status, source: "plan" }
  }

  test("plan agent uses blocked title instead of first todo content", () => {
    const todos = [
      todo("1", "pending", "查看并分析 workspace 中 inverted-index-demo.html 的当前内容"),
      todo("2", "pending", "第二条待办"),
      todo("3", "pending", "第三条待办"),
    ]
    expect(dockHeaderTitle(todos)).toContain("inverted-index-demo")
    expect(dockHeaderTitleForView(todos, { isPlanAgent: true })).toBe(PLAN_MODE_DOCK_BLOCKED_TITLE)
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

describe("sessionTodoUiState — synthetic execution transition labels", () => {
  test("parseSyntheticExecutionPrompt extracts step and todo title", () => {
    const text =
      "你现在只执行第 1/3 条待办。\n当前待办：用 echo 输出 OK1\n\n严格约束：\n1) 只能执行当前待办"
    expect(parseSyntheticExecutionPrompt(text)).toEqual({
      step: 1,
      total: 3,
      title: "用 echo 输出 OK1",
    })
  })

  test("formatCompletedTodoTransitionLabel freezes historical step line", () => {
    const parsed = parseSyntheticExecutionPrompt(
      "你现在只执行第 2/3 条待办。\n当前待办：写入报告\n",
    )
    expect(parsed).toBeTruthy()
    expect(formatCompletedTodoTransitionLabel(parsed!)).toBe("已执行 2/3：写入报告")
    expect(isCompletedTodoTransitionText(formatCompletedTodoTransitionLabel(parsed!))).toBe(true)
  })

  test("isCompletedTodoTransitionText detects frozen labels", () => {
    expect(isCompletedTodoTransitionText("已执行 3/3：最后一步")).toBe(true)
    expect(isCompletedTodoTransitionText("正在执行 1/3：foo")).toBe(false)
  })
})
