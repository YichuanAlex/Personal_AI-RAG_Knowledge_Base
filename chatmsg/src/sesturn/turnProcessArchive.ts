import type { AssistantMessage, Part as PartType, ToolPart } from "../shared/sdk/client"
import { HIDDEN_TOOLS } from "./PartUtils"

export type TimelineFlatItem = {
  messageID: string
  message: AssistantMessage
  part: PartType
}

/** 已路由到常显区 / 交互区的工具，勿再 merge 回过程视口（避免与 deliverables 重复） */
const NON_DURABLE_TIMELINE_TOOLS = new Set([
  "await_surface",
  "display_surface",
  "ask_question",
  "question",
  "todo_add",
])

/** 过程视口应持久保留的 part（含压缩后 reasoning 空壳） */
export function isDurableProcessPart(part: PartType | undefined): boolean {
  if (!part) return false
  if (part.type === "reasoning") return true
  if (part.type === "tool") {
    const tool = (part as ToolPart).tool
    if (HIDDEN_TOOLS.has(tool)) return false
    if (NON_DURABLE_TIMELINE_TOOLS.has(tool)) return false
    return true
  }
  return false
}

/**
 * 路由后的 processFlatItems + 本段内未路由但仍应保留摘要的 durable part（如压缩后的 reasoning）。
 *
 * `segmentPartIds` 限定 merge 范围，避免把后续 process 段的 reasoning 误并入前段，
 * 或让尾部 awaiting 空段带上整轮 part 从而多出一个「推理过程」折叠条。
 */
export function mergeProcessViewportFlatItems(
  routed: TimelineFlatItem[],
  all: TimelineFlatItem[],
  segmentPartIds?: ReadonlySet<string>,
): TimelineFlatItem[] {
  const seen = new Set(routed.map((x) => x.part.id))
  const merged: TimelineFlatItem[] = [...routed]
  for (const item of all) {
    if (seen.has(item.part.id)) continue
    if (segmentPartIds && !segmentPartIds.has(item.part.id)) continue
    if (!isDurableProcessPart(item.part)) continue
    merged.push(item)
    seen.add(item.part.id)
  }
  return merged
}

export function hasDurableProcessParts(all: TimelineFlatItem[]): boolean {
  return all.some((x) => isDurableProcessPart(x.part))
}
