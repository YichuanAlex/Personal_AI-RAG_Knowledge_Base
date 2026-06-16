import { computed, ref, watch, type Ref } from "vue"
import type { Todo } from "../shared/sdk"
import {
  isTodoCompleted,
  normalizeTodoStatus,
  dockBadgeText,
  dockHeaderTitle,
  truncateTodoContent,
  executionStepSummary,
} from "./sessionTodoUiState"
import { SessionDataContext } from "./SessionDataContext"
import { getAgentrtHttpPrefix, withDirectory } from "./AgentrtHttp"

/**
 * 后端编排器视图薄层 — 不跑状态机，只订阅 SSE + 调 API + 暴露 UI 派生量。
 *
 * 替代 useTodoBatchExecution 的编排逻辑；前端不再是队列推进方，
 * 后端 TodoOrchestrator 是唯一真相源。
 */
export function useTodoOrchestratorView(sessionID: Ref<string>, todos: Ref<Todo[]>) {
  const sessionData = SessionDataContext.use()

  // ── 编排器状态（来自 SSE orchestrator.* 事件） ──

  const orchestratorState = ref<"IDLE" | "RUNNING" | "PAUSED" | "COMPLETED" | "FAILED">("IDLE")
  const orchestratorRunTotal = ref(0)
  const orchestratorRunStep = ref(0)
  const orchestratorCurrentContent = ref("")
  const orchestratorReason = ref<string | null>(null)
  const orchestratorTrigger = ref<string | null>(null)
  const orchestratorScope = ref<string | null>(null)

  function orchestrateUrl(path: string): string {
    const prefix = getAgentrtHttpPrefix()
    return withDirectory(`${prefix}/session/${encodeURIComponent(sessionID.value)}${path}`, sessionData.directory)
  }

  // ── SSE 事件处理 ──

  function handleOrchestratorStarted(progress: OrchestratorProgress) {
    orchestratorState.value = "RUNNING"
    syncOrchestratorStoreState("RUNNING")
    orchestratorRunTotal.value = progress.runTotal ?? 0
    orchestratorRunStep.value = progress.runStep ?? 0
    orchestratorCurrentContent.value = progress.currentContent ?? ""
    orchestratorTrigger.value = progress.trigger ?? null
    orchestratorScope.value = progress.scope ?? null
    orchestratorReason.value = null
  }

  function handleOrchestratorProgress(progress: OrchestratorProgress) {
    orchestratorState.value = "RUNNING"
    syncOrchestratorStoreState("RUNNING")
    orchestratorRunStep.value = progress.runStep ?? 0
    orchestratorCurrentContent.value = progress.currentContent ?? ""
  }

  function handleOrchestratorPaused(progress: OrchestratorProgress) {
    orchestratorState.value = "PAUSED"
    syncOrchestratorStoreState("PAUSED")
    orchestratorReason.value = progress.reason ?? null
  }

  function handleOrchestratorCompleted(progress: OrchestratorProgress) {
    void progress
    orchestratorState.value = "COMPLETED"
    syncOrchestratorStoreState("COMPLETED")
    orchestratorReason.value = null
  }

  function handleOrchestratorFailed(progress: OrchestratorProgress) {
    orchestratorState.value = "FAILED"
    syncOrchestratorStoreState("FAILED")
    orchestratorReason.value = progress.reason ?? null
  }

  // ── 冷启动恢复 ──

  async function fetchOrchestratorStatus() {
    if (!sessionID.value) return
    try {
      const resp = await fetch(orchestrateUrl("/todo/orchestrate/status"))
      if (resp.ok) {
        const data = await resp.json() as { state?: string; progress?: OrchestratorProgress }
        if (data.state) {
          orchestratorState.value = data.state as OrchestratorState
          syncOrchestratorStoreState(data.state as OrchestratorState)
        }
        if (data.progress) {
          orchestratorRunTotal.value = data.progress.runTotal ?? 0
          orchestratorRunStep.value = data.progress.runStep ?? 0
          orchestratorCurrentContent.value = data.progress.currentContent ?? ""
          orchestratorReason.value = data.progress.reason ?? null
        }
      }
    } catch {
      // 非关键路径，静默失败
    }
  }

  // ── 遥控 API ──

  async function startOrchestrate(scope?: string, count?: number) {
    if (!sessionID.value) return
    const agent = sessionData.getCurrentAgentName?.() ?? ""
    try {
      const resp = await fetch(orchestrateUrl("/todo/orchestrate"), {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "start", scope: scope ?? "ALL", count, agent }),
      })
      if (resp.ok) {
        sessionData.requestScrollToBottom?.()
      }
      return resp.ok
    } catch {
      return false
    }
  }

  async function resumeOrchestrate() {
    if (!sessionID.value) return false
    try {
      const resp = await fetch(orchestrateUrl("/todo/orchestrate"), {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "resume" }),
      })
      if (resp.ok) {
        const data = await resp.json() as { resumed?: boolean; state?: OrchestratorState; progress?: OrchestratorProgress }
        if (data.state) {
          orchestratorState.value = data.state
          syncOrchestratorStoreState(data.state)
        }
        if (data.progress) {
          orchestratorRunTotal.value = data.progress.runTotal ?? orchestratorRunTotal.value
          orchestratorRunStep.value = data.progress.runStep ?? orchestratorRunStep.value
          orchestratorCurrentContent.value = data.progress.currentContent ?? orchestratorCurrentContent.value
        }
        if (data.resumed) {
          sessionData.requestScrollToBottom?.()
          return true
        }
      }
    } catch {
      // fall through to start
    }
    return startOrchestrate("ALL")
  }

  async function pauseOrchestrate() {
    if (!sessionID.value) return
    try {
      const resp = await fetch(orchestrateUrl("/todo/orchestrate"), {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ action: "pause" }),
      })
      if (resp.ok) {
        const data = await resp.json() as { state?: OrchestratorState }
        if (data.state) {
          orchestratorState.value = data.state
          syncOrchestratorStoreState(data.state)
        }
      } else {
        await fetchOrchestratorStatus()
      }
    } catch {
      await fetchOrchestratorStatus()
    }
  }

  function syncOrchestratorStoreState(state: OrchestratorState) {
    const store = sessionData.store as typeof sessionData.store & { orchestratorState?: string }
    store.orchestratorState = state
  }

  // ── UI 派生量 ──

  const isOrchestratorRunning = computed(() => orchestratorState.value === "RUNNING")
  const isOrchestratorPaused = computed(() => orchestratorState.value === "PAUSED")

  const summary = computed(() => executionStepSummary(todos.value))

  watch(
    todos,
    (next) => {
      const s = executionStepSummary(next)
      if (
        (orchestratorState.value === "COMPLETED" || orchestratorState.value === "FAILED")
        && !s.allDone
        && s.total > 0
      ) {
        orchestratorState.value = "IDLE"
        syncOrchestratorStoreState("IDLE")
        orchestratorRunTotal.value = 0
        orchestratorRunStep.value = 0
        orchestratorCurrentContent.value = ""
        orchestratorReason.value = null
      }
    },
    { deep: true },
  )

  const hasRunnable = computed(() => {
    return todos.value.some(
      (t) => !isTodoCompleted(t) && normalizeTodoStatus(t) !== "cancelled",
    )
  })

  const hasStarted = computed(() => {
    return summary.value.completed > 0 || summary.value.hasInProgress
  })

  const showExecuteAll = computed(
    () => hasRunnable.value && !hasStarted.value && !isOrchestratorRunning.value,
  )

  const showContinue = computed(
    () =>
      hasRunnable.value
      && hasStarted.value
      && !isOrchestratorRunning.value
      && !showExecuteAll.value,
  )

  const executeDisabled = computed(() => isOrchestratorRunning.value)

  const isCurrentAgentPlan = computed(() => false) // 由宿主注入

  const headerTitle = computed(() => {
    if (isOrchestratorRunning.value && orchestratorRunTotal.value > 0) {
      const step = orchestratorRunStep.value
      const total = orchestratorRunTotal.value
      const content = orchestratorCurrentContent.value
      if (content) {
        return truncateTodoContent(content, 48)
      }
      if (step > 0) {
        return `执行中 ${step}/${total}`
      }
    }
    if (isOrchestratorRunning.value && orchestratorCurrentContent.value) {
      return truncateTodoContent(orchestratorCurrentContent.value, 48)
    }
    return dockHeaderTitle(todos.value)
  })

  const badgeText = computed(() => {
    if (summary.value.allDone && summary.value.total > 0) {
      return `${summary.value.total}/${summary.value.total}`
    }
    if (isOrchestratorRunning.value && orchestratorRunTotal.value > 0) {
      const step = orchestratorRunStep.value
      return `${step > 0 ? step : 1}/${orchestratorRunTotal.value}`
    }
    return dockBadgeText(todos.value)
  })

  return {
    orchestratorState,
    orchestratorRunTotal,
    orchestratorRunStep,
    orchestratorCurrentContent,
    orchestratorReason,
    orchestratorTrigger,
    orchestratorScope,
    isOrchestratorRunning,
    isOrchestratorPaused,
    showExecuteAll,
    showContinue,
    executeDisabled,
    hasRunnable,
    isCurrentAgentPlan,
    headerTitle,
    badgeText,
    summary,
    handleOrchestratorStarted,
    handleOrchestratorProgress,
    handleOrchestratorPaused,
    handleOrchestratorCompleted,
    handleOrchestratorFailed,
    startOrchestrate,
    resumeOrchestrate,
    pauseOrchestrate,
    fetchOrchestratorStatus,
  }
}

export type OrchestratorState = "IDLE" | "RUNNING" | "PAUSED" | "COMPLETED" | "FAILED"

export type OrchestratorProgress = {
  sessionID?: string
  state?: string
  trigger?: string
  scope?: string
  runTotal?: number
  runStep?: number
  currentTodoId?: string
  currentContent?: string
  sessionTodoTotal?: number
  sessionTodoCompleted?: number
  reason?: string
}

export type TodoOrchestratorHandlers = Pick<
  ReturnType<typeof useTodoOrchestratorView>,
  | "handleOrchestratorStarted"
  | "handleOrchestratorProgress"
  | "handleOrchestratorPaused"
  | "handleOrchestratorCompleted"
  | "handleOrchestratorFailed"
  | "fetchOrchestratorStatus"
  | "pauseOrchestrate"
>
