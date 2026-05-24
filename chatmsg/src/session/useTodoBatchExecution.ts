import { computed, ref, type Ref } from "vue"
import type { Todo } from "agt-util/sdk"
import { SessionDataContext } from "./SessionDataContext"
import {
  isTodoCompleted,
  normalizeTodoStatus,
  isBatchExecutionActive,
} from "./sessionTodoUiState"

function isPending(t: Todo): boolean {
  return normalizeTodoStatus(t) === "pending"
}

/** 底部 Dock 的「开始执行 / 继续执行」逻辑；进度由后端 SSE + DB 轮询驱动 */
export function useTodoBatchExecution(sessionID: Ref<string>, todos: Ref<Todo[]>) {
  const data = SessionDataContext.use()
  const executingIndex = ref<number | null>(null)

  const doneCount = computed(() => todos.value.filter((t) => isTodoCompleted(t)).length)
  const pendingCount = computed(() => todos.value.filter((t) => isPending(t)).length)
  const allDone = computed(
    () =>
      todos.value.length > 0 &&
      todos.value.every((t) => isTodoCompleted(t) || normalizeTodoStatus(t) === "cancelled"),
  )
  const isExecuting = computed(() => {
    const sid = sessionID.value
    return sid ? isBatchExecutionActive(data.store, sid) : false
  })
  const isBusy = computed(() => {
    const sid = sessionID.value
    if (!sid) return false
    const st = data.store.session_status[sid]
    return st != null && st.type !== "idle"
  })

  const isCurrentAgentPlan = computed(() => {
    const name = (data.getCurrentAgentName?.() ?? "").trim().toLowerCase()
    return name === "plan"
  })

  const canExecute = computed(() => Boolean(sessionID.value && data.executeTodo))

  const showExecuteAll = computed(
    () => canExecute.value && pendingCount.value > 0 && doneCount.value === 0 && !isExecuting.value && !isBusy.value,
  )

  const showContinue = computed(
    () => canExecute.value && pendingCount.value > 0 && doneCount.value > 0 && !isExecuting.value && !isBusy.value,
  )

  const executeDisabled = computed(() => executingIndex.value !== null || isExecuting.value || isBusy.value)

  async function runBatchExecute() {
    const sid = sessionID.value
    if (!sid || !data.executeTodo || executeDisabled.value) return
    const pendingTodos = todos.value.filter((t) => isPending(t))
    if (pendingTodos.length === 0) return

    const executeTodo = data.executeTodo
    data.requestScrollToBottom?.()

    const combinedContent =
      "请逐一执行以下待办项：\n" +
      pendingTodos
        .map((t, i) => {
          const content = typeof t.content === "string" ? t.content.trim() : ""
          return `${i + 1}. ${content}`
        })
        .join("\n")

    const firstIdx = todos.value.findIndex((t) => t === pendingTodos[0])
    executingIndex.value = firstIdx >= 0 ? firstIdx : 0

    try {
      await executeTodo({
        sessionID: sid,
        todo: { content: combinedContent, status: "pending" } as Todo,
        index: firstIdx >= 0 ? firstIdx : 0,
        sourceTool: "todo_add",
        executeAll: true,
      })
    } finally {
      executingIndex.value = null
    }
  }

  return {
    isCurrentAgentPlan,
    showExecuteAll,
    showContinue,
    executeDisabled,
    isExecuting,
    isBusy,
    allDone,
    runBatchExecute,
    hasExecuteCallback: computed(() => Boolean(data.executeTodo)),
  }
}
