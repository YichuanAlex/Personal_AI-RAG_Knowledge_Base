import type { Part as PartType } from "../shared/sdk/client"

type TimelinePartRef = { part: PartType }

const CONTENT_TYPES = new Set(["text", "tool", "reasoning"])

function partStateTime(part: PartType): { start?: number; end?: number } | undefined {
  if (part.type !== "tool") return undefined
  const state = part.state as { time?: { start?: number; end?: number } } | undefined
  return state?.time
}

export function partTimelineSortKey(part: PartType): number {
  const t = (part as { time?: { start?: number; end?: number } }).time
  if (typeof t?.start === "number") return t.start
  if (typeof t?.end === "number") return t.end
  /** tool 时间多在 state.time，仅用 part.time 会把 tool 排到 text 后面 */
  const st = partStateTime(part)
  if (typeof st?.start === "number") return st.start
  if (typeof st?.end === "number") return st.end
  return Number.MAX_SAFE_INTEGER
}

function partHasTimelineTimestamp(part: PartType): boolean {
  return partTimelineSortKey(part) !== Number.MAX_SAFE_INTEGER
}

/**
 * 按 time.start/end 排序。
 * 若任一侧缺少时间戳，则按 store 追加序排列，避免流式 reasoning（无 time）被排到已带 state.time 的工具之后。
 */
export function sortTimelinePartRefs<T extends TimelinePartRef>(items: T[]): T[] {
  return items
    .map((item, index) => ({
      item,
      index,
      key: partTimelineSortKey(item.part),
      hasTime: partHasTimelineTimestamp(item.part),
    }))
    .sort((a, b) => {
      if (a.hasTime && b.hasTime) {
        if (a.key !== b.key) return a.key - b.key
        return a.index - b.index
      }
      return a.index - b.index
    })
    .map((x) => x.item)
}

export function isContentTimelinePart(part: PartType): boolean {
  return CONTENT_TYPES.has(part.type)
}

export function isLastContentPartInTimeline(
  items: TimelinePartRef[],
  partId: string,
): boolean {
  const sorted = sortTimelinePartRefs(items)
  const content = sorted.filter((x) => isContentTimelinePart(x.part))
  return content.at(-1)?.part.id === partId
}
