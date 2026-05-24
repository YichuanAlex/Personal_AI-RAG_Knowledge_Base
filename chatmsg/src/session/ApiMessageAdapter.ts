import type { QuestionRequestLite, SessionDataContextProviderProps, SurfaceRequest } from "./SessionDataContext"
import { publishA2uiSurfaceStore, publishA2uiResolvedSurfaceIds } from "../shared/a2ui/a2uiSurfaceStoreBridge"

type Store = SessionDataContextProviderProps["data"]

/** 将 `GET /session/:id/message` 的 JSON 写入可变的 SessionDataContext store。 */
export function applyApiMessagesToStore(store: Store, sessionId: string, rows: unknown): void {
  if (!Array.isArray(rows)) {
    store.message[sessionId] = [] as Store["message"][string]
    return
  }
  const out: Store["message"][string] = [] as Store["message"][string]
  const resolvedSurfaceIds = new Set<string>()
  for (const row of rows) {
    if (!row || typeof row !== "object") {
      continue
    }
    const { info, parts } = row as { info: Store["message"][string][0]; parts: unknown }
    if (info) {
      out.push(info)
    }
    if (info?.id && Array.isArray(parts)) {
      store.part[info.id] = (parts as Store["part"][string])
        .filter((p: { id?: string }) => !!p?.id)
        .slice()
        .sort((a: { id: string }, b: { id: string }) => (a.id < b.id ? -1 : a.id > b.id ? 1 : 0))

      for (const part of (parts as Record<string, unknown>[])) {
        if (part?.type === "tool" && part.tool === "await_surface" && part.callID) {
          const state = part.state as Record<string, unknown> | undefined
          const input = state?.input as { surfaceId?: string; header?: string } | undefined
          const metadata = state?.metadata as { answers?: unknown; requestID?: string } | undefined
          const isAnswered = metadata?.answers && typeof metadata.answers === "object"
          if (isAnswered) {
            if (typeof input?.surfaceId === "string" && input.surfaceId.trim()) {
              resolvedSurfaceIds.add(input.surfaceId.trim())
            }
            continue
          }
          // 交互待处理：从 state.metadata.requestID 读取真实的 requestID（而非 callID）
          const requestID = typeof metadata?.requestID === "string" ? metadata.requestID : undefined
          if (!requestID) continue
          if (input?.surfaceId) {
            if (!store.surface) store.surface = {}
            if (!store.surface[sessionId]) store.surface[sessionId] = []
            const req: SurfaceRequest = {
              id: requestID,
              sessionID: sessionId,
              surfaceId: input.surfaceId,
              tool: {
                callID: part.callID as string,
                messageID: info.id,
              },
            }
            const exists = store.surface[sessionId].some((s) => s.id === req.id)
            if (!exists) {
              store.surface[sessionId].push(req)
            }
          }
        }
        if (part?.type === "tool" && part.tool === "ask_question" && part.callID) {
          const state = part.state as Record<string, unknown> | undefined
          const input = state?.input as { questions?: unknown } | undefined
          const metadata = state?.metadata as { answers?: unknown; requestID?: string } | undefined
          const isAnswered = Array.isArray(metadata?.answers) && metadata.answers.length > 0
          if (isAnswered) continue
          // 交互待处理：从 state.metadata.requestID 读取真实的 requestID
          const requestID = typeof metadata?.requestID === "string" ? metadata.requestID : undefined
          if (!requestID) continue
          if (input?.questions && Array.isArray(input.questions)) {
            if (!store.question) store.question = {}
            if (!store.question[sessionId]) store.question[sessionId] = []
            const req: QuestionRequestLite = {
              id: requestID,
              sessionID: sessionId,
              questions: input.questions as QuestionRequestLite["questions"],
              tool: {
                callID: part.callID as string,
                messageID: info.id,
              },
            }
            const exists = store.question[sessionId].some((q) => q.id === req.id)
            if (!exists) {
              store.question[sessionId].push(req)
            }
          }
        }
      }
    }
  }
  store.message[sessionId] = out
  publishA2uiSurfaceStore(store.surface)
  publishA2uiResolvedSurfaceIds(resolvedSurfaceIds)
}
