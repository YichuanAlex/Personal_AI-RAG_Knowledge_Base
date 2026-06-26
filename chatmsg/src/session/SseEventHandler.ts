import type { Message, Part, SessionStatus, Todo } from "../shared/sdk"
import type { QuestionRequestLite, SessionDataStore, SurfaceRequest } from "./SessionDataContext"
import { setPersistedSessionTodos } from "./sessionTodoUiState"
import { publishA2uiSurfaceStore } from "../shared/a2ui/a2uiSurfaceStoreBridge"
import { logSessionSyncPartUpdated } from "./SessionSyncDebugLog"

/** 替换 part 数组引用，确保 Vue reactive 必定触发时间线重绘 */
function writePartToStore(store: SessionDataStore, messageID: string, part: Part): void {
  const parts = store.part[messageID]
  if (!parts) {
    store.part[messageID] = [part]
    return
  }
  const idx = parts.findIndex((p: Part) => p.id === part.id)
  if (idx >= 0) {
    const existing = parts[idx] as Part & { metadata?: { answers?: unknown } }
    const incoming = part as Part & { metadata?: { answers?: unknown } }
    if (
      part.type === "plugin" &&
      ((existing.metadata as Record<string, unknown> | undefined)?.answers &&
      typeof (existing.metadata as Record<string, unknown>)["answers"] === "object" &&
      Object.keys((existing.metadata as Record<string, unknown>)["answers"] as object).length > 0 &&
      (!(incoming.metadata as Record<string, unknown> | undefined)?.answers ||
        Object.keys((incoming.metadata as Record<string, unknown>)["answers"] as object).length === 0))
    ) {
      const existingMeta = existing.metadata as Record<string, unknown>
      const incomingMeta = incoming.metadata as Record<string, unknown>
      const merged = {
        ...part,
        metadata: {
          ...part.metadata,
          answers: existingMeta.answers,
          interactionStatus: (existingMeta.interactionStatus ?? incomingMeta.interactionStatus) as string | undefined,
          interactionType: (existingMeta.interactionType ?? incomingMeta.interactionType) as string | undefined,
          surfaceId: (existingMeta.surfaceId ?? incomingMeta.surfaceId) as string | undefined,
        },
      } as Part
      store.part[messageID] = [...parts.slice(0, idx), merged, ...parts.slice(idx + 1)]
      return
    }
    store.part[messageID] = [...parts.slice(0, idx), part, ...parts.slice(idx + 1)]
    return
  }
  store.part[messageID] = [...parts, part]
}

function extractSessionId(payload: { type: string; properties: any }): string | undefined {
  switch (payload.type) {
    case "session.status":
      return payload.properties.sessionID
    case "message.updated":
      return payload.properties.info?.sessionID
    case "message.part.updated":
      return payload.properties.part?.sessionID
    case "workspace.file.updated":
      return payload.properties.sessionID
    case "interact.asked":
      return payload.properties.sessionID
    case "interact.replied":
    case "interact.rejected":
    case "interact.timed_out":
      return payload.properties.sessionID
    case "todo.updated":
      return payload.properties.sessionID
    default:
      return undefined
  }
}

function bumpWorkspaceFileTick(store: SessionDataStore, sessionID: string): void {
  if (!sessionID) return
  const bucket = store.workspace_file_tick ?? {}
  bucket[sessionID] = (bucket[sessionID] ?? 0) + 1
  store.workspace_file_tick = { ...bucket }
}

/**
 * SSE 事件 → Vue reactive store 变更。
 *
 * @param activeSessionId - 当前活跃会话 ID；非当前会话的事件会被忽略，避免串扰
 */
export function handleSSEEvent(
  payload: { type: string; properties: any },
  store: SessionDataStore,
  activeSessionId?: string,
): void {
  const eventSessionId = extractSessionId(payload)
  if (activeSessionId && eventSessionId && eventSessionId !== activeSessionId) {
    return
  }

  switch (payload.type) {
    case "session.status": {
      const { sessionID, status } = payload.properties as { sessionID: string; status: SessionStatus }
      store.session_status[sessionID] = status
      break
    }

    case "message.updated": {
      const info = payload.properties.info as Message
      const sessionId = info.sessionID
      const messages = store.message[sessionId]
      if (!messages) {
        store.message[sessionId] = [info]
        break
      }
      const optimisticIdx = messages.findIndex(
        (m: Message) => m.id.startsWith("optimistic-") && m.role === info.role && m.sessionID === info.sessionID,
      )
      if (optimisticIdx >= 0) {
        messages.splice(optimisticIdx, 1, info)
      } else {
        const idx = messages.findIndex((m: Message) => m.id === info.id)
        if (idx >= 0) {
          messages[idx] = info
        } else {
          messages.push(info)
        }
      }
      break
    }

    case "message.part.updated": {
      const part = payload.properties.part as Part
      writePartToStore(store, part.messageID, part)
      logSessionSyncPartUpdated(part)
      if (part.type === "tool") {
        const tool = (part as { tool?: string }).tool
        if (tool === "write" || tool === "write_begin" || tool === "write_content") {
          bumpWorkspaceFileTick(store, part.sessionID)
        }
      }
      break
    }

    case "workspace.file.updated": {
      const sessionID = payload.properties.sessionID as string | undefined
      if (sessionID) bumpWorkspaceFileTick(store, sessionID)
      break
    }

    case "message.parts.cleanup": {
      const { messageId, removeTypes } = payload.properties as {
        messageId: string
        removeTypes: string[]
      }
      const parts = store.part[messageId]
      if (parts) {
        store.part[messageId] = parts.filter((p: Part) => !removeTypes.includes(p.type))
      }
      break
    }

    case "interact.asked": {
      const req = payload.properties as {
        requestID: string
        sessionID: string
        type: "question" | "surface"
        surfaceId?: string
        payload: Record<string, unknown>
        toolContext?: { messageID: string; callID: string }
      }
      const sessionID = req.sessionID

      if (req.type === "question") {
        const questions = (req.payload.questions ?? []) as QuestionRequestLite["questions"]
        const questionReq: QuestionRequestLite = {
          id: req.requestID,
          sessionID,
          questions,
          tool: req.toolContext,
        }
        if (!store.question) store.question = {}
        const bucket = store.question[sessionID]
        if (!bucket) {
          store.question[sessionID] = [questionReq]
          break
        }
        const idx = bucket.findIndex((q) => q.id === req.requestID)
        if (idx >= 0) {
          bucket[idx] = questionReq
        } else {
          bucket.push(questionReq)
        }
      } else {
        // surface
        const surfaceReq: SurfaceRequest = {
          id: req.requestID,
          sessionID,
          surfaceId: req.surfaceId ?? (req.payload.surfaceId as string) ?? "",
          tool: req.toolContext,
          payload: req.payload,
        }
        if (!store.surface) store.surface = {}
        const bucket = store.surface[sessionID]
        if (!bucket) {
          store.surface[sessionID] = [surfaceReq]
          publishA2uiSurfaceStore(store.surface)
          break
        }
        const idx = bucket.findIndex((s) => s.id === req.requestID)
        if (idx >= 0) {
          bucket[idx] = surfaceReq
        } else {
          bucket.push(surfaceReq)
        }
        publishA2uiSurfaceStore(store.surface)
      }
      break
    }

    case "interact.replied":
    case "interact.rejected":
    case "interact.timed_out": {
      const { sessionID, requestID, type } = payload.properties as {
        sessionID: string
        requestID: string
        type: "question" | "surface"
      }
      if (type === "question") {
        const questions = store.question?.[sessionID]
        if (questions) {
          const idx = questions.findIndex((q) => q.id === requestID)
          if (idx >= 0) questions.splice(idx, 1)
        }
      } else {
        const surfaces = store.surface?.[sessionID]
        if (surfaces) {
          const idx = surfaces.findIndex((s) => s.id === requestID)
          if (idx >= 0) surfaces.splice(idx, 1)
        }
        publishA2uiSurfaceStore(store.surface)
      }
      break
    }

    case "prompt_error": {
      const { sessionID, error } = payload.properties as { sessionID: string; error?: string; stackTrace?: string }
      // 会话重置为 idle；具体错误通过 prompt_error 事件透传给调用方处理
      store.session_status[sessionID] = { type: "idle" }
      break
    }

    case "prompt.complete": {
      const { sessionID } = payload.properties as { sessionID: string }
      store.session_status[sessionID] = { type: "idle" }
      break
    }

    case "todo.updated": {
      // 全量替换：全部 completed 后 15s 整表物理删除时后端推送空列表，Dock 一次性隐藏
      const { sessionID, todos } = payload.properties as { sessionID: string; todos: Todo[] }
      if (!store.todo) store.todo = {}
      store.todo[sessionID] = todos
      setPersistedSessionTodos(sessionID, todos)
      break
    }

    case "session.compact.started": {
      const { sessionID, entryPoint, startedAt } = payload.properties as {
        sessionID: string
        entryPoint?: string
        startedAt?: number
      }
      if (!store.session_compact) store.session_compact = {}
      store.session_compact[sessionID] = {
        ...(store.session_compact[sessionID] ?? {}),
        active: true,
        startedAt,
        entryPoint,
      }
      break
    }

    case "session.compact.created":
    case "session.compact.fatal":
    case "session.compact.finished": {
      const { sessionID, durationMs, entryPoint, layer } = payload.properties as {
        sessionID: string
        durationMs?: number
        entryPoint?: string
        layer?: number
        success?: boolean
      }
      if (!store.session_compact) store.session_compact = {}
      const prev = store.session_compact[sessionID] ?? {}
      store.session_compact[sessionID] = {
        ...prev,
        active: false,
        lastDurationMs: typeof durationMs === "number" ? durationMs : prev.lastDurationMs,
        lastCompletedAt: Date.now(),
        lastEntryPoint: entryPoint ?? prev.lastEntryPoint,
        layer: typeof layer === "number" ? layer : prev.layer,
      }
      break
    }

    default:
      break
  }
}

/** 计算 SSE 事件的合并键（同键事件仅保留最新一条） */
export function coalesceKey(payload: { type: string; properties: any }): string {
  switch (payload.type) {
    case "session.status":
      return `session.status:${payload.properties.sessionID}`
    case "message.part.updated":
      return `message.part.updated:${payload.properties.part?.messageID}:${payload.properties.part?.id}`
    case "message.updated":
      return `message.updated:${payload.properties.info?.sessionID}:${payload.properties.info?.id}`
    case "interact.asked":
      return `interact.asked:${payload.properties.sessionID}:${payload.properties.requestID}`
    case "session.compact.started":
    case "session.compact.finished":
      return `${payload.type}:${payload.properties.sessionID}`
    case "prompt_error":
      return `prompt_error:${payload.properties.sessionID}`
    default:
      return ""
  }
}