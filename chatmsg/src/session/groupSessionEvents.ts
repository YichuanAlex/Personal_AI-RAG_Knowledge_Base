/** 群组会商 SSE 事件（group.phase / group.user_queue）轻量订阅。 */

export type GroupSsePayload = {
  type: string
  properties: Record<string, unknown>
}

const listeners = new Set<(payload: GroupSsePayload) => void>()

export function onGroupSessionSse(handler: (payload: GroupSsePayload) => void): () => void {
  listeners.add(handler)
  return () => listeners.delete(handler)
}

export function emitGroupSessionSse(payload: GroupSsePayload): void {
  for (const fn of listeners) fn(payload)
}
