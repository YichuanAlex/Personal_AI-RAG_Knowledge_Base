import { computed, ref, watch, type Ref } from "vue"
import type { Todo } from "../shared/sdk"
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
 * 5. idle 到达 → 标当前条 completed → 推进下一条
 * 6. 全部完成 → 编排器结束
 */
export function useTodoBatchExecution(sessionID: Ref<string>, todos: Ref<Todo[]>) {
  const data = SessionDataContext.use()

  // ── 编排器状态 ──
  const orchestratorRunning = ref(false)
  const orchestratorQueue = ref<Todo[]>([])
  const orchestratorCurrentIndex = ref(-1)
  const orchestratorError = ref<string | null>(null)
  /** 编排器已完成一轮，阻止因 SSE 时序差导致重复自动执行 */
  const orchestratorFinishedOnce = ref(false)
  /** 防止 onAgentIdle 并发执行导致索引错乱 */
  let onAgentIdleRunning = false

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

  // ── 自动执行 ──

  /** 检测是否应自动启动 skill 来源待办执行 */
  function shouldAutoStart(): boolean {
    if (orchestratorRunning.value) return false
    if (orchestratorFinishedOnce.value) return false
    if (isBusy.value) return false
    if (isCurrentAgentPlan.value) return false
    if (!canExecute.value) return false
    if (isExecuting.value) return false
    if (!data.sendSinglePrompt) return false

    const list = todos.value
    if (list.length === 0) return false

    // 有 skill 来源且无 plan 来源时才自动执行
    const hasSkill = list.some((t) => t.source === "skill")
    const hasPlan = list.some((t) => t.source === "plan")
    if (!hasSkill || hasPlan) return false

    // 有可执行的 skill 来源待办（pending 或 in_progress）
    return list.some(
      (t) => t.source === "skill" && !isTodoCompleted(t) && normalizeTodoStatus(t) !== "cancelled",
    )
  }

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
    orchestratorFinishedOnce.value = false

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
   * 自动启动：skill 来源待办在 idle 时自动触发编排器。
   * 手动推进：编排器运行中 → 标当前条 completed → 推进下一条。
   */
  async function onAgentIdle(): Promise<void> {
    if (onAgentIdleRunning) return
    onAgentIdleRunning = true
    try {
      const sid = sessionID.value
      if (!sid) return

      // 自动启动 skill 来源待办执行
      if (!orchestratorRunning.value && shouldAutoStart()) {
        await runBatchExecute()
        return
      }

      if (!orchestratorRunning.value) return

      const idx = orchestratorCurrentIndex.value
      const currentTodo = orchestratorQueue.value[idx]

      // 标当前条 completed（TodoUpdateTool 已移除，前端编排器负责状态推进）
      if (currentTodo?.id && data.updateTodoStatus) {
        try {
          await data.updateTodoStatus(sid, currentTodo.id, "completed")
        } catch (e) {
          // 标 completed 失败仍继续推进
        }
      }

      orchestratorCurrentIndex.value = idx + 1
      if (orchestratorCurrentIndex.value >= orchestratorQueue.value.length) {
        finishOrchestrator()
        return
      }

      await advanceToNext(sid)
    } finally {
      onAgentIdleRunning = false
    }
  }

  /** 取消编排器执行 */
  function cancelOrchestrator(): void {
    // 重置当前 in_progress 的 todo 回 pending（避免 UI 卡在"执行中"）
    const idx = orchestratorCurrentIndex.value
    const currentTodo = orchestratorQueue.value[idx]
    if (currentTodo?.id && data.updateTodoStatus) {
      const sid = sessionID.value
      if (sid) {
        data.updateTodoStatus(sid, currentTodo.id, "pending").catch(() => {})
      }
    }
    orchestratorRunning.value = false
    orchestratorCurrentIndex.value = -1
    orchestratorQueue.value = []
    orchestratorError.value = null
    orchestratorFinishedOnce.value = false
    onAgentIdleRunning = false
  }

  function finishOrchestrator(): void {
    orchestratorRunning.value = false
    orchestratorCurrentIndex.value = -1
    orchestratorQueue.value = []
    orchestratorFinishedOnce.value = true
    onAgentIdleRunning = false
  }

  // ── 安全网：todo SSE 在 session 已 idle 时到达的兜底触发 ──
  watch(todos, (newList, oldList) => {
    // 新增 todo ID 时重置 finishedOnce 守卫（允许自动执行新待办）
    const newIds = newList.map((t) => t.id)
    const oldIds = oldList?.map((t) => t.id) ?? []
    if (newIds.some((id) => id && !oldIds.includes(id))) {
      orchestratorFinishedOnce.value = false
    }

    if (shouldAutoStart()) {
      runBatchExecute()
    }
  })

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