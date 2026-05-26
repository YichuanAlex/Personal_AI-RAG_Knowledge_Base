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

function isInProgress(t: Todo): boolean {
  return normalizeTodoStatus(t) === "in_progress"
}

/**
 * 前端驱动待办执行编排器。
 *
 * 核心流程（逐条驱动）：
 * 1. 取第一条 in_progress(重新执行) 或 pending 待办
 * 2. 调 PUT /todo/{todoId} 标 in_progress（通过宿主 onUpdateTodoStatus 回调）
 * 3. 调 POST /prompt_async 发送执行 prompt（通过宿主 onSendSinglePrompt 回调）
 * 4. 等待 SSE session.status.idle（宿主 onSessionIdle 触发编排器 advance）
 * 5. idle 到达 → 推进下一条（completed 由后端 todowrite/SSE 负责，前端不预标）
 * 6. 全部完成 → 编排器结束
 */
export function useTodoBatchExecution(sessionID: Ref<string>, todos: Ref<Todo[]>) {
  const data = SessionDataContext.use()

  // ── 编排器状态 ──
  const orchestratorRunning = ref(false)
  const orchestratorQueue = ref<Todo[]>([])
  const orchestratorCurrentIndex = ref(-1)
  const orchestratorError = ref<string | null>(null)

  const doneCount = computed(() => todos.value.filter((t) => isTodoCompleted(t)).length)
  const hasRunnable = computed(() =>
    todos.value.some((t) => !isTodoCompleted(t) && normalizeTodoStatus(t) !== "cancelled"),
  )
  const hasStarted = computed(() =>
    todos.value.some((t) => isInProgress(t) || isTodoCompleted(t)),
  )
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

  const canExecute = computed(() =>
    Boolean(sessionID.value && data.updateTodoStatus),
  )

  const showExecuteAll = computed(
    () => canExecute.value && hasRunnable.value && !hasStarted.value && !isExecuting.value && !isBusy.value && !orchestratorRunning.value,
  )

  const showContinue = computed(
    () => canExecute.value && hasRunnable.value && hasStarted.value && !isExecuting.value && !isBusy.value && !orchestratorRunning.value,
  )

  const executeDisabled = computed(() => orchestratorRunning.value || isExecuting.value || isBusy.value)

  /** 编排器进度：当前执行的步骤 */
  const orchestratorProgress = computed(() => {
    if (!orchestratorRunning.value) return null
    const total = orchestratorQueue.value.length
    const step = orchestratorCurrentIndex.value + 1
    const currentTodo = orchestratorQueue.value[orchestratorCurrentIndex.value]
    return {
      total,
      step,
      currentContent: currentTodo?.content ?? "",
    }
  })

  // ── 编排器核心 ──

  async function runBatchExecute() {
    const sid = sessionID.value
    if (!sid || executeDisabled.value) return

    // 队列：in_progress（被中断的，重新执行）+ pending（未开始的）
    const inProgressTodos = todos.value.filter((t) => isInProgress(t) && !isTodoCompleted(t))
    const pendingTodos = todos.value.filter((t) => isPending(t))
    const queue = [...inProgressTodos, ...pendingTodos]
    if (queue.length === 0) return

    orchestratorRunning.value = true
    orchestratorQueue.value = queue
    orchestratorCurrentIndex.value = 0
    orchestratorError.value = null

    data.requestScrollToBottom?.()

    await advanceToNext(sid)
  }

  /**
   * 推进到下一条待办执行。
   * - 标当前条 in_progress
   * - 发送执行 prompt
   * 后续由宿主 onSessionIdle 调用 onAgentIdle() 推进。
   */
  async function advanceToNext(sid: string): Promise<void> {
    if (!orchestratorRunning.value) return
    const idx = orchestratorCurrentIndex.value
    const queue = orchestratorQueue.value

    if (idx < 0 || idx >= queue.length) {
      finishOrchestrator()
      return
    }

    const todo = queue[idx]
    const todoId = todo.id
    const content = typeof todo.content === "string" ? todo.content.trim() : ""
    if (!todoId || !content) {
      // 无 id 或无内容，跳过此条
      orchestratorCurrentIndex.value = idx + 1
      await advanceToNext(sid)
      return
    }

    // 1. 标 in_progress
    if (data.updateTodoStatus) {
      try {
        await data.updateTodoStatus(sid, todoId, "in_progress")
      } catch (e) {
        orchestratorError.value = `标记 in_progress 失败: ${todoId}`
        // 仍继续发送 prompt，即使标状态失败
      }
    }

    // 2. 发送执行 prompt
    const agent = data.getCurrentAgentName?.() ?? ""
    if (data.sendSinglePrompt) {
      data.sendSinglePrompt(sid, content, agent)
    }
  }

  /**
   * SSE idle 回调：LLM 完成当前待办执行。
   * 由宿主在 onSessionIdle 中调用此方法。
   *
   * 只推进下一条，不标记 completed——completed 由后端 todowrite/SSE 负责。
   * 若 cancelOrchestrator 已被调用（用户 Stop），orchestratorRunning 为 false，
   * 此方法直接 return 不推进。
   */
  async function onAgentIdle(): Promise<void> {
    if (!orchestratorRunning.value) return
    const sid = sessionID.value
    if (!sid) return

    const idx = orchestratorCurrentIndex.value

    // 推进到下一条（completed 由后端 todowrite/SSE 更新，前端不预标）
    orchestratorCurrentIndex.value = idx + 1
    if (orchestratorCurrentIndex.value >= orchestratorQueue.value.length) {
      finishOrchestrator()
      return
    }

    await advanceToNext(sid)
  }

  /** 取消编排器执行 */
  function cancelOrchestrator(): void {
    orchestratorRunning.value = false
    orchestratorCurrentIndex.value = -1
    orchestratorQueue.value = []
    orchestratorError.value = null
  }

  function finishOrchestrator(): void {
    orchestratorRunning.value = false
    orchestratorCurrentIndex.value = -1
    orchestratorQueue.value = []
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
    cancelOrchestrator,
    orchestratorRunning,
    orchestratorProgress,
    orchestratorError,
    onAgentIdle,
    hasExecuteCallback: computed(() => Boolean(data.sendSinglePrompt)),
  }
}