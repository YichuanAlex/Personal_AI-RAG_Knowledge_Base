import type { Part as PartType, ReasoningPart, TextPart } from "../shared/sdk/client"

type TimelineItem = { part: PartType }

/**
 * 是否算作 reasoning 的「过程内后续」。
 * 回复区乐观正文（segment=response）尚未确认，不计入，避免「思考中 / 已思考」与视口标题闪动。
 */
export function textPartFollowsReasoningInProcess(part: PartType): boolean {
  if (part.type !== "text") return false
  const tp = part as TextPart & { metadata?: { segment?: string } }
  if (!tp.text?.trim()) return false
  if (tp.metadata?.segment === "response") return false
  return true
}

/**
 * reasoning 之后是否已有过程区后续内容。
 * 流式进行中（working）：仅 tool 算后续——过渡语会先落库、tool 下一帧才到，避免「思考中」空窗。
 * 已结束：过渡语与 tool 均算后续。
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
    if (working) return false
    return textPartFollowsReasoningInProcess(later.part)
  })
}

/** 是否仍在流式思考中（未结束、无后续内容） */
export function isActiveReasoningPart(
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
