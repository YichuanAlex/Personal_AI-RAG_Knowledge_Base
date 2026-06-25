import type { ReasoningDisplay } from "../session/types"
import type { TimelineGroupDisplayEntry, TimelineGroupEntry } from "./TimelineGroupEntriesView"

export type { ReasoningDisplay }

/**
 * 过程视口展示项按时间线组序合并：已结束 reasoning 走 archived 路径，但仍应排在后续 tool 之前。
 */
export function mergeProcessDisplayEntriesByGroupOrder(
  groups: TimelineGroupEntry[],
  routed: (TimelineGroupDisplayEntry & { key: string })[],
  archived: (TimelineGroupDisplayEntry & { key: string })[],
): (TimelineGroupDisplayEntry & { key: string })[] {
  const byKey = new Map<string, TimelineGroupDisplayEntry & { key: string }>()
  for (const e of [...routed, ...archived]) {
    byKey.set(e.key, e)
  }
  const merged: (TimelineGroupDisplayEntry & { key: string })[] = []
  const emitted = new Set<string>()
  for (const g of groups) {
    const entry = byKey.get(g.key)
    if (!entry || emitted.has(entry.key)) continue
    merged.push(entry)
    emitted.add(entry.key)
  }
  for (const e of [...routed, ...archived]) {
    if (!emitted.has(e.key)) {
      merged.push(e)
      emitted.add(e.key)
    }
  }
  return merged
}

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
