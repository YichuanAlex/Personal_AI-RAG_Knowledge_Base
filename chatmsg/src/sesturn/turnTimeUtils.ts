import type { AssistantMessage, Part as PartType } from "../shared/sdk/client"

/** 统一为毫秒时间戳（兼容秒、字符串、CHAR(19) 日期） */
export function coerceEpochMs(value: unknown): number | undefined {
  if (value == null) return undefined
  if (typeof value === "number" && Number.isFinite(value)) {
    return normalizeEpochMs(value)
  }
  if (typeof value === "string") {
    const trimmed = value.trim()
    if (!trimmed) return undefined
    if (/^\d+$/.test(trimmed)) {
      const n = Number(trimmed)
      if (Number.isFinite(n)) return normalizeEpochMs(n)
    }
    const parsed = Date.parse(trimmed)
    if (Number.isFinite(parsed)) return parsed
  }
  return undefined
}

export function normalizeEpochMs(ts: number): number {
  if (ts <= 0) return ts
  // 10 位秒级 Unix 时间戳（约 2001–2286）→ 毫秒；更小数值视为已是相对毫秒
  if (ts >= 1e9 && ts < 1e12) return ts * 1000
  return ts
}

export function resolveMessageEpochMs(
  message: { time?: { created?: unknown; completed?: unknown }; createdAt?: unknown } | undefined,
): number | undefined {
  if (!message) return undefined
  return (
    coerceEpochMs(message.time?.created)
    ?? coerceEpochMs(message.time?.completed)
    ?? coerceEpochMs(message.createdAt)
  )
}

export function resolveMessageCompletedMs(
  message: { time?: { created?: unknown; completed?: unknown }; completedAt?: unknown } | undefined,
): number | undefined {
  if (!message) return undefined
  return coerceEpochMs(message.time?.completed) ?? coerceEpochMs(message.completedAt)
}

function resolvePartTimeBounds(part: PartType): { start?: number; end?: number } {
  if (part.type === "reasoning") {
    const r = part as { time?: { start?: unknown; end?: unknown } }
    return {
      start: coerceEpochMs(r.time?.start),
      end: coerceEpochMs(r.time?.end),
    }
  }
  if (part.type === "tool") {
    const st = (part as { state?: { time?: { start?: unknown; end?: unknown } } }).state
    return {
      start: coerceEpochMs(st?.time?.start),
      end: coerceEpochMs(st?.time?.end),
    }
  }
  if (part.type === "text") {
    const tp = part as { time?: { start?: unknown; end?: unknown } }
    return {
      start: coerceEpochMs(tp.time?.start),
      end: coerceEpochMs(tp.time?.end),
    }
  }
  return {}
}

/** 从 reasoning/tool part 的 start/end 计算墙钟秒数 */
export function computePartWallClockSeconds(
  items: { part: PartType }[],
  options?: { useNowIfIncomplete?: boolean; now?: number },
): number {
  const nowMs = options?.now ?? Date.now()
  let minStart = Number.POSITIVE_INFINITY
  let maxEnd = 0
  let sawStart = false
  let sawEnd = false
  let anyIncomplete = false

  for (const { part } of items) {
    let { start, end } = resolvePartTimeBounds(part)
    if (part.type === "tool") {
      const st = (part as { state?: { status?: string } }).state
      const running = st?.status === "pending" || st?.status === "running"
      if (running) anyIncomplete = true
      if (!end && running && options?.useNowIfIncomplete) {
        end = nowMs
      }
    }
    if (typeof start === "number") {
      minStart = Math.min(minStart, start)
      sawStart = true
    }
    if (typeof end === "number") {
      maxEnd = Math.max(maxEnd, end)
      sawEnd = true
    }
  }

  if (!sawStart) return 0
  if (!sawEnd && anyIncomplete && options?.useNowIfIncomplete) {
    maxEnd = nowMs
    sawEnd = true
  }
  if (!sawEnd || maxEnd <= minStart) return 0
  return Math.max(1, Math.ceil((maxEnd - minStart) / 1000))
}

/** 整轮墙钟是否已落定（end-turn / aborted 且已有 completed） */
export function isTurnWallClockSettled(assistantMessages: AssistantMessage[]): boolean {
  const last = assistantMessages.at(-1)
  if (!last) return false
  const finish = last.finish
  if (finish !== "end-turn" && finish !== "aborted") return false
  return typeof resolveMessageCompletedMs(last) === "number"
}

/** 墙钟是否仍以 Date.now() 续计（仅当前 turn 且会话在跑；不含等人/断线空等） */
export function isTurnWallClockLive(
  working: boolean,
  settled: boolean,
  awaitingUser: boolean,
): boolean {
  return working && !settled && !awaitingUser
}

export function resolveTurnStartMs(
  userMessageCreated: unknown,
  assistantMessages: AssistantMessage[],
): number | undefined {
  const fromUser = coerceEpochMs(userMessageCreated)
  if (fromUser) return fromUser

  let minAssistantCreated: number | undefined
  for (const msg of assistantMessages) {
    const created = resolveMessageEpochMs(msg)
    if (!created) continue
    minAssistantCreated =
      minAssistantCreated == null ? created : Math.min(minAssistantCreated, created)
  }
  return minAssistantCreated
}

export function resolveTurnEndMs(
  assistantMessages: AssistantMessage[],
  options?: { useNowIfIncomplete?: boolean; now?: number },
): number | undefined {
  const nowMs = options?.now ?? Date.now()
  let maxEnd = 0
  let sawEnd = false

  for (const msg of assistantMessages) {
    const completed = resolveMessageCompletedMs(msg)
    if (completed) {
      maxEnd = Math.max(maxEnd, completed)
      sawEnd = true
      continue
    }
    if (options?.useNowIfIncomplete) {
      maxEnd = Math.max(maxEnd, nowMs)
      sawEnd = true
      continue
    }
    const created = resolveMessageEpochMs(msg)
    if (created) {
      maxEnd = Math.max(maxEnd, created)
      sawEnd = true
    }
  }

  // 多 step 循环：step-finish 会先写 completed（finish=tool-calls），墙钟应继续走到 now
  if (sawEnd && options?.useNowIfIncomplete && !isTurnWallClockSettled(assistantMessages)) {
    maxEnd = Math.max(maxEnd, nowMs)
  }

  if (sawEnd) return maxEnd
  return options?.useNowIfIncomplete ? nowMs : undefined
}
