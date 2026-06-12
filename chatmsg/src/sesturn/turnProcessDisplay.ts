import type { ReasoningDisplay } from "../session/types"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"

export type { ReasoningDisplay }

/**
 * inline 模式时间线组：保留最终正文与过程步骤，仅剔除待交互项。
 */
export function resolveInlineTimelineGroups(
  groups: TimelineGroupEntry[],
  isPendingAction: (group: TimelineGroupEntry) => boolean,
): TimelineGroupEntry[] {
  return groups.filter((g) => !isPendingAction(g))
}

/** inline 平铺模式可见性：隐藏空过渡语等（不做 Activity Band 合并） */
export function isInlineTimelineGroupVisible(group: TimelineGroupEntry): boolean {
  if (group.kind === "part" && group.part.type === "text" && group.textSegment === "transition") {
    const text = (group.part as { text?: string }).text ?? ""
    if (!text.trim()) return false
  }
  return true
}
