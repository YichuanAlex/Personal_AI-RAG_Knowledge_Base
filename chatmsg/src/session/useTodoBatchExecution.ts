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

function needsUserClarification(text: string): boolean {
  const normalized = text.trim().toLowerCase()
  if (!normalized) return false
  const hints = [
    "需要你确认",
    "请你确认",
    "请确认",
    "请补充",
    "请提供",
    "无法继续",
    "缺少",
    "需要更多信息",
    "请明确",
    "need your confirmation",
    "please confirm",
    "please provide",
    "cannot continue",
    "missing information",
  ]
  return hints.some((hint) => normalized.includes(hint))
}

/**
 * 前端驱动待办执行编排器。
 *
 * 核心流程（逐条驱动）：
 * 1. 取第一条 in_progress(重新执行) 或 pending 待办
 * 2. 调 PUT /todo/{todoId} 标 in_progress（通过宿主 onUpdateTodoStatus 回调）
 * 3. 发送系统执行 prompt（通过宿主 onSendSinglePrompt 回调）
 * 4. 等待 SSE session.status.idle（宿主 onSessionIdle 触发编排器 advance）
 * 5. idle 到达且检测到完成标记 → 标当前条 completed → 推进下一条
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
  /** 已消费的 plan_exit 自动执行信号（messageID:partID） */
  const consumedPlanExitSignals = ref<Set<string>>(new Set())
  /** 当前待办完成标记，idle 时必须在回复中命中后才允许推进 */
  const currentDoneMarker = ref<string | null>(null)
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

  function latestPlanExitAutoRunSignal(): { key: string; targetAgent?: string } | null {
    const sid = sessionID.value
    if (!sid) return null
    const messages = data.store.message?.[sid] ?? []
    for (let m = messages.length - 1; m >= 0; m--) {
      const msg = messages[m] as { id?: string; role?: string }
      if (!msg?.id || msg.role !== "assistant") continue
      const parts = data.store.part?.[msg.id] ?? []
      for (let p = parts.length - 1; p >= 0; p--) {
        const part = parts[p] as {
          id?: string
          type?: string
          tool?: string
          state?: { status?: string; metadata?: Record<string, unknown> }
          metadata?: Record<string, unknown>
        }
        if (part?.type !== "tool" || part?.tool !== "plan_exit" || !part.id) continue
        if (part.state?.status === "error") continue
        const metadata = (part.state?.metadata ?? part.metadata ?? {}) as Record<string, unknown>
        const autoSwitch = metadata.autoSwitch === true
        const autoExecute = metadata.autoExecutePlanTodos === true || metadata.trigger === "plan_exit"
        if (!autoSwitch || !autoExecute) continue
        const target = typeof metadata.originAgent === "string"
          ? metadata.originAgent.trim()
          : typeof metadata.agent === "string"
            ? metadata.agent.trim()
            : ""
        return { key: `${msg.id}:${part.id}`, targetAgent: target || undefined }
      }
    }
    return null
  }

  /** 检测是否应自动启动待办执行（skill 自动 + plan_exit 信号自动） */
  function shouldAutoStart(): boolean {
    const planExitSignal = latestPlanExitAutoRunSignal()
    const hasUnconsumedPlanExitSignal = Boolean(
      planExitSignal && !consumedPlanExitSignals.value.has(planExitSignal.key),
    )
    if (hasUnconsumedPlanExitSignal && planExitSignal?.targetAgent) {
      data.switchCurrentAgent?.(planExitSignal.targetAgent)
    }

    if (orchestratorRunning.value) return false
    if (orchestratorFinishedOnce.value) return false
    if (isBusy.value) return false
    if (isCurrentAgentPlan.value && !hasUnconsumedPlanExitSignal) return false
    if (!canExecute.value) return false
    if (isExecuting.value) return false
    if (!data.sendSinglePrompt) return false

    const list = todos.value
    if (list.length === 0) return false

    // plan_exit 信号：允许 plan 来源待办自动执行一次
    if (hasUnconsumedPlanExitSignal && planExitSignal) {
      const hasRunnableBySignal = list.some(
        (t) =>
          (t.source === "plan" || t.source === "skill") &&
          !isTodoCompleted(t) &&
          normalizeTodoStatus(t) !== "cancelled",
      )
      if (!hasRunnableBySignal) return false
      consumedPlanExitSignals.value.add(planExitSignal.key)
      return true
    }

    // 兼容旧逻辑：有 skill 来源且无 plan 来源时自动执行
    const hasSkill = list.some((t) => t.source === "skill")
    const hasPlan = list.some((t) => t.source === "plan")
    if (!hasSkill || hasPlan) return false

    // 有可执行的 skill 来源待办（pending 或 in_progress）
    return list.some(
      (t) => t.source === "skill" && !isTodoCompleted(t) && normalizeTodoStatus(t) !== "cancelled",
    )
  }

  // ── 编排器核心 ──

  function buildSingleTodoExecutionPrompt(todo: Todo, step: number, total: number): string {
    const marker = `TODO_DONE:${todo.id}`
    return [
      `你现在只执行第 ${step}/${total} 条待办。`,
      "严格约束：",
      "1) 只能执行当前待办，不得开始或承诺下一条待办。",
      "2) 当前待办未完成时，不得输出“继续下一步/进入下一步”。",
      "3) 仅当当前待办已完成时，最后一行单独输出完成标记。",
      "",
      `当前待办：${todo.content}`,
      "",
      `完成标记（必须原样输出在最后一行）：${marker}`,
    ].join("\n")
  }

  function latestAssistantText(sessionId: string): string {
    const messages = data.store.message?.[sessionId] ?? []
    for (let i = messages.length - 1; i >= 0; i--) {
      const msg = messages[i] as { id?: string; role?: string }
      if (msg.role !== "assistant" || !msg.id) continue
      const parts = data.store.part?.[msg.id] ?? []
      const chunks: string[] = []
      for (const part of parts as Array<{ type?: string; text?: string }>) {
        if (part?.type === "text" && typeof part.text === "string" && part.text.trim()) {
          chunks.push(part.text.trim())
        }
      }
      if (chunks.length > 0) return chunks.join("\n")
    }
    return ""
  }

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
      finishOrchestrator(true)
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
        finishOrchestrator(false)
        return
      }
    }

    // 2. 发送执行 prompt
    const agent = data.getCurrentAgentName?.() ?? ""
    const prompt = buildSingleTodoExecutionPrompt(todo, idx + 1, queue.length)
    currentDoneMarker.value = `TODO_DONE:${todo.id}`
    if (data.sendSinglePrompt) {
      data.sendSinglePrompt(sid, prompt, agent)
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
      const requiredMarker = currentDoneMarker.value

      // 仅当检测到当前条完成标记，才允许推进 completed
      if (requiredMarker) {
        const text = latestAssistantText(sid)
        if (!text.includes(requiredMarker)) {
          const blockedByClarification = needsUserClarification(text)
          orchestratorError.value = blockedByClarification
            ? `当前待办需要补充信息后再继续：${currentTodo?.content ?? ""}`
            : `未检测到当前待办完成标记，已暂停：${currentTodo?.content ?? ""}`
          // 需要用户补充信息的场景：保持 in_progress，避免步号回退到 1/3 造成“回滚”错觉。
          // 普通执行失败场景：回退 pending，允许重新执行该条。
          if (!blockedByClarification && currentTodo?.id && data.updateTodoStatus) {
            await data.updateTodoStatus(sid, currentTodo.id, "pending").catch(() => {})
          }
          finishOrchestrator(false)
          return
        }
      }

      // 标当前条 completed（TodoUpdateTool 已移除，前端编排器负责状态推进）
      if (currentTodo?.id && data.updateTodoStatus) {
        try {
          await data.updateTodoStatus(sid, currentTodo.id, "completed")
        } catch (e) {
          orchestratorError.value = `标记 completed 失败: ${currentTodo.id}`
          finishOrchestrator(false)
          return
        }
      }

      orchestratorCurrentIndex.value = idx + 1
      currentDoneMarker.value = null
      if (orchestratorCurrentIndex.value >= orchestratorQueue.value.length) {
        finishOrchestrator(true)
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
    currentDoneMarker.value = null
    onAgentIdleRunning = false
  }

  function finishOrchestrator(markFinishedOnce: boolean): void {
    orchestratorRunning.value = false
    orchestratorCurrentIndex.value = -1
    orchestratorQueue.value = []
    orchestratorFinishedOnce.value = markFinishedOnce
    currentDoneMarker.value = null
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