import type { AssistantMessage, Part as PartType, ReasoningPart, TextPart } from "../shared/sdk/client"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import { coerceEpochMs } from "./turnTimeUtils"
import { isToolPartInProgress } from "./turnProcessCollapse"
import { isActiveReasoningPart } from "./turnProcessReasoning"

export const MODEL_WAIT_FOOTER_VISIBLE_LIMIT = 8

type FlatItem = { messageID: string; message: AssistantMessage; part: PartType }

type StepPartRef = { messageID: string; part: PartType }

export type ModelWaitStats = {
  waitsSeconds: number[]
  totalSeconds: number
}

type ModelWaitOptions = {
  userMessageCreated?: unknown
  useNowIfIncomplete?: boolean
  now?: number
  tick?: number
  allPartsByMessage?: Record<string, PartType[] | undefined>
  /** 最终回复已路由到回复区（精简视口 deliverable） */
  hasFinalResponse?: boolean
}

/** store 追加序收集本轮所有 step-start（每次 LLM 调用一条） */
export function collectOrderedStepStarts(
  messages: AssistantMessage[],
  allPartsByMessage?: Record<string, PartType[] | undefined>,
): PartType[] {
  const out: PartType[] = []
  for (const msg of messages) {
    for (const part of allPartsByMessage?.[msg.id] ?? []) {
      if (part?.type === "step-start") out.push(part)
    }
  }
  return out
}

function collectStepPartRefs(
  messages: AssistantMessage[],
  allPartsByMessage?: Record<string, PartType[] | undefined>,
): StepPartRef[] {
  const out: StepPartRef[] = []
  for (const msg of messages) {
    for (const part of allPartsByMessage?.[msg.id] ?? []) {
      if (part) out.push({ messageID: msg.id, part })
    }
  }
  return out
}

function readTtftMs(part: PartType): number | undefined {
  const raw = (part as { metadata?: { ttftMs?: unknown } }).metadata?.ttftMs
  const ttftMs =
    typeof raw === "number"
      ? raw
      : typeof raw === "string" && /^\d+$/.test(raw.trim())
        ? Number(raw)
        : NaN
  if (!Number.isFinite(ttftMs) || ttftMs < 0) return undefined
  return ttftMs
}

function resolveStepStartTimeMs(part: PartType): number | undefined {
  return coerceEpochMs((part as { time?: { start?: unknown } }).time?.start)
}

function firstContentStartMsAfterStepStart(
  refs: StepPartRef[],
  stepStartId: string,
  nextStepStartId?: string,
): number | undefined {
  const startIdx = refs.findIndex((x) => x.part.id === stepStartId)
  if (startIdx < 0) return undefined

  let firstMs = Number.POSITIVE_INFINITY
  for (let i = startIdx + 1; i < refs.length; i++) {
    const { part } = refs[i]
    if (nextStepStartId && part.id === nextStepStartId) break
    if (part.type === "step-start") break

    let contentStart: number | undefined
    if (part.type === "reasoning") {
      contentStart = coerceEpochMs((part as ReasoningPart).time?.start)
    } else if (part.type === "tool") {
      contentStart = coerceEpochMs(
        (part as { state?: { time?: { start?: unknown } } }).state?.time?.start,
      )
    } else if (part.type === "text" && (part as TextPart).text?.trim()) {
      contentStart = coerceEpochMs((part as TextPart).time?.start)
    }
    if (typeof contentStart === "number") {
      firstMs = Math.min(firstMs, contentStart)
    }
  }

  if (!Number.isFinite(firstMs)) return undefined
  return firstMs
}

function resolveCompletedWaitSeconds(
  stepStart: PartType,
  stepIndex: number,
  allStepStarts: PartType[],
  refs: StepPartRef[],
  userMessageCreated?: unknown,
): number {
  const ttftMs = readTtftMs(stepStart)
  if (ttftMs != null) {
    return Math.max(1, Math.ceil(ttftMs / 1000))
  }

  const stepStartMs = resolveStepStartTimeMs(stepStart)
  const nextStepStartId = allStepStarts[stepIndex + 1]?.id
  const firstContentMs = firstContentStartMsAfterStepStart(refs, stepStart.id, nextStepStartId)

  if (typeof stepStartMs === "number" && typeof firstContentMs === "number" && firstContentMs > stepStartMs) {
    return Math.max(1, Math.ceil((firstContentMs - stepStartMs) / 1000))
  }

  if (stepIndex === 0) {
    const userStart = coerceEpochMs(userMessageCreated)
    if (userStart && typeof firstContentMs === "number" && firstContentMs > userStart) {
      return Math.max(1, Math.ceil((firstContentMs - userStart) / 1000))
    }
  }

  return 0
}

/** 首轮模型等待：从用户发问计到首包（含 step-start 前准备），避免锚点切换回跳 */
function resolveFirstModelWaitSeconds(
  stepStart: PartType,
  allStepStarts: PartType[],
  refs: StepPartRef[],
  userMessageCreated: unknown,
  options?: { live?: boolean; now?: number },
): number {
  const userStart = coerceEpochMs(userMessageCreated)
  if (!userStart) return 0
  const nextStepStartId = allStepStarts[1]?.id
  const firstContentMs = firstContentStartMsAfterStepStart(refs, stepStart.id, nextStepStartId)
  const now = options?.now ?? Date.now()
  const endMs = firstContentMs ?? (options?.live ? now : undefined)
  if (typeof endMs !== "number" || endMs <= userStart) {
    if (options?.live) {
      return Math.max(1, Math.ceil((now - userStart) / 1000))
    }
    return 0
  }
  return Math.max(1, Math.ceil((endMs - userStart) / 1000))
}

function isTextPartStreaming(part: PartType, working: boolean): boolean {
  if (!working || part.type !== "text") return false
  const tp = part as TextPart
  if (!tp.text?.trim()) return false
  return !coerceEpochMs(tp.time?.end)
}

function isToolPartCompleted(part: PartType): boolean {
  if (part.type !== "tool") return false
  const status = (part as { state?: { status?: string } }).state?.status
  return status === "completed" || status === "error"
}

function collectTurnFlatItems(
  messages: AssistantMessage[],
  allPartsByMessage?: Record<string, PartType[] | undefined>,
): FlatItem[] {
  const out: FlatItem[] = []
  for (const msg of messages) {
    for (const part of allPartsByMessage?.[msg.id] ?? []) {
      if (part) out.push({ messageID: msg.id, message: msg, part })
    }
  }
  return out
}

/** 最终回复是否已开始（含已路由到 deliverable 的 response 段） */
export function hasTurnFinalResponseStarted(
  messages: AssistantMessage[],
  options?: Pick<ModelWaitOptions, "allPartsByMessage" | "hasFinalResponse">,
): boolean {
  if (options?.hasFinalResponse === true) return true
  for (const msg of messages) {
    for (const part of options?.allPartsByMessage?.[msg.id] ?? []) {
      if (part?.type !== "text") continue
      const tp = part as TextPart & { metadata?: { segment?: string } }
      if (!tp.text?.trim()) continue
      if (tp.metadata?.segment === "response") return true
    }
  }
  return false
}

/** 工具已结束、下一轮 step-start 尚未到达 */
function isBetweenModelRounds(refs: StepPartRef[]): boolean {
  const lastPart = refs[refs.length - 1]?.part
  if (!lastPart) return false
  if (isToolPartCompleted(lastPart)) return true
  if (lastPart.type === "step-finish" && (lastPart as { reason?: string }).reason === "tool-calls") {
    return true
  }
  return false
}

/** 当前 step-start 已有 ttft，但尚无实质输出（含空 reasoning 壳） */
function isOpenStepAwaitingContent(refs: StepPartRef[], stepStarts: PartType[]): boolean {
  const lastStep = stepStarts[stepStarts.length - 1]
  const lastStepIdx = refs.findIndex((r) => r.part.id === lastStep.id)
  if (lastStepIdx < 0) return true

  for (let i = lastStepIdx + 1; i < refs.length; i++) {
    const p = refs[i].part
    if (p.type === "step-start") break
    if (p.type === "tool") return false
    if (p.type === "reasoning" && (p as ReasoningPart).text?.trim()) return false
    if (p.type === "text" && (p as TextPart).text?.trim()) return false
    if (p.type === "step-finish") return false
  }
  return true
}

function mergeTurnFlatItems(segmentItems: FlatItem[], turnItems: FlatItem[]): FlatItem[] {
  const byId = new Map<string, FlatItem>()
  for (const item of turnItems) byId.set(item.part.id, item)
  for (const item of segmentItems) byId.set(item.part.id, item)
  return [...byId.values()]
}

export function hasActiveModelOutput(items: FlatItem[], working: boolean): boolean {
  if (!working) return false
  const timeline = items.map((x) => ({ part: x.part }))
  for (const { part } of items) {
    if (part.type === "tool" && isToolPartInProgress(part)) return true
    if (isActiveReasoningPart(part, timeline, working)) return true
    if (isTextPartStreaming(part, working)) return true
  }
  return false
}

/** 各次 LLM 等待秒数（含进行中最后一次的 live 计时） */
export function computeModelWaitStats(
  messages: AssistantMessage[],
  options?: ModelWaitOptions,
): ModelWaitStats {
  void options?.tick
  const now = options?.now ?? Date.now()
  const stepStarts = collectOrderedStepStarts(messages, options?.allPartsByMessage)
  const refs = collectStepPartRefs(messages, options?.allPartsByMessage)

  if (stepStarts.length === 0) {
    if (options?.useNowIfIncomplete) {
      const userStart = coerceEpochMs(options.userMessageCreated)
      if (userStart) {
        const seconds = Math.max(1, Math.ceil((now - userStart) / 1000))
        return { waitsSeconds: [seconds], totalSeconds: seconds }
      }
    }
    return { waitsSeconds: [], totalSeconds: 0 }
  }

  const waitsSeconds: number[] = []
  for (let i = 0; i < stepStarts.length; i++) {
    const stepStart = stepStarts[i]
    const ttftMs = readTtftMs(stepStart)
    const isLast = i === stepStarts.length - 1
    const live = ttftMs == null && isLast && options?.useNowIfIncomplete === true

    if (i === 0) {
      const seconds = resolveFirstModelWaitSeconds(
        stepStart,
        stepStarts,
        refs,
        options?.userMessageCreated,
        { live, now },
      )
      if (seconds > 0) {
        waitsSeconds.push(seconds)
        continue
      }
    }

    if (live) {
      const started = resolveStepStartTimeMs(stepStart) ?? coerceEpochMs(options?.userMessageCreated)
      if (started) {
        waitsSeconds.push(Math.max(1, Math.ceil((now - started) / 1000)))
        continue
      }
    }

    const seconds = resolveCompletedWaitSeconds(stepStart, i, stepStarts, refs, options?.userMessageCreated)
    if (seconds > 0) waitsSeconds.push(seconds)
  }

  const totalSeconds = waitsSeconds.reduce((sum, n) => sum + n, 0)
  return { waitsSeconds, totalSeconds }
}

/** 是否正在等待当前这一次 LLM 首包（含工具轮次之间的空档） */
export function isAwaitingModelResponse(
  items: FlatItem[],
  messages: AssistantMessage[],
  options?: ModelWaitOptions & { working?: boolean },
): boolean {
  if (!options?.working) return false
  void options.tick

  if (hasTurnFinalResponseStarted(messages, options)) return false

  const turnItems = options.allPartsByMessage
    ? mergeTurnFlatItems(items, collectTurnFlatItems(messages, options.allPartsByMessage))
    : items
  if (hasActiveModelOutput(turnItems, true)) return false

  const stepStarts = collectOrderedStepStarts(messages, options.allPartsByMessage)
  if (stepStarts.length === 0) {
    return Boolean(coerceEpochMs(options.userMessageCreated))
  }

  const last = stepStarts[stepStarts.length - 1]
  if (readTtftMs(last) === undefined) return true

  const refs = collectStepPartRefs(messages, options.allPartsByMessage)
  if (isBetweenModelRounds(refs)) return true
  if (isOpenStepAwaitingContent(refs, stepStarts)) return true

  return false
}

export function formatModelWaitFooterLine(
  stats: ModelWaitStats,
  t: (key: UiI18nKey, params?: UiI18nParams) => string,
): string | undefined {
  const { waitsSeconds, totalSeconds } = stats
  if (waitsSeconds.length === 0 || totalSeconds <= 0) return undefined

  const limit = MODEL_WAIT_FOOTER_VISIBLE_LIMIT
  const count = waitsSeconds.length
  const truncated = count > limit
  const visible = waitsSeconds.slice(0, limit)
  const items = `${visible.map((seconds) => `${seconds}s`).join("·")}${truncated ? " …" : ""}`
  const suffix = truncated ? `（${count}次）` : ""

  return t("ui.sessionTurn.process.modelWait", {
    items,
    totalSeconds,
    suffix,
  })
}
