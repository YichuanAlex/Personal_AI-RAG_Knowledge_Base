import { ref, onBeforeUnmount } from "vue"
import { getAgentrtSSEUrl } from "./AgentrtHttp"
import { handleSSEEvent, coalesceKey } from "./SseEventHandler"
import type { SessionDataStore } from "./SessionDataContext"

export interface UseSessionSSEOptions {
  directory: string | (() => string)
  store: SessionDataStore
  sessionId: string | (() => string)
  onSessionIdle?: () => void
  onPromptError?: (errorMessage: string) => void
  /** SSE 重连后拉取全量 session status，修正因断线丢失的 idle/busy 状态 */
  rehydrateStatus?: (dir: string) => Promise<Record<string, { type: string }>>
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

  function getDirectory(): string {
    return typeof options.directory === "function" ? options.directory() : options.directory
  }

  function getActiveSessionId(): string | undefined {
    const sid = typeof options.sessionId === "function" ? options.sessionId() : options.sessionId
    return sid || undefined
  }

  function clearQueue() {
    if (flushTimer) {
      clearTimeout(flushTimer)
      flushTimer = undefined
    }
    queue.length = 0
    keyIndex.clear()
  }

  function flush() {
    flushTimer = undefined
    const activeSessionId = getActiveSessionId()
    for (const entry of queue) {
      if (!entry) continue
      handleSSEEvent(entry.payload, options.store, activeSessionId)
      if (entry.payload.type === "session.status") {
        const status = entry.payload.properties?.status
        if (status?.type === "idle") {
          const eventSid = entry.payload.properties?.sessionID
          /** 无当前会话 id（欢迎页 / pending）时勿与 undefined 误匹配，否则会立刻清空 sending，发送钮无法进入停止态 */
          if (activeSessionId && eventSid === activeSessionId) {
            options.onSessionIdle?.()
          }
        }
      }
      // 兼容部分模型/异常路径：仅在会话已 idle 时用 assistant 终态兜底收敛发送态。
      // 执行中 message.updated 可能短暂带 end-turn，若此处直接 onSessionIdle 会导致发送钮/底部栏与 busy 状态来回跳变（闪烁）。
      if (entry.payload.type === "message.updated") {
        const info = entry.payload.properties?.info
        const finish = info?.finish
        const role = info?.role
        const eventSid = info?.sessionID
        const sessionIdle =
          activeSessionId &&
          options.store.session_status[activeSessionId]?.type === "idle"
        if (
          sessionIdle &&
          eventSid === activeSessionId &&
          role === "assistant" &&
          typeof finish === "string" &&
          finish !== "tool-calls" &&
          finish !== "unknown"
        ) {
          options.onSessionIdle?.()
        }
      }
      // prompt_error：后端 prompt 处理异常时广播，需重置发送态并通知用户
      if (entry.payload.type === "prompt_error") {
        const eventSid = entry.payload.properties?.sessionID
        if (activeSessionId && eventSid === activeSessionId) {
          options.onSessionIdle?.()
          options.onPromptError?.(entry.payload.properties?.error ?? "Prompt failed")
        }
      }
      // prompt.complete：后端主循环正常结束，作为 idle 兜底信号
      if (entry.payload.type === "prompt.complete") {
        const eventSid = entry.payload.properties?.sessionID
        if (activeSessionId && eventSid === activeSessionId) {
          options.onSessionIdle?.()
        }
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
            // If active session is now idle, fire onSessionIdle to unstick sending
            const activeSid = getActiveSessionId()
            if (activeSid && statusMap[activeSid]?.type === "idle") {
              options.onSessionIdle?.()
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
  }

  onBeforeUnmount(disconnect)

  return { connected, connect, disconnect }
}
