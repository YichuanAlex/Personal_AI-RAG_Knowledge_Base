import type { ToolPart } from "../shared/sdk/client"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import { PartUtils, type ContextToolPart } from "./PartUtils"
import type {
  TimelineDisplayEntry,
  TimelineGroupDisplayEntry,
  TimelineGroupEntry,
} from "./TimelineGroupEntriesView"

export type TurnTranslator = (key: UiI18nKey, params?: UiI18nParams) => string

const FILE_EDIT_TOOLS = new Set(["edit", "write", "write_begin", "write_content", "apply_patch", "patch", "multiedit"])
const STANDALONE_BAND_TOOLS = new Set([
  "bash",
  "skill",
  "webfetch",
  "websearch",
  "task",
  "batch",
  "code_search",
  "db_query",
  "db_status",
  "db_schema",
  "db_help",
  "mcp_call",
])
const MEMORY_TOOLS = new Set(["memory_search", "memory_get", "memory_write", "memory_append"])

const MEMORY_TOOL_I18N: Record<string, UiI18nKey> = {
  memory_search: "ui.tool.memorySearch",
  memory_get: "ui.tool.memoryGet",
  memory_write: "ui.tool.memoryWrite",
  memory_append: "ui.tool.memoryAppend",
}

export type ActivityBandBusyContext = {
  working: boolean
  isGroupBusy: (parts: { part: ContextToolPart }[]) => boolean
  isGroupAllTerminal: (parts: { part: ContextToolPart }[]) => boolean
}

export type ActivityBandSummaryItem = { icon: string; text: string }

export function isActivityBandMember(entry: TimelineGroupEntry): boolean {
  if (entry.kind === "mcp" || entry.kind === "context") return true
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tool = (entry.part as ToolPart).tool
  if (FILE_EDIT_TOOLS.has(tool) || STANDALONE_BAND_TOOLS.has(tool)) return true
  if (MEMORY_TOOLS.has(tool)) return true
  if (PartUtils.isMcpTool(entry.part)) return true
  return false
}

export function isActivityBandStructuralBoundary(entry: TimelineGroupEntry): boolean {
  if (entry.kind !== "part") return false
  if (entry.part.type === "reasoning") return true
  if (entry.part.type === "text" && entry.textSegment === "transition") return true
  return false
}

export function computeReasoningRoundBandRanges(
  groups: TimelineGroupEntry[],
): { groups: TimelineGroupEntry[] }[] {
  const ranges: { groups: TimelineGroupEntry[] }[] = []
  let buf: TimelineGroupEntry[] = []

  const flush = () => {
    if (buf.length === 0) return
    ranges.push({ groups: [...buf] })
    buf = []
  }

  for (const g of groups) {
    if (isActivityBandStructuralBoundary(g)) {
      flush()
      continue
    }
    if (isActivityBandMember(g)) {
      buf.push(g)
      continue
    }
    flush()
  }
  flush()
  return ranges
}

function isFileEditGroupEntry(entry: TimelineGroupEntry): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  return FILE_EDIT_TOOLS.has((entry.part as ToolPart).tool)
}

function editFileName(part: ToolPart): string | undefined {
  const meta = (part.state as { metadata?: { filediff?: { file?: string } } } | undefined)?.metadata
  const file = meta?.filediff?.file
  if (typeof file === "string" && file.length > 0) {
    const name = file.split(/[/\\]/).pop()
    return name || file
  }
  const input = part.state?.input as { path?: string; filePath?: string } | undefined
  const path = input?.path ?? input?.filePath
  if (typeof path === "string" && path.length > 0) return path.split(/[/\\]/).pop() ?? path
  return undefined
}

export function buildActivityBandStatSegments(
  bandGroups: TimelineGroupEntry[],
  t: TurnTranslator,
): string[] {
  return buildActivityBandSummaryItems(bandGroups, t).map((x) => x.text)
}

export function buildActivityBandSummaryItems(
  bandGroups: TimelineGroupEntry[],
  t: TurnTranslator,
): ActivityBandSummaryItem[] {
  const items: ActivityBandSummaryItem[] = []
  const sep = t("ui.sessionTurn.contextGroup.separator")

  for (const g of bandGroups) {
    if (g.kind === "mcp") {
      items.push({
        icon: "mcp",
        text: t("ui.sessionTurn.mcpGroup.calledServer", { server: g.server, count: g.parts.length }),
      })
      continue
    }
    if (g.kind === "context") {
      let read = 0
      let search = 0
      let list = 0
      for (const x of g.parts) {
        const tool = x.part.tool
        if (tool === "read") read++
        else if (tool === "glob" || tool === "grep") search++
        else if (tool === "list") list++
      }
      const segments: string[] = []
      if (read > 0) segments.push(t("ui.sessionTurn.contextGroup.readFiles", { count: read }))
      if (search > 0) segments.push(t("ui.sessionTurn.contextGroup.searches", { count: search }))
      if (list > 0) segments.push(t("ui.sessionTurn.contextGroup.lists", { count: list }))
      if (segments.length === 0) {
        segments.push(t("ui.sessionTurn.contextGroup.collected", { count: g.parts.length }))
      }
      items.push({ icon: "magnifying-glass", text: segments.join(sep) })
      continue
    }
    if (g.kind === "part" && g.part.type === "tool") {
      const tp = g.part as ToolPart
      if (FILE_EDIT_TOOLS.has(tp.tool)) {
        const file = editFileName(tp) ?? "file"
        items.push({
          icon: "code-lines",
          text: t("ui.sessionTurn.activityBand.editFile", { file }),
        })
        continue
      }
      if (tp.tool === "bash") {
        items.push({ icon: "console", text: t("ui.sessionTurn.activityBand.runCommand") })
        continue
      }
      if (tp.tool === "skill") {
        items.push({ icon: "task", text: t("ui.sessionTurn.activityBand.skill") })
        continue
      }
      if (MEMORY_TOOLS.has(tp.tool)) {
        const key = MEMORY_TOOL_I18N[tp.tool]
        items.push({ icon: "mcp", text: key ? t(key) : tp.tool })
        continue
      }
      items.push({ icon: "checklist", text: tp.tool })
    }
  }
  return items
}

export function mergeAdjacentActivityBands(entries: TimelineDisplayEntry[]): TimelineDisplayEntry[] {
  const out: TimelineDisplayEntry[] = []
  for (const e of entries) {
    const prev = out[out.length - 1]
    if (
      e.kind === "activity-band" &&
      prev?.kind === "activity-band" &&
      !prev.sealed
    ) {
      prev.groups.push(...e.groups)
      continue
    }
    out.push(e)
  }
  return out
}

export function mergeStandaloneFileToolsIntoDisplayEntries(
  entries: TimelineDisplayEntry[],
): TimelineDisplayEntry[] {
  const out: TimelineDisplayEntry[] = []
  let i = 0
  while (i < entries.length) {
    const cur = entries[i]
    const next = entries[i + 1]
    if (
      cur.kind === "group" &&
      isFileEditGroupEntry(cur.group) &&
      next?.kind === "activity-band"
    ) {
      out.push({
        kind: "activity-band",
        key: next.key,
        groups: [cur.group, ...next.groups],
      })
      i += 2
      continue
    }
    out.push(cur)
    i++
  }
  return out
}

export function buildTimelineDisplayEntries(
  groups: TimelineGroupEntry[],
  isVisible: (g: TimelineGroupEntry) => boolean,
  isBandMember: (g: TimelineGroupEntry) => boolean = isActivityBandMember,
): TimelineDisplayEntry[] {
  const raw: TimelineDisplayEntry[] = []
  let bandBuf: TimelineGroupEntry[] = []

  const flushBand = (sealed = false) => {
    if (bandBuf.length === 0) return
    raw.push({
      kind: "activity-band",
      key: `band:${bandBuf[0]!.key}`,
      groups: [...bandBuf],
      sealed: sealed || undefined,
    })
    bandBuf = []
  }

  for (const g of groups) {
    if (isActivityBandStructuralBoundary(g)) {
      flushBand(!isVisible(g))
      if (isVisible(g)) raw.push({ kind: "group", group: g })
      continue
    }
    if (isBandMember(g)) {
      bandBuf.push(g)
      continue
    }
    flushBand()
    if (isVisible(g)) raw.push({ kind: "group", group: g })
  }
  flushBand()

  return mergeStandaloneFileToolsIntoDisplayEntries(mergeAdjacentActivityBands(raw))
}

/** 过程区展开态：逐步平铺（不合并 Activity Band），便于罗列读文件 / 工具调用 */
export function buildProcessFlatDisplayEntries(
  groups: TimelineGroupEntry[],
  isVisible: (g: TimelineGroupEntry) => boolean,
): TimelineGroupDisplayEntry[] {
  return groups.filter(isVisible).map((group) => ({ kind: "group", group }))
}


export function isActivityBandBusy(
  bandGroups: TimelineGroupEntry[],
  ctx: ActivityBandBusyContext,
): boolean {
  if (!ctx.working) return false
  for (const g of bandGroups) {
    if (g.kind === "part" && g.part.type === "tool") {
      const st = (g.part as ToolPart).state?.status
      if (st === "pending" || st === "running") return true
    }
    if (g.kind === "mcp" || g.kind === "context") {
      if (ctx.isGroupBusy(g.parts)) return true
    }
  }
  return false
}
