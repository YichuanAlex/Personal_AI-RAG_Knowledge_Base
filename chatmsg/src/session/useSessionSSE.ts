import { ref, onBeforeUnmount } from "vue"
import { getAgentrtSSEUrl } from "./AgentrtHttp"
import { handleSSEEvent, coalesceKey } from "./SseEventHandler"
import type { SessionDataStore } from "./SessionDataContext"
import type { OrchestratorProgress } from "./useTodoOrchestratorView"
import { emitGroupSessionSse } from "./groupSessionEvents"
import type { PromptSubmitHandler } from "../prompt/PromptSubmitHandler"

/** prompt 生命周期回调入参（SessionPageView 对外暴露） */
export interface PromptLifecycleInfo {
  sessionId: string
}

/** useSessionSSE → SessionPageView 内部 idle 通知（含 rehydrate；宿主 prop 会过滤 rehydrate） */
export type PromptIdleNotifyInfo = PromptLifecycleInfo & {
  reason: "round-end" | "rehydrate"
}

export interface UseSessionSSEOptions {
  directory: string | (() => string)
  store: SessionDataStore
  sessionId: string | (() => string)
  /** 重置 sending / watchdog（每次 SSE idle 信号均会调用，含重连 rehydrate） */
  promptSubmitHandler?: PromptSubmitHandler
  /**
   * 一轮 prompt 结束，或 SSE 重连 rehydrate 需同步 todo 等副作用。
   * `reason: 'round-end'` 时 SessionPageView 才会转发宿主 `onPromptStop` prop。
   */
  onPromptStop?: (info: PromptIdleNotifyInfo) => void
  /**
   * Agent 已接管当前 prompt（后端 `prompt.start`，或 SSE `session.status → busy` 兜底）。
   * 在用户发送且后端开始推理时触发，早于首条 text part 流式输出。
   */
  onPromptStart?: (info: PromptLifecycleInfo) => void
  onPromptError?: (errorMessage: string) => void
  /** SSE 重连后拉取全量 session status，修正因断线丢失的 idle/busy 状态 */
  rehydrateStatus?: (dir: string) => Promise<Record<string, { type: string }>>
  /** 后端编排器 SSE 事件 */
  onOrchestratorStarted?: (progress: OrchestratorProgress) => void
  onOrchestratorProgress?: (progress: OrchestratorProgress) => void
  onOrchestratorPaused?: (progress: OrchestratorProgress) => void
  onOrchestratorCompleted?: (progress: OrchestratorProgress) => void
  onOrchestratorFailed?: (progress: OrchestratorProgress) => void
  /** 智能体切换信号（plan_exit 后回切 originAgent） */
  onAgentSwitch?: (agent: string) => void
  /** 编排器启动时触发贴底滚动 */
  requestScrollToBottom?: () => void
  /** 用户 Stop 后忽略迟到的 session.status busy（由 PromptSubmitHandler 提供） */
  suppressSessionBusy?: () => boolean
}

/**
 * SSE 会话事件流 composable：连接 `/agentrt/system/event`，16ms 合并窗口去重。
 *
 * 提供 clearQueue() 方法供 onAbort 调用，清空已接收但尚未 flush 的事件。
 */
export function useSessionSSE(options: UseSessionSSEOptions) {
  const connected = ref(false)

  let eventSource: EventSource | undefined
  let flushTimer: ReturnType<typeof setTimeout> | undefined
  let hadConnected = false // track whether we've connected at least once (distinguishes reconnect from first connect)

  const queue: Array<{ payload: { type: string; properties: any }; key: string; slot: number } | undefined> = []
  const keyIndex = new Map<string, number>()

  /** 当前会话是否处于一轮 prompt 执行中（busy → idle 为一轮） */
  let promptRoundActive = false
  /** 当前轮是否已向宿主通知过 onPromptStart */
  let promptStartNotified = false

  function getDirectory(): string {
    return typeof options.directory === "function" ? options.directory() : options.directory
  }

  function getActiveSessionId(): string | undefined {
    const sid = typeof options.sessionId === "function" ? options.sessionId() : options.sessionId
    return sid || undefined
  }

  function syncPromptRoundFromStore(activeSessionId: string | undefined): void {
    if (!activeSessionId) return
    const st = options.store.session_status[activeSessionId]
    if (st?.type === "busy") {
      if (!promptRoundActive) {
        promptRoundActive = true
        promptStartNotified = false
      }
    }
  }

  function clearQueue() {
    if (flushTimer) {
      clearTimeout(flushTimer)
      flushTimer = undefined
    }
    queue.length = 0
    keyIndex.clear()
  }

  function tryFirePromptStart(activeSessionId: string | undefined): void {
    if (!activeSessionId || !promptRoundActive || promptStartNotified) return
    promptStartNotified = true
    options.onPromptStart?.({ sessionId: activeSessionId })
  }

  function tryFirePromptStop(activeSessionId: string | undefined): boolean {
    if (!activeSessionId || !promptRoundActive) return false
    if (options.store.session_status[activeSessionId]?.type !== "idle") return false
    promptRoundActive = false
    promptStartNotified = false
    options.onPromptStop?.({ sessionId: activeSessionId, reason: "round-end" })
    return true
  }

  function notifyIdleSync(activeSessionId: string | undefined): void {
    if (!activeSessionId) return
    options.promptSubmitHandler?.onSessionIdle()
    options.onPromptStop?.({ sessionId: activeSessionId, reason: "rehydrate" })
  }

  function flush() {
    flushTimer = undefined
    const activeSessionId = getActiveSessionId()
    syncPromptRoundFromStore(activeSessionId)

    let latestSessionStatus: "busy" | "idle" | undefined
    let forceIdleSignal = false

    for (const entry of queue) {
      if (!entry) continue
      if (
        entry.payload.type === "session.status" &&
        options.suppressSessionBusy?.() &&
        entry.payload.properties?.status?.type === "busy"
      ) {
        const eventSid = entry.payload.properties?.sessionID
        if (activeSessionId && eventSid === activeSessionId) {
          continue
        }
      }
      handleSSEEvent(entry.payload, options.store, activeSessionId)
      syncPromptRoundFromStore(activeSessionId)

      // ── orchestrator.* 事件 ──
      const eventType = entry.payload.type
      if (
        eventType === "group.phase" ||
        eventType === "group.user_queue"
      ) {
        const eventSid = entry.payload.properties?.sessionId
        if (!activeSessionId || eventSid === activeSessionId) {
          emitGroupSessionSse(entry.payload)
        }
      }
      // ── orchestrator.* 事件 ──
      if (eventType?.startsWith("orchestrator.") && activeSessionId) {
        const progress = entry.payload.properties as OrchestratorProgress | undefined
        if (progress?.sessionID === activeSessionId) {
          if (eventType === "orchestrator.started") {
            options.onOrchestratorStarted?.(progress)
            options.requestScrollToBottom?.()
          } else if (eventType === "orchestrator.progress") {
            options.onOrchestratorProgress?.(progress)
          } else if (eventType === "orchestrator.paused") {
            options.onOrchestratorPaused?.(progress)
          } else if (eventType === "orchestrator.completed") {
            options.onOrchestratorCompleted?.(progress)
          } else if (eventType === "orchestrator.failed") {
            options.onOrchestratorFailed?.(progress)
          }
        }
      }
      if (entry.payload.type === "agent.switch") {
        const eventSid = entry.payload.properties?.sessionID
        const agent = entry.payload.properties?.agent
        if (activeSessionId && eventSid === activeSessionId && typeof agent === "string" && agent) {
          options.onAgentSwitch?.(agent)
        }
      }

      if (entry.payload.type === "session.status") {
        const status = entry.payload.properties?.status
        const eventSid = entry.payload.properties?.sessionID
        if (
          activeSessionId &&
          eventSid === activeSessionId &&
          (status?.type === "busy" || status?.type === "idle")
        ) {
          latestSessionStatus = status.type
        }
        if (status?.type === "busy" && activeSessionId && eventSid === activeSessionId) {
          if (!promptRoundActive) {
            promptRoundActive = true
            promptStartNotified = false
          }
          tryFirePromptStart(activeSessionId)
        }
      }

      if (entry.payload.type === "prompt.start") {
        const eventSid = entry.payload.properties?.sessionID as string | undefined
        if (activeSessionId && eventSid === activeSessionId) {
          if (!promptRoundActive) {
            promptRoundActive = true
            promptStartNotified = false
          }
          tryFirePromptStart(activeSessionId)
        }
      }

      // prompt_error：后端 prompt 处理异常时广播，需重置发送态并通知用户
      if (entry.payload.type === "prompt_error") {
        const eventSid = entry.payload.properties?.sessionID
        if (activeSessionId && eventSid === activeSessionId) {
          forceIdleSignal = true
          options.onPromptError?.(entry.payload.properties?.error ?? "Prompt failed")
        }
      }
      // prompt.complete：后端主循环正常结束，作为 idle 兜底信号
      if (entry.payload.type === "prompt.complete") {
        const eventSid = entry.payload.properties?.sessionID
        if (activeSessionId && eventSid === activeSessionId) {
          forceIdleSignal = true
        }
      }
    }

    const shouldGoIdle =
      activeSessionId &&
      latestSessionStatus !== "busy" &&
      (latestSessionStatus === "idle" || forceIdleSignal)

    if (latestSessionStatus === "busy" && activeSessionId) {
      options.promptSubmitHandler?.onSessionBusy()
    }

    if (shouldGoIdle && activeSessionId) {
      options.promptSubmitHandler?.onSessionIdle()
      if (!tryFirePromptStop(activeSessionId)) {
        options.onPromptStop?.({ sessionId: activeSessionId, reason: "rehydrate" })
      }
    }

    queue.length = 0
    keyIndex.clear()
  }

  function scheduleFlush() {
    if (flushTimer) return
    flushTimer = setTimeout(flush, 16)
  }

  function onMessage(event: MessageEvent) {
    try {
      const raw = JSON.parse(event.data as string) as any
      const data: { type: string; properties: any } | null = raw.payload ?? (raw.type ? raw : null)
      if (!data) return
      const { type } = data
      if (type === "server.connected" || type === "server.heartbeat" || type === "server.instance.disposed") return

      const payload = data
      const key = coalesceKey(payload)

      if (key) {
        const existingSlot = keyIndex.get(key)
        if (existingSlot !== undefined) {
          queue[existingSlot] = undefined
        }
        const slot = queue.length
        queue.push({ payload, key, slot })
        keyIndex.set(key, slot)
      } else {
        queue.push({ payload, key: "", slot: queue.length })
      }

      scheduleFlush()
    } catch {
      /* ignore */
    }
  }

  function connect() {
    const dir = getDirectory()
    if (!dir) return

    if (eventSource) {
      eventSource.close()
    }

    const url = getAgentrtSSEUrl(dir)
    eventSource = new EventSource(url)

    eventSource.onopen = () => {
      connected.value = true
      // On reconnect (not first connect), re-fetch session status from backend
      // to correct store state that may have gone stale during the disconnect.
      if (hadConnected && options.rehydrateStatus) {
        const dir = getDirectory()
        if (dir) {
          options.rehydrateStatus(dir).then((statusMap) => {
            for (const [sid, status] of Object.entries(statusMap)) {
              options.store.session_status[sid] = status as any
            }
            // 重连后若会话已 idle，仅做内部 sending 清理，不通知宿主 onPromptStop
            const activeSid = getActiveSessionId()
            if (activeSid && statusMap[activeSid]?.type === "idle") {
              notifyIdleSync(activeSid)
            }
          }).catch(() => {})
        }
      }
      hadConnected = true
    }

    eventSource.onmessage = onMessage

    eventSource.onerror = () => {
      connected.value = false
    }
  }

  function disconnect() {
    if (eventSource) {
      eventSource.close()
      eventSource = undefined
    }
    connected.value = false
    clearQueue()
    promptRoundActive = false
    promptStartNotified = false
  }

  onBeforeUnmount(disconnect)

  return { connected, connect, disconnect, clearQueue }
}
