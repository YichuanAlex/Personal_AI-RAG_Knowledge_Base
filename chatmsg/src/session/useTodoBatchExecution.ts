import { computed, ref, watch, type Ref } from "vue"
import type { Todo } from "../shared/sdk"
import { SessionDataContext, type SessionDataStore } from "./SessionDataContext"
import {
  isTodoCompleted,
  normalizeTodoStatus,
  isBatchExecutionActive,
} from "./sessionTodoUiState"
import {
  extractPlanExitAutoRunSignal,
  loadPersistedConsumedPlanExitSignals,
  persistConsumedPlanExitSignals,
  applyHistoricalPlanExitConsumption,
  type PlanExitAutoRunSignal,
} from "./planExitAutoRun"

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

type AssistantMessageLite = {
  id?: string
  role?: string
  finish?: string
  error?: string
  time?: {
    created?: number
    completed?: number
  }
}

/** 与后端 MainLoopRunner / ChatMessage 一致：end-turn 表示本轮推理结束、无后续 tool-calls */
function isAssistantTurnComplete(finish: string | undefined): boolean {
  if (!finish) return false
  if (finish === "tool-calls" || finish === "unknown") return false
  if (finish === "aborted" || finish === "error") return false
  return true
}

function countAssistantMessages(messages: AssistantMessageLite[]): number {
  return messages.filter((m) => m.role === "assistant").length
}

function latestAssistantMessage(sessionId: string, store: SessionDataStore): {
  message: AssistantMessageLite
  text: string
} | null {
  const messages = (store.message?.[sessionId] ?? []) as AssistantMessageLite[]
  for (let i = messages.length - 1; i >= 0; i--) {
    const msg = messages[i]
    if (msg.role !== "assistant" || !msg.id) continue
    const parts = store.part?.[msg.id] ?? []
    const chunks: string[] = []
    for (const part of parts as Array<{ type?: string; text?: string }>) {
      if (part?.type === "text" && typeof part.text === "string" && part.text.trim()) {
        chunks.push(part.text.trim())
      }
    }
    return { message: msg, text: chunks.join("\n") }
  }
  return null
}

function assistantMessageTimestamp(message: AssistantMessageLite): number {
  const created = message.time?.created
  const completed = message.time?.completed
  if (typeof completed === "number") return completed
  if (typeof created === "number") return created
  return 0
}

/** 最后一条 user 消息之后的 assistant 回复（对应当前 todo 执行轮次） */
function assistantAfterLastUserMessage(
  sessionId: string,
  store: SessionDataStore,
): { message: AssistantMessageLite; text: string } | null {
  const messages = (store.message?.[sessionId] ?? []) as AssistantMessageLite[]
  let lastUserIdx = -1
  for (let i = messages.length - 1; i >= 0; i--) {
    if (messages[i]?.role === "user") {
      lastUserIdx = i
      break
    }
  }
  for (let i = messages.length - 1; i > lastUserIdx; i--) {
    const msg = messages[i]
    if (msg.role !== "assistant" || !msg.id) continue
    const parts = store.part?.[msg.id] ?? []
    const chunks: string[] = []
    for (const part of parts as Array<{ type?: string; text?: string }>) {
      if (part?.type === "text" && typeof part.text === "string" && part.text.trim()) {
        chunks.push(part.text.trim())
      }
    }
    return { message: msg, text: chunks.join("\n") }
  }
  return null
}

/**
 * 前端驱动待办执行编排器。
 *
 * 自动执行仅两种入口：
 * 1. plan_exit 当次：SSE 实时收到 plan_exit 完成信号（非历史消息重扫）
 * 2. 用户手动点击「开始执行 / 继续执行」
 *
 * 核心流程（逐条驱动）：
 * 1. 取第一条 in_progress(重新执行) 或 pending 待办
 * 2. 调 PUT /todo/{todoId} 标 in_progress（通过宿主 onUpdateTodoStatus 回调）
 * 3. 发送系统执行 prompt（通过宿主 onSendSinglePrompt 回调）
 * 4. 等待 SSE session.status.idle（宿主 onSessionIdle 触发编排器 advance）
 * 5. idle 且最新助手消息 finish=end-turn（无 tool-calls）→ 标当前条 completed → 推进下一条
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
  /** SSE 实时到达、尚未消费的 plan_exit 信号 */
  const pendingLivePlanExitSignal = ref<PlanExitAutoRunSignal | null>(null)
  /** 本轮 execute 发出前已有的 assistant 消息数，busy 阶段忽略旧消息 */
  let executionBaselineAssistantCount = 0
  /** 本轮 execute 发出后至少应有的 user 消息数（防止 prompt 尚未入库时误用上一轮 assistant） */
  let executionRequiredMinUserCount = 0
  /** 当前待办 execute 请求发出时间（ms）；完成判定必须匹配该时间之后的 assistant 回复 */
  let currentExecutionStartedAt = 0
  /** 已发出 execute prompt、等待 idle 完成判定的队列下标；-1 表示不在等待 */
  let awaitingIdleForIndex = -1
  /** 防止 onAgentIdle 并发执行导致索引错乱 */
  let onAgentIdleRunning = false
  /** onAgentIdle 执行期间又收到 idle/advance 信号，结束后补跑一轮 */
  let pendingIdleRetry = false
  /** 本会话历史 plan_exit 是否已标记为已消费 */
  let historyBootstrappedForSession: string | null = null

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

  // ── plan_exit 信号：历史消费 + 实时触发 ──

  function collectAllPlanExitAutoRunSignals(): PlanExitAutoRunSignal[] {
    const sid = sessionID.value
    if (!sid) return []
    const results: PlanExitAutoRunSignal[] = []
    const messages = data.store.message?.[sid] ?? []
    for (const msg of messages) {
      if (!msg?.id || msg.role !== "assistant") continue
      const parts = data.store.part?.[msg.id] ?? []
      for (const part of parts) {
        const signal = extractPlanExitAutoRunSignal(msg.id, part)
        if (signal) results.push(signal)
      }
    }
    return results
  }

  function bootstrapHistoricalPlanExitSignals(sid: string): void {
    if (!sid || sid !== sessionID.value) return
    if (historyBootstrappedForSession === sid) return

    const historicalKeys = collectAllPlanExitAutoRunSignals().map((s) => s.key)
    const protectedKeys = pendingLivePlanExitSignal.value ? [pendingLivePlanExitSignal.value.key] : null
    const consumed = applyHistoricalPlanExitConsumption(
      historicalKeys,
      loadPersistedConsumedPlanExitSignals(sid),
      protectedKeys,
    )
    consumedPlanExitSignals.value = consumed
    persistConsumedPlanExitSignals(sid, consumed)
    historyBootstrappedForSession = sid
  }

  function consumePlanExitSignal(signal: PlanExitAutoRunSignal): void {
    const sid = sessionID.value
    if (!sid) return
    const consumed = new Set(consumedPlanExitSignals.value)
    consumed.add(signal.key)
    consumedPlanExitSignals.value = consumed
    persistConsumedPlanExitSignals(sid, consumed)
    pendingLivePlanExitSignal.value = null
  }

  /** 检测是否满足 plan_exit 自动启动条件（不消费信号） */
  function canAutoStart(): boolean {
    const planExitSignal = pendingLivePlanExitSignal.value
    if (!planExitSignal) return false
    if (consumedPlanExitSignals.value.has(planExitSignal.key)) {
      pendingLivePlanExitSignal.value = null
      return false
    }

    if (orchestratorRunning.value) return false
    if (orchestratorFinishedOnce.value) return false
    if (isBusy.value) return false
    if (isCurrentAgentPlan.value) return false
    if (!canExecute.value) return false
    if (isExecuting.value) return false
    if (!data.sendSinglePrompt) return false

    const list = todos.value
    if (list.length === 0) return false

    const hasRunnable = list.some(
      (t) => !isTodoCompleted(t) && normalizeTodoStatus(t) !== "cancelled",
    )
    return hasRunnable
  }

  /** 条件满足时消费 plan_exit 信号并启动编排器 */
  async function tryAutoStart(): Promise<void> {
    const planExitSignal = pendingLivePlanExitSignal.value
    if (!canAutoStart() || !planExitSignal) return
    if (planExitSignal.targetAgent) {
      data.switchCurrentAgent?.(planExitSignal.targetAgent)
    }
    consumePlanExitSignal(planExitSignal)
    await runBatchExecute()
  }

  function onLivePlanExitSignal(signal: PlanExitAutoRunSignal): void {
    const sid = sessionID.value
    if (!sid) return
    if (consumedPlanExitSignals.value.has(signal.key)) return
    pendingLivePlanExitSignal.value = signal
    void tryAutoStart()
  }

  data.registerPlanExitAutoRun?.(onLivePlanExitSignal)
  data.registerPlanExitHistoryLoaded?.((sid) => {
    bootstrapHistoricalPlanExitSignals(sid)
  })

  watch(sessionID, (newSid, oldSid) => {
    if (newSid === oldSid) return
    historyBootstrappedForSession = null
    consumedPlanExitSignals.value = new Set()
    pendingLivePlanExitSignal.value = null
    orchestratorFinishedOnce.value = false
    if (newSid && data.isPlanExitHistoryLoaded?.(newSid)) {
      bootstrapHistoricalPlanExitSignals(newSid)
    }
  })

  // ── 编排器核心 ──

  function buildSingleTodoExecutionPrompt(todo: Todo, step: number, total: number): string {
    return [
      `你现在只执行第 ${step}/${total} 条待办。`,
      "严格约束：",
      "1) 只能执行当前待办，不得开始或承诺下一条待办。",
      "2) 完成本待办后给出简要结果总结，然后结束本轮（不要再调用工具）。",
      "",
      `当前待办：${todo.content}`,
    ].join("\n")
  }

  function evaluateAssistantTurn(
    message: AssistantMessageLite,
    text: string,
  ): { complete: boolean; pause: boolean; reason?: string } {
    const finish = message.finish

    if (finish === "aborted" || finish === "error" || message.error) {
      return {
        complete: false,
        pause: true,
        reason: `当前待办执行被中断：${currentTodoContent()}`,
      }
    }

    if (finish === "tool-calls" || finish === "unknown") {
      return { complete: false, pause: false }
    }

    if (needsUserClarification(text)) {
      return {
        complete: false,
        pause: true,
        reason: `当前待办需要补充信息后再继续：${currentTodoContent()}`,
      }
    }

    if (isAssistantTurnComplete(finish)) {
      return { complete: true, pause: false }
    }

    return { complete: false, pause: false }
  }

  function resolveExecutionAssistantTurn(sid: string): {
    message: AssistantMessageLite
    text: string
  } | null {
    const messages = (data.store.message?.[sid] ?? []) as AssistantMessageLite[]
    const userCount = messages.filter((m) => m.role === "user").length
    if (userCount < executionRequiredMinUserCount) {
      return null
    }

    const turn = assistantAfterLastUserMessage(sid, data.store)
    if (turn && assistantMessageTimestamp(turn.message) >= currentExecutionStartedAt) {
      return turn
    }

    const assistantCount = countAssistantMessages(messages)
    if (assistantCount <= executionBaselineAssistantCount) {
      const latest = latestAssistantMessage(sid, data.store)
      if (latest && assistantMessageTimestamp(latest.message) >= currentExecutionStartedAt) {
        return latest
      }
    }

    return null
  }

  function evaluateCurrentTodoCompletion(sid: string): {
    complete: boolean
    pause: boolean
    reason?: string
  } {
    if (awaitingIdleForIndex < 0 || awaitingIdleForIndex !== orchestratorCurrentIndex.value) {
      return { complete: false, pause: false }
    }

    const sessionIdle = data.store.session_status[sid]?.type === "idle"
    const turn = resolveExecutionAssistantTurn(sid)

    if (turn) {
      const result = evaluateAssistantTurn(turn.message, turn.text)
      // finish=end-turn 可能先于 session.status idle 到达（message.updated 路径）
      if (result.complete || result.pause) {
        return result
      }
      // 已有 assistant 回复但尚未终态：会话仍 busy 时继续等待
      if (!sessionIdle) {
        return { complete: false, pause: false }
      }
    }

    if (!sessionIdle) {
      return { complete: false, pause: false }
    }

    // session 已 idle 但尚无匹配 assistant 终态 → 等待 message.updated 触发 onOrchestratorAdvance
    return { complete: false, pause: false }
  }

  function currentTodoContent(): string {
    const todo = orchestratorQueue.value[orchestratorCurrentIndex.value]
    return todo?.content ?? ""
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
    const messages = (data.store.message?.[sid] ?? []) as AssistantMessageLite[]
    executionBaselineAssistantCount = countAssistantMessages(messages)
    executionRequiredMinUserCount = messages.filter((m) => m.role === "user").length + 1
    currentExecutionStartedAt = Date.now()
    if (data.sendSinglePrompt) {
      data.sendSinglePrompt(sid, prompt, agent)
    }
    awaitingIdleForIndex = idx
  }

  /**
   * SSE idle 回调：LLM 完成当前待办执行。
   * 由宿主在 onSessionIdle 中调用此方法。
   *
   * 自动启动：plan_exit 当次信号在 idle 时触发编排器。
   * 手动推进：编排器运行中 → 最新助手 end-turn → 标 completed → 推进下一条。
   */
  async function onAgentIdle(): Promise<void> {
    if (onAgentIdleRunning) {
      pendingIdleRetry = true
      return
    }
    onAgentIdleRunning = true
    try {
      const sid = sessionID.value
      if (!sid) return

      if (!orchestratorRunning.value && canAutoStart()) {
        await tryAutoStart()
        return
      }

      if (!orchestratorRunning.value) return

      const idx = orchestratorCurrentIndex.value
      const currentTodo = orchestratorQueue.value[idx]
      const completion = evaluateCurrentTodoCompletion(sid)

      if (!completion.complete) {
        if (completion.pause) {
          orchestratorError.value = completion.reason ?? `当前待办未完成，已暂停：${currentTodo?.content ?? ""}`
          finishOrchestrator(false)
        }
        return
      }

      orchestratorError.value = null

      // 标当前条 completed（TodoUpdateTool 已移除，前端编排器负责状态推进）
      // 必须在 updateTodoStatus 成功后才清除 awaitingIdle 并推进索引，防止 pendingIdleRetry 误判或 UI 先行宣告完成
      if (currentTodo?.id && data.updateTodoStatus) {
        try {
          await data.updateTodoStatus(sid, currentTodo.id, "completed")
        } catch (e) {
          orchestratorError.value = `标记 completed 失败: ${currentTodo.id}`
          finishOrchestrator(false)
          return
        }
      } else if (currentTodo?.id) {
        orchestratorError.value = `标记 completed 失败: 缺少 updateTodoStatus 回调`
        finishOrchestrator(false)
        return
      }

      awaitingIdleForIndex = -1

      orchestratorCurrentIndex.value = idx + 1
      if (orchestratorCurrentIndex.value >= orchestratorQueue.value.length) {
        finishOrchestrator(true)
        return
      }

      await advanceToNext(sid)
    } finally {
      onAgentIdleRunning = false
      if (pendingIdleRetry) {
        pendingIdleRetry = false
        void onAgentIdle()
      }
    }
  }

  /** 取消编排器执行 */
  function cancelOrchestrator(): void {
    // 手动停止后保留当前条 in_progress，避免状态“回滚”造成错觉。
    orchestratorRunning.value = false
    orchestratorCurrentIndex.value = -1
    orchestratorQueue.value = []
    orchestratorError.value = null
    orchestratorFinishedOnce.value = false
    executionBaselineAssistantCount = 0
    executionRequiredMinUserCount = 0
    currentExecutionStartedAt = 0
    awaitingIdleForIndex = -1
    pendingIdleRetry = false
    onAgentIdleRunning = false
  }

  function finishOrchestrator(markFinishedOnce: boolean): void {
    orchestratorRunning.value = false
    orchestratorCurrentIndex.value = -1
    orchestratorQueue.value = []
    orchestratorFinishedOnce.value = markFinishedOnce
    executionBaselineAssistantCount = 0
    executionRequiredMinUserCount = 0
    currentExecutionStartedAt = 0
    awaitingIdleForIndex = -1
    pendingIdleRetry = false
    onAgentIdleRunning = false
  }

  // plan_exit 后 todo 可能晚于信号到达；todo / busy 变化时再尝试自动启动或推进
  watch(todos, (newList, oldList) => {
    const newIdSet = new Set(newList.map((t) => t.id).filter(Boolean))
    const oldIds = oldList?.map((t) => t.id).filter(Boolean) ?? []
    const hasNewIds = [...newIdSet].some((id) => !oldIds.includes(id))
    if (hasNewIds) {
      orchestratorFinishedOnce.value = false
    }

    // 全部 completed 后 15s 整表物理删除（SSE 空列表）：列表变短/变空时勿误触发 plan_exit 自动执行
    if (oldList?.length && newList.length < oldList.length && !hasNewIds) return

    if (pendingLivePlanExitSignal.value) {
      void tryAutoStart()
    } else if (orchestratorRunning.value && awaitingIdleForIndex >= 0) {
      void onAgentIdle()
    }
  })

  watch(isBusy, (busy, wasBusy) => {
    if (busy || wasBusy === undefined) return
    if (pendingLivePlanExitSignal.value) {
      void tryAutoStart()
      return
    }
    if (orchestratorRunning.value && awaitingIdleForIndex >= 0) {
      void onAgentIdle()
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
