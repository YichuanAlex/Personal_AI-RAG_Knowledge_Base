import { resolveFinalTextPartID } from "./turnProcessCollapse"

export type StepPartRef = {
  messageID: string
  part: {
    id: string
    type: string
    reason?: string
    metadata?: { segment?: string; [key: string]: unknown }
    text?: string
  }
}

/** 目标 text 所在 step 的 step-finish.reason；step 未闭合时为 undefined */
export type TextStepFinishReason = "tool-calls" | "end-turn" | undefined

/**
 * 按 store 追加序（非 time 排序）解析 text 所在 step 的闭合原因。
 * step-start / step-finish 常无时间戳，不能用 sortTimelinePartRefs。
 */
export function resolveTextPartStepFinishReason(
  items: StepPartRef[],
  targetPartId: string,
): TextStepFinishReason {
  const target = items.find((x) => x.part.id === targetPartId)
  if (!target || target.part.type !== "text") return undefined

  const msgParts = items.filter((x) => x.messageID === target.messageID)
  const localIdx = msgParts.findIndex((x) => x.part.id === targetPartId)
  if (localIdx < 0) return undefined

  for (let i = localIdx - 1; i >= 0; i--) {
    const t = msgParts[i]?.part.type
    if (t === "step-start") break
    if (t === "step-finish") return undefined
  }

  for (let i = localIdx + 1; i < msgParts.length; i++) {
    const part = msgParts[i]?.part
    if (!part) continue
    if (part.type === "step-start") return undefined
    if (part.type === "step-finish") {
      if (part.reason === "end-turn") return "end-turn"
      if (part.reason === "tool-calls") return "tool-calls"
      return undefined
    }
  }

  return undefined
}

/** 后端显式 metadata.segment（若有则优先于 step 启发式） */
export function resolveTextMetadataSegment(
  items: StepPartRef[],
  targetPartId: string,
): "transition" | "response" | undefined {
  const target = items.find((x) => x.part.id === targetPartId)
  if (!target || target.part.type !== "text") return undefined
  const raw = target.part.metadata?.segment
  if (raw === "transition" || raw === "response") return raw
  return undefined
}

function parseTextSegment(raw: unknown): "transition" | "response" | undefined {
  if (raw === "transition" || raw === "response") return raw
  return undefined
}

/** 目标 text 之前、同 turn 内已封口的 text 的 segment 列表（store 序） */
export function collectPriorTextSegmentsInTurn(
  items: StepPartRef[],
  targetPartId: string,
): Array<"transition" | "response" | undefined> {
  const targetIdx = items.findIndex((x) => x.part.id === targetPartId)
  if (targetIdx < 0) return []

  const segments: Array<"transition" | "response" | undefined> = []
  for (let i = 0; i < targetIdx; i++) {
    const part = items[i]?.part
    if (!part || part.type !== "text" || !part.text?.trim()) continue
    segments.push(parseTextSegment(part.metadata?.segment))
  }
  return segments
}

/** UI 三区路由：思考区 transition / 回复区 final */
export type TextUiSegment = "transition" | "final"

/**
 * 单段 text 的 UI 分区（主路由 metadata.segment，无标记时仅对最后一段 text 走 legacy）。
 */
export function resolvePartTextUiSegment(input: {
  items: StepPartRef[]
  partId: string
  working?: boolean
  hasInProgressProcessSteps?: boolean
  hasProcessStepsAfterTarget?: boolean
  assistantTurnComplete?: boolean
  messageFinish?: string
  /** 时间线上最后一段非空 text（旧数据 legacy 推断用） */
  legacyFinalTextPartID?: string
}): TextUiSegment {
  const target = input.items.find((x) => x.part.id === input.partId)
  if (!target || target.part.type !== "text") return "transition"

  const metadataSegment = resolveTextMetadataSegment(input.items, input.partId)

  if (metadataSegment === "transition") return "transition"
  if (metadataSegment === "response") {
    if (input.messageFinish === "aborted") return "transition"
    // 仅当该 text 之后仍有 tool/reasoning 时留在过程区；勿因其它进行中工具把正文拽回过程区闪烁
    if (input.hasProcessStepsAfterTarget) return "transition"
    return "final"
  }

  if (input.partId !== input.legacyFinalTextPartID) return "transition"

  if (input.messageFinish === "aborted") return "transition"

  const legacyFinal = resolveFinalTextPartID({
    finalTextPartID: input.partId,
    working: input.working,
    hasInProgressProcessSteps: input.hasInProgressProcessSteps,
    hasProcessStepsAfterTarget: input.hasProcessStepsAfterTarget,
    assistantTurnComplete: input.assistantTurnComplete,
    messageFinish: input.messageFinish,
    stepFinishReason: resolveTextPartStepFinishReason(input.items, input.partId),
    metadataSegment: undefined,
  })
  return legacyFinal ? "final" : "transition"
}

/** 从可见 text 倒序找第一段应进回复区的 part */
export function findResponseTextPartId(input: {
  items: StepPartRef[]
  visibleTextPartIds: string[]
  working?: boolean
  hasInProgressProcessSteps?: boolean
  hasProcessStepsAfterTarget?: (partId: string) => boolean
  assistantTurnComplete?: boolean
  messageFinish?: string
  legacyFinalTextPartID?: string
}): string | undefined {
  for (let i = input.visibleTextPartIds.length - 1; i >= 0; i--) {
    const partId = input.visibleTextPartIds[i]
    if (!partId) continue
    if (
      resolvePartTextUiSegment({
        items: input.items,
        partId,
        working: input.working,
        hasInProgressProcessSteps: input.hasInProgressProcessSteps,
        hasProcessStepsAfterTarget: input.hasProcessStepsAfterTarget?.(partId),
        assistantTurnComplete: input.assistantTurnComplete,
        messageFinish: input.messageFinish,
        legacyFinalTextPartID: input.legacyFinalTextPartID,
      }) === "final"
    ) {
      return partId
    }
  }
  return undefined
}

