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
 * 单段 text 的 UI 分区：仅显式 `metadata.segment: "transition"` 留在过程区，其余进回复区。
 */
export function resolvePartTextUiSegment(input: {
  items: StepPartRef[]
  partId: string
  working?: boolean
  hasInProgressProcessSteps?: boolean
  hasProcessStepsAfterTarget?: boolean
  assistantTurnComplete?: boolean
  messageFinish?: string
  /** 时间线上最后一段非空 text（findResponseTextPartId / legacy 兼容用） */
  legacyFinalTextPartID?: string
}): TextUiSegment {
  const target = input.items.find((x) => x.part.id === input.partId)
  if (!target || target.part.type !== "text") return "transition"

  const metadataSegment = resolveTextMetadataSegment(input.items, input.partId)

  if (target.part.metadata?.afterSurfaceInteract === true) return "final"

  if (metadataSegment === "transition") return "transition"

  if (input.messageFinish === "aborted") return "transition"
  // 该 text 之后仍有 tool/reasoning 时暂留过程区，避免正文与后续步骤交错
  if (input.hasProcessStepsAfterTarget) return "transition"

  // 流式整轮未结束前，无 segment 的中间语先留过程区，避免先在回复区露出再被收进折叠过程条
  if (input.working && metadataSegment !== "response") return "transition"

  return "final"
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

