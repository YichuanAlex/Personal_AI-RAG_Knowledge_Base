import type { AssistantMessage, Part as PartType, ReasoningPart, TextPart } from "../shared/sdk/client"

type TimelineItem = { part: PartType }

/** reasoning part 是否无可见正文（压缩后空壳或流式尚未出字） */
export function isEmptyReasoningPart(part: PartType): boolean {
  if (part.type !== "reasoning") return false
  return !(part as ReasoningPart).text?.trim()
}

/**
 * 是否算作 reasoning 的「过程内后续」过渡语（仅过程区 transition，不含回复区正文）。
 */
export function textPartFollowsReasoningInProcess(part: PartType): boolean {
  if (part.type !== "text") return false
  const tp = part as TextPart & { metadata?: { segment?: string } }
  if (!tp.text?.trim()) return false
  if (tp.metadata?.segment === "response") return false
  return true
}

/**
 * reasoning 之后的 text 是否应视为「推理已让位给后续输出」。
 * - transition：仅 turn 结束后算后续；流式中仍视为推理中（tool 下一帧才到）。
 * - response / 无 segment：已进回复区的正文，流式中也算后续，避免过程区标题仍显示「推理中」。
 */
export function textEndsActiveReasoning(part: PartType, working: boolean): boolean {
  if (part.type !== "text") return false
  const tp = part as TextPart & { metadata?: { segment?: string } }
  if (!tp.text?.trim()) return false
  if (tp.metadata?.segment === "transition") return !working
  return true
}

/**
 * reasoning 之后是否已有过程区后续内容。
 */
export function reasoningHasContentAfter(
  items: TimelineItem[],
  partId: string,
  options?: { working?: boolean },
): boolean {
  const idx = items.findIndex((x) => x.part.id === partId)
  if (idx < 0) return false
  const working = options?.working ?? false
  return items.slice(idx + 1).some((later) => {
    if (later.part.type === "tool") return true
    return textEndsActiveReasoning(later.part, working)
  })
}
/** 是否仍在流式思考中（未结束、无后续内容、且已有可见正文） */
export function isActiveReasoningPart(
  part: PartType,
  items: TimelineItem[],
  working: boolean,
): boolean {
  if (part.type !== "reasoning") return false
  if (isEmptyReasoningPart(part)) return false
  const rp = part as ReasoningPart
  if (rp.time?.end) return false
  if (!working) return false
  if (reasoningHasContentAfter(items, part.id, { working: true })) return false
  return true
}

/** 推理 part 是否仍在进行中（含尚无正文的空壳；用于过程标题「推理中」） */
export function isOpenReasoningPart(
  part: PartType,
  items: TimelineItem[],
  working: boolean,
): boolean {
  if (part.type !== "reasoning") return false
  const rp = part as ReasoningPart
  if (rp.time?.end) return false
  if (!working) return false
  if (reasoningHasContentAfter(items, part.id, { working: true })) return false
  return true
}

/** reasoning 时长（秒）：优先 part.time，否则用 assistant 消息 created→completed 估算（与过程区摘要一致） */
export function resolveReasoningDurationSeconds(
  part: ReasoningPart,
  message?: AssistantMessage,
): number {
  if (part.time?.start) {
    const end = part.time.end ?? Date.now()
    const ms = Math.max(0, end - part.time.start)
    return Math.max(1, Math.ceil(ms / 1000))
  }
  const created = message?.time?.created
  const completed = message?.time?.completed
  if (typeof created === "number" && typeof completed === "number" && completed > created) {
    return Math.max(1, Math.ceil((completed - created) / 1000))
  }
  return 0
}

/** 压缩后 reasoning 无正文时，是否仍应展示「已思考 N 秒」折叠行 */
export function hasReasoningDurationHint(
  part: ReasoningPart,
  message?: AssistantMessage,
): boolean {
  return resolveReasoningDurationSeconds(part, message) > 0
}

/**
 * 过程视口 compact 模式下是否会渲染 ReasoningCardView。
 * 与 ReasoningCardView.hasRenderableReasoning 保持一致，避免 entry 仍在但卡片不渲染导致空白 body。
 */
export function isReasoningVisibleInProcessViewport(
  part: PartType,
  contentAfter: boolean | undefined,
  working: boolean,
): boolean {
  if (part.type !== "reasoning") return false
  if (isEmptyReasoningPart(part)) return false
  const rp = part as ReasoningPart
  const finished = !!rp.time?.end || !working || Boolean(contentAfter)
  if (finished) return false
  return true
}

/** 过程区 compact：过程面板展开且已结束时，是否渲染卡片（含无正文的压缩空壳） */
export function shouldRenderCompactProcessReasoningCard(input: {
  compact: boolean
  finished: boolean
  processPanelExpanded: boolean
  hasText: boolean
  hasDurationHint: boolean
}): boolean {
  if (!input.compact) return true
  if (!input.finished) return input.hasText
  if (!input.processPanelExpanded) return false
  return input.hasText || input.hasDurationHint
}

/** 过程区 compact：仅用户点开卡片后才展示 Markdown（不因过程面板展开而自动铺开） */
export function shouldShowCompactProcessReasoningMarkdown(input: {
  compact: boolean
  cardExpanded: boolean
  hasText: boolean
}): boolean {
  if (!input.hasText) return false
  if (!input.compact) return input.cardExpanded
  return input.cardExpanded
}

/** 过程区 compact：流式中隐藏卡片标题（用预览）；结束后过程面板展开时显示可点的「已思考 N 秒」 */
export function shouldHideCompactProcessReasoningHeader(input: {
  compact: boolean
  finished: boolean
  cardExpanded: boolean
  processPanelExpanded: boolean
}): boolean {
  if (!input.compact || input.cardExpanded) return false
  if (!input.finished) return true
  return !input.processPanelExpanded
}
