type TimelinePartLike = {
  id: string
  type: string
  time?: { start?: number; end?: number }
  state?: { time?: { start?: number; end?: number } }
}

type TimelinePartRef = { part: TimelinePartLike }

const CONTENT_TYPES = new Set(["text", "tool", "reasoning"])

export function partTimelineSortKey(part: TimelinePartLike): number {
  const t = part.time
  if (typeof t?.start === "number") return t.start
  if (typeof t?.end === "number") return t.end
  /** tool 时间多在 state.time，仅用 part.time 会把 tool 排到 text 后面 */
  const st = part.state?.time
  if (typeof st?.start === "number") return st.start
  if (typeof st?.end === "number") return st.end
  return Number.MAX_SAFE_INTEGER
}

function partHasTimelineTimestamp(part: TimelinePartLike): boolean {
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

/** 目标 text 是否为时间线上最后一个 text/tool/reasoning（流式中后续 part 未到达时短暂为 true） */
export function isLastContentPartInTimeline(items: TimelinePartRef[], targetPartId: string): boolean {
  const ordered = sortTimelinePartRefs(items)
  const content = ordered.filter((x) => CONTENT_TYPES.has(x.part.type))
  return content.at(-1)?.part.id === targetPartId
}
