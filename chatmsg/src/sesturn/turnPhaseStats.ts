import type { AssistantMessage, Part as PartType, ReasoningPart, TextPart } from "../shared/sdk/client"
import type { SessionCompactPhase } from "../session/SessionDataContext"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import { coerceEpochMs, computePartWallClockSeconds, resolveMessageCompletedMs } from "./turnTimeUtils"
import { isAwaitingModelResponse } from "./turnModelWaitStats"

export type TurnPhaseStats = {
  /** 各 step-start 记录的最小 TTFT（秒） */
  ttftSeconds: number
  reasoningSeconds: number
  toolSeconds: number
  textSeconds: number
  /** 本轮累计压缩耗时（秒，含 PRE/POST） */
  compactSeconds: number
  processSeconds: number
}

type FlatItem = { messageID: string; message: AssistantMessage; part: PartType }

type PhaseStatsOptions = {
  userMessageCreated?: unknown
  useNowIfIncomplete?: boolean
  /** 尚无首包时，用用户发问→此刻作为首帧秒数（仅底部 footer） */
  includeLiveTtftWait?: boolean
  tick?: number
  compactPhase?: SessionCompactPhase | null
  allPartsByMessage?: Record<string, PartType[] | undefined>
}

function durationSecondsFromBounds(
  start?: number,
  end?: number,
  useNowIfIncomplete?: boolean,
): number {
  void useNowIfIncomplete
  if (typeof start !== "number") return 0
  const endMs = typeof end === "number" ? end : useNowIfIncomplete ? Date.now() : undefined
  if (!endMs || endMs <= start) return 0
  return Math.max(1, Math.ceil((endMs - start) / 1000))
}

function resolveTextDurationSeconds(
  part: TextPart,
  options?: { useNowIfIncomplete?: boolean; fallbackEndMs?: number },
): number {
  const start = coerceEpochMs(part.time?.start)
  let end = coerceEpochMs(part.time?.end)
  if (!end && !options?.useNowIfIncomplete && options?.fallbackEndMs) {
    end = options.fallbackEndMs
  }
  return durationSecondsFromBounds(start, end, options?.useNowIfIncomplete)
}

function resolveToolDurationSeconds(
  part: PartType,
  options?: { useNowIfIncomplete?: boolean; fallbackEndMs?: number },
): number {
  if (part.type !== "tool") return 0
  const st = (part as { state?: { time?: { start?: unknown; end?: unknown }; status?: string } }).state
  const start = coerceEpochMs(st?.time?.start)
  let end = coerceEpochMs(st?.time?.end)
  const running = st?.status === "pending" || st?.status === "running"
  if (!end && running && options?.useNowIfIncomplete) {
    end = Date.now()
  } else if (!end && !options?.useNowIfIncomplete && options?.fallbackEndMs) {
    end = options.fallbackEndMs
  }
  return durationSecondsFromBounds(start, end, options?.useNowIfIncomplete)
}

function collectStepStartParts(
  assistantMessages: AssistantMessage[],
  allPartsByMessage?: Record<string, PartType[] | undefined>,
): PartType[] {
  const out: PartType[] = []
  for (const msg of assistantMessages) {
    const parts = allPartsByMessage?.[msg.id] ?? []
    for (const part of parts) {
      if (part.type === "step-start") out.push(part)
    }
  }
  return out
}

function resolveMinTtftSeconds(stepStarts: PartType[]): number {
  let minMs = Number.POSITIVE_INFINITY
  for (const part of stepStarts) {
    const raw = (part as { metadata?: { ttftMs?: unknown } }).metadata?.ttftMs
    const ttftMs =
      typeof raw === "number"
        ? raw
        : typeof raw === "string" && /^\d+$/.test(raw.trim())
          ? Number(raw)
          : NaN
    if (Number.isFinite(ttftMs) && ttftMs >= 0) {
      minMs = Math.min(minMs, ttftMs)
    }
  }
  if (!Number.isFinite(minMs)) return 0
  return Math.max(1, Math.ceil(minMs / 1000))
}

/** step-start 无 ttftMs 时：用户发问 → 首段 reasoning/tool/text 的墙钟等待 */
export function resolveTtftWallClockSeconds(
  items: FlatItem[],
  messages: AssistantMessage[],
  userMessageCreated?: unknown,
): number {
  const userStart = coerceEpochMs(userMessageCreated)
  if (!userStart) return 0

  let firstContentMs = Number.POSITIVE_INFINITY
  for (const { part } of items) {
    let start: number | undefined
    if (part.type === "reasoning") {
      start = coerceEpochMs((part as ReasoningPart).time?.start)
    } else if (part.type === "tool") {
      start = coerceEpochMs(
        (part as { state?: { time?: { start?: unknown } } }).state?.time?.start,
      )
    } else if (part.type === "text" && (part as TextPart).text?.trim()) {
      start = coerceEpochMs((part as TextPart).time?.start)
    }
    if (typeof start === "number") {
      firstContentMs = Math.min(firstContentMs, start)
    }
  }

  for (const msg of messages) {
    const created = coerceEpochMs(msg.time?.created)
    if (typeof created === "number") {
      firstContentMs = Math.min(firstContentMs, created)
    }
  }

  if (!Number.isFinite(firstContentMs) || firstContentMs <= userStart) return 0
  return Math.max(1, Math.ceil((firstContentMs - userStart) / 1000))
}

function resolveTtftSeconds(
  items: FlatItem[],
  messages: AssistantMessage[],
  stepStarts: PartType[],
  options?: PhaseStatsOptions,
): number {
  const fromStep = resolveMinTtftSeconds(stepStarts)
  if (fromStep > 0) return fromStep

  const wallClock = resolveTtftWallClockSeconds(items, messages, options?.userMessageCreated)
  if (wallClock > 0) return wallClock

  if (
    options?.includeLiveTtftWait
    && options?.useNowIfIncomplete
    && !hasStreamingProcessContent(items)
  ) {
    const userStart = coerceEpochMs(options.userMessageCreated)
    if (userStart) {
      return Math.max(1, Math.ceil((Date.now() - userStart) / 1000))
    }
  }

  return 0
}

function resolveActiveCompactSeconds(
  compactPhase: SessionCompactPhase | null | undefined,
  options?: { useNowIfIncomplete?: boolean; tick?: number },
): number {
  void options?.tick
  if (!compactPhase?.active || !compactPhase.startedAt) return 0
  const start = coerceEpochMs(compactPhase.startedAt)
  if (!start) return 0
  return Math.max(1, Math.ceil((Date.now() - start) / 1000))
}

/** 汇总一轮内的分阶段耗时（思考 / 工具 / 文本 / 首帧 / 压缩） */
export function computeTurnPhaseStats(
  items: FlatItem[],
  messages: AssistantMessage[],
  options?: PhaseStatsOptions,
): TurnPhaseStats {
  void options?.tick
  let reasoningSeconds = 0
  let toolSeconds = 0
  let textSeconds = 0

  for (const { part, message } of items) {
    const fallbackEndMs = resolveMessageCompletedMs(message)
    const partOptions = { ...options, fallbackEndMs }
    if (part.type === "reasoning") {
      const r = part as ReasoningPart
      const start = coerceEpochMs(r.time?.start)
      let end = coerceEpochMs(r.time?.end)
      if (!end && options?.useNowIfIncomplete && start) {
        reasoningSeconds += durationSecondsFromBounds(start, Date.now(), true)
      } else {
        if (!end && !options?.useNowIfIncomplete && fallbackEndMs) {
          end = fallbackEndMs
        }
        reasoningSeconds += durationSecondsFromBounds(start, end, options?.useNowIfIncomplete)
      }
    }
    if (part.type === "tool") {
      toolSeconds += resolveToolDurationSeconds(part, partOptions)
    }
    if (part.type === "text") {
      textSeconds += resolveTextDurationSeconds(part as TextPart, partOptions)
    }
  }

  const stepStarts = collectStepStartParts(messages, options?.allPartsByMessage)
  const ttftSeconds = resolveTtftSeconds(items, messages, stepStarts, options)

  let compactSeconds = 0
  const compact = options?.compactPhase
  if (compact?.active) {
    compactSeconds = resolveActiveCompactSeconds(compact, options)
  } else if (compact?.lastDurationMs && compact.lastDurationMs > 0) {
    compactSeconds = Math.max(1, Math.ceil(compact.lastDurationMs / 1000))
  }

  const processSeconds = computePartWallClockSeconds(
    items.map((x) => ({ part: x.part })),
    { useNowIfIncomplete: options?.useNowIfIncomplete },
  )

  return {
    ttftSeconds,
    reasoningSeconds,
    toolSeconds,
    textSeconds,
    compactSeconds,
    processSeconds,
  }
}

export function buildPhaseStatSegments(
  stats: TurnPhaseStats,
  t: (key: UiI18nKey, params?: UiI18nParams) => string,
  options?: { includeCompact?: boolean; includeText?: boolean },
): string[] {
  const segments: string[] = []
  if (stats.compactSeconds > 0 && options?.includeCompact !== false) {
    segments.push(t("ui.sessionTurn.process.compactFor", { seconds: stats.compactSeconds }))
  }
  if (stats.reasoningSeconds > 0) {
    segments.push(t("ui.sessionTurn.reasoning.thoughtFor", { seconds: stats.reasoningSeconds }))
  }
  if (stats.toolSeconds > 0) {
    segments.push(t("ui.sessionTurn.process.toolsFor", { seconds: stats.toolSeconds }))
  }
  if (options?.includeText !== false && stats.textSeconds > 0) {
    segments.push(t("ui.sessionTurn.process.textFor", { seconds: stats.textSeconds }))
  }
  return segments
}

/** 底部 footer 耗时分项：模型等待 + 压缩 + 已思考 + 工具（不含首帧单项、不含输出） */
export const FOOTER_PHASE_SEGMENT_OPTIONS = { includeText: false } as const

/** 是否已有可见的过程内容（首包之后：思考 / 工具 / 正文） */
export function hasStreamingProcessContent(items: FlatItem[]): boolean {
  return items.some(({ part }) => {
    if (part.type === "reasoning") return true
    if (part.type === "tool") return true
    if (part.type === "text") {
      return Boolean((part as TextPart).text?.trim())
    }
    return false
  })
}

type AwaitingFirstFrameOptions = {
  working?: boolean
  userMessageCreated?: unknown
  tick?: number
  allPartsByMessage?: Record<string, PartType[] | undefined>
}

/** @deprecated 使用 isAwaitingModelResponse；保留别名供旧调用方 */
export function isAwaitingFirstFrame(
  items: FlatItem[],
  messages: AssistantMessage[],
  options?: AwaitingFirstFrameOptions & Pick<PhaseStatsOptions, "allPartsByMessage">,
): boolean {
  return isAwaitingModelResponse(items, messages, options)
}

export { isAwaitingModelResponse } from "./turnModelWaitStats"

export function resolveAwaitingFirstFrameSubtitle(
  items: FlatItem[],
  messages: AssistantMessage[],
  t: (key: UiI18nKey, params?: UiI18nParams) => string,
  options?: AwaitingFirstFrameOptions,
): string | undefined {
  if (!options?.working) return undefined
  void options.tick
  if (hasStreamingProcessContent(items)) return undefined
  const started = coerceEpochMs(options.userMessageCreated)
  if (!started) return undefined
  const seconds = Math.max(1, Math.ceil((Date.now() - started) / 1000))
  return t("ui.sessionTurn.process.phase.awaitingTtft", { seconds })
}

export { resolveToolDurationSeconds, resolveTextDurationSeconds }
