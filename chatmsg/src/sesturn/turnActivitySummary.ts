import type { AssistantMessage, Part as PartType, ReasoningPart, ToolPart } from "../shared/sdk/client"
import type { SessionCompactPhase } from "../session/SessionDataContext"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import {
  computeModelWaitStats,
  formatModelWaitFooterLine,
} from "./turnModelWaitStats"
import {
  resolveTurnEndMs,
  resolveTurnStartMs,
  coerceEpochMs,
  computePartWallClockSeconds,
} from "./turnTimeUtils"
import { computeUserInteractionWaitSeconds } from "./turnProcessInteraction"
import { computeTurnPhaseStats, buildPhaseStatSegments, FOOTER_PHASE_SEGMENT_OPTIONS, hasStreamingProcessContent, resolveAwaitingFirstFrameSubtitle } from "./turnPhaseStats"
import { resolveProcessHeaderState } from "./turnProcessHeader"

export type TurnActivityStats = {
  planSteps: number
  filesRead: number
  filesCreated: number
  filesEdited: number
  commandsRun: number
  skillCalls: number
  questionsAnswered: number
  /** 各段 reasoning part 的 start→end 之和（纯思考累计） */
  reasoningSeconds: number
  /** 过程区首步 start 至末步 end 的墙钟跨度（含工具等待） */
  processSeconds: number
}

type FlatItem = { messageID: string; message: AssistantMessage; part: PartType }

type StatTranslate = (key: UiI18nKey, params?: UiI18nParams) => string

const READ_TOOLS = new Set(["read"])
const CREATE_TOOLS = new Set(["write", "write_begin", "write_content", "apply_patch", "patch"])
const EDIT_TOOLS = new Set(["edit", "multiedit"])
const COMMAND_TOOLS = new Set(["bash"])
const QUESTION_TOOLS = new Set(["ask_question"])

function isBashProbeFailure(part: ToolPart): boolean {
  return part.tool === "bash" && part.state?.status === "error"
}

function resolvePartTimeBounds(part: PartType): { start?: number; end?: number } {
  if (part.type === "reasoning") {
    const r = part as ReasoningPart
    return {
      start: coerceEpochMs(r.time?.start),
      end: coerceEpochMs(r.time?.end),
    }
  }
  if (part.type === "tool") {
    const st = (part as ToolPart).state as { time?: { start?: unknown; end?: unknown } } | undefined
    return {
      start: coerceEpochMs(st?.time?.start),
      end: coerceEpochMs(st?.time?.end),
    }
  }
  return {}
}

/** 过程区墙钟时长：最早 reasoning/tool start 至最晚 end，覆盖工具执行间隙 */
export function computeProcessWallClockSeconds(
  items: FlatItem[],
  messages?: AssistantMessage[],
): number {
  let minStart = Number.POSITIVE_INFINITY
  let maxEnd = 0
  let sawStart = false
  let sawEnd = false

  for (const { part } of items) {
    if (part.type !== "reasoning" && part.type !== "tool") continue
    const { start, end } = resolvePartTimeBounds(part)
    if (typeof start === "number") {
      minStart = Math.min(minStart, start)
      sawStart = true
    }
    if (typeof end === "number") {
      maxEnd = Math.max(maxEnd, end)
      sawEnd = true
    }
  }

  if (sawStart && sawEnd && maxEnd > minStart) {
    return Math.max(1, Math.ceil((maxEnd - minStart) / 1000))
  }

  if (messages) {
    for (const msg of messages) {
      const created = coerceEpochMs(msg.time?.created)
      const completed = coerceEpochMs(msg.time?.completed)
      if (typeof created === "number") {
        minStart = Math.min(minStart, created)
        sawStart = true
      }
      if (typeof completed === "number") {
        maxEnd = Math.max(maxEnd, completed)
        sawEnd = true
      }
    }
  }

  if (!sawStart || !sawEnd || maxEnd <= minStart) return 0
  return Math.max(1, Math.ceil((maxEnd - minStart) / 1000))
}

export function isProcessSummaryEmptyLine(
  line: string | undefined,
  t: StatTranslate,
): boolean {
  if (!line?.trim()) return true
  return line === t("ui.sessionTurn.process.summaryEmpty")
}

/** 折叠标题副文案：按优先级取第一条非空摘要，避免收起动画结束后来源切换导致闪灭 */
export function resolveCollapsedProcessSummary(
  candidates: Array<string | undefined>,
  t: StatTranslate,
): string | undefined {
  for (const line of candidates) {
    if (line && !isProcessSummaryEmptyLine(line, t)) return line
  }
  return candidates.find((line) => line?.trim()) ?? undefined
}

export function countProbeFailures(items: FlatItem[]): number {
  return items.filter(
    (x) => x.part.type === "tool" && isBashProbeFailure(x.part as ToolPart),
  ).length
}

function countTodoAddPlanSteps(input: unknown): number {
  if (!input || typeof input !== "object") return 0
  const todos = (input as { todos?: unknown }).todos
  if (Array.isArray(todos)) return todos.length
  if (typeof todos === "string") {
    try {
      const parsed = JSON.parse(todos) as unknown
      return Array.isArray(parsed) ? parsed.length : 0
    } catch {
      return 0
    }
  }
  return 0
}

export function computeTurnActivityStats(
  items: FlatItem[],
  _messages: AssistantMessage[],
): TurnActivityStats {
  const stats: TurnActivityStats = {
    planSteps: 0,
    filesRead: 0,
    filesCreated: 0,
    filesEdited: 0,
    commandsRun: 0,
    skillCalls: 0,
    questionsAnswered: 0,
    reasoningSeconds: 0,
    processSeconds: 0,
  }

  for (const { part } of items) {
    if (part.type === "reasoning") {
      const r = part as ReasoningPart
      if (r.time?.start && r.time?.end) {
        const sec = Math.max(1, Math.ceil((r.time.end - r.time.start) / 1000))
        stats.reasoningSeconds += sec
      }
      continue
    }
    if (part.type !== "tool") continue
    const tp = part as ToolPart
    if (tp.tool === "todo_add") {
      stats.planSteps += countTodoAddPlanSteps(tp.state?.input)
      continue
    }
    if (READ_TOOLS.has(tp.tool)) stats.filesRead++
    if (CREATE_TOOLS.has(tp.tool)) stats.filesCreated++
    if (EDIT_TOOLS.has(tp.tool)) stats.filesEdited++
    if (COMMAND_TOOLS.has(tp.tool) && tp.state?.status === "completed") stats.commandsRun++
    if (tp.tool === "skill") stats.skillCalls++
    if (QUESTION_TOOLS.has(tp.tool) && tp.state?.status === "completed") {
      const meta = tp.state?.metadata as { answers?: unknown[] } | undefined
      if (meta?.answers) stats.questionsAnswered++
    }
  }

  stats.processSeconds = computeProcessWallClockSeconds(items, _messages)

  if (stats.processSeconds === 0) {
    for (const msg of _messages) {
      const created = coerceEpochMs(msg.time?.created)
      const completed = coerceEpochMs(msg.time?.completed)
      if (typeof created === "number" && typeof completed === "number" && completed > created) {
        stats.processSeconds = Math.max(
          stats.processSeconds,
          Math.max(1, Math.ceil((completed - created) / 1000)),
        )
      }
    }
  }

  return stats
}

export function hasTurnActivityProcess(stats: TurnActivityStats): boolean {
  return (
    stats.planSteps > 0 ||
    stats.filesRead > 0 ||
    stats.filesCreated > 0 ||
    stats.filesEdited > 0 ||
    stats.commandsRun > 0 ||
    stats.skillCalls > 0 ||
    stats.questionsAnswered > 0 ||
    stats.reasoningSeconds > 0 ||
    stats.processSeconds > 0
  )
}

export const SURFACE_TIMELINE_TOOLS = new Set(["await_surface", "display_surface"])

export function buildTurnActivityStatSegments(
  stats: TurnActivityStats,
  t: StatTranslate,
  options?: { includeDuration?: boolean; probeFailureCount?: number },
): string[] {
  const segments: string[] = []
  const includeDuration = options?.includeDuration !== false

  if (includeDuration && stats.processSeconds > 0) {
    segments.push(
      t("ui.sessionTurn.process.elapsedFor", { seconds: stats.processSeconds }),
    )
  }
  if (stats.planSteps > 0) {
    segments.push(t("ui.sessionTurn.activityBand.plannedSteps", { count: stats.planSteps }))
  }
  if (stats.filesCreated > 0) {
    segments.push(t("ui.sessionTurn.activityBand.createdFiles", { count: stats.filesCreated }))
  }
  if (stats.filesRead > 0) {
    segments.push(t("ui.sessionTurn.contextGroup.readFiles", { count: stats.filesRead }))
  }
  if (stats.filesEdited > 0) {
    segments.push(t("ui.sessionTurn.activityBand.editedFiles", { count: stats.filesEdited }))
  }
  if (stats.commandsRun > 0) {
    segments.push(t("ui.sessionTurn.activityBand.ranCommands", { count: stats.commandsRun }))
  }
  if (stats.skillCalls > 0) {
    segments.push(t("ui.sessionTurn.activityBand.calledSkills", { count: stats.skillCalls }))
  }
  if (stats.questionsAnswered > 0) {
    segments.push(
      t("ui.sessionTurn.activityBand.answeredQuestions", { count: stats.questionsAnswered }),
    )
  }

  const probeCount = options?.probeFailureCount ?? 0
  if (probeCount > 0) {
    segments.push(t("ui.sessionTurn.activitySummary.probeFailures", { count: probeCount }))
  }

  return segments
}

/** 摘要行是否包含总耗时片段（用于悬停说明） */
export function summaryLineHasElapsedWallClock(line: string | undefined): boolean {
  if (!line?.trim()) return false
  return /(?:总)?耗时\s+\d+\s*秒/.test(line)
}

export function appendProcessSummaryHint(
  line: string | undefined,
  t: StatTranslate,
): string | undefined {
  if (!line?.trim()) return undefined
  if (!summaryLineHasElapsedWallClock(line)) return line
  return `${line}\n${t("ui.sessionTurn.process.elapsedHint")}`
}

export function formatTurnDurationSeconds(totalSeconds: number): string {
  if (totalSeconds < 60) return `${totalSeconds} 秒`
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  if (seconds === 0) return `${minutes} 分`
  return `${minutes} 分 ${seconds} 秒`
}

/** 整轮墙钟时长：用户发消息 → 最后一条 assistant 完成（流式中可选 Date.now） */
export function computeTurnTotalWallClockSeconds(
  userMessageCreated: unknown,
  messages: AssistantMessage[],
  options?: { useNowIfIncomplete?: boolean; now?: number },
): number {
  const startMs = resolveTurnStartMs(userMessageCreated, messages)
  if (!startMs) {
    if (!options?.useNowIfIncomplete) return 0
    return 1
  }
  const endMs = resolveTurnEndMs(messages, options)
  if (!endMs || endMs <= startMs) {
    if (!options?.useNowIfIncomplete) return 0
    const nowEnd = options?.now ?? Date.now()
    if (nowEnd <= startMs) return 0
    return Math.max(1, Math.ceil((nowEnd - startMs) / 1000))
  }
  return Math.max(1, Math.ceil((endMs - startMs) / 1000))
}

export type TurnActiveWallClockOptions = {
  useNowIfIncomplete?: boolean
  now?: number
  flatItems?: { part: PartType }[]
  store?: import("../session/SessionDataContext").SessionDataStore
  sessionID?: string
  /** 流式中尚未写入 tool end 的等待段（毫秒）；结算时保留 permission 等无 tool.end 的扣除 */
  additionalExcludedWaitMs?: number
}

/** 整轮有效耗时：墙钟减去等待用户交互（表单/问答）的时间 */
export function computeTurnActiveWallClockSeconds(
  userMessageCreated: unknown,
  messages: AssistantMessage[],
  options?: TurnActiveWallClockOptions,
): number {
  const total = computeTurnTotalWallClockSeconds(userMessageCreated, messages, options)
  if (total <= 0) return 0

  const toolWaitSeconds = options?.flatItems?.length
    ? computeUserInteractionWaitSeconds(options.flatItems, {
        store: options.store,
        sessionID: options.sessionID,
        useNowIfIncomplete: options.useNowIfIncomplete,
        now: options.now,
      })
    : 0
  const additionalSeconds = options?.additionalExcludedWaitMs && options.additionalExcludedWaitMs > 0
    ? Math.ceil(options.additionalExcludedWaitMs / 1000)
    : 0
  const excludedSeconds = Math.max(toolWaitSeconds, additionalSeconds)
  if (excludedSeconds <= 0) return total

  const active = total - excludedSeconds
  if (active > 0) return Math.max(1, active)

  const partSeconds = options?.flatItems?.length
    ? computePartWallClockSeconds(options.flatItems, {
        useNowIfIncomplete: options.useNowIfIncomplete,
        now: options.now,
      })
    : 0
  return partSeconds > 0 ? partSeconds : Math.max(1, total)
}

export type ProcessSummaryOptions = {
  userMessageCreated?: unknown
  useNowIfIncomplete?: boolean
  /** 流式中每秒 tick，驱动摘要里的实时耗时刷新 */
  tick?: number
  /** 分阶段耗时：压缩状态等 */
  compactPhase?: import("../session/SessionDataContext").SessionCompactPhase | null
  allPartsByMessage?: Record<string, import("../shared/sdk/client").Part[] | undefined>
  /** 是否在摘要行末尾追加整轮墙钟总耗时（UI 标题区默认 false，由底部 footer 展示） */
  includeElapsedWallClock?: boolean
  /** 是否包含耗时分项（首帧/压缩/已思考/工具/输出）；UI 标题区默认 false，由底部 footer 展示 */
  includePhaseStats?: boolean
  /** 是否包含次数分项（读取文件/技能等）；UI 底部默认 false */
  includeActivityCounts?: boolean
}

export function detectTurnFailure(items: FlatItem[], messages: AssistantMessage[]): boolean {
  for (const msg of messages) {
    if (msg.error) return true
  }
  for (const { part } of items) {
    if (part.type === "tool" && (part as ToolPart).state?.status === "error") return true
  }
  return false
}

export function detectTurnFlowFailure(items: FlatItem[], messages: AssistantMessage[]): boolean {
  for (const msg of messages) {
    if (msg.error) return true
  }
  for (const { part } of items) {
    if (part.type !== "tool") continue
    const tp = part as ToolPart
    if (tp.state?.status !== "error") continue
    if (isBashProbeFailure(tp)) continue
    return true
  }
  return false
}

function appendActivityCountSegments(
  segments: string[],
  stats: TurnActivityStats,
  t: StatTranslate,
): void {
  if (stats.filesRead > 0) {
    segments.push(t("ui.sessionTurn.contextGroup.readFiles", { count: stats.filesRead }))
  }
  if (stats.filesEdited > 0) {
    segments.push(t("ui.sessionTurn.activityBand.editedFiles", { count: stats.filesEdited }))
  }
  if (stats.filesCreated > 0) {
    segments.push(t("ui.sessionTurn.activityBand.createdFiles", { count: stats.filesCreated }))
  }
  if (stats.commandsRun > 0) {
    segments.push(t("ui.sessionTurn.activityBand.ranCommands", { count: stats.commandsRun }))
  }
  if (stats.skillCalls > 0) {
    segments.push(t("ui.sessionTurn.activityBand.calledSkills", { count: stats.skillCalls }))
  }
  if (stats.questionsAnswered > 0) {
    segments.push(t("ui.sessionTurn.activityBand.answeredQuestions", { count: stats.questionsAnswered }))
  }
  if (stats.planSteps > 0) {
    segments.push(t("ui.sessionTurn.activityBand.plannedSteps", { count: stats.planSteps }))
  }
}

/** 底部 footer：耗时分项（模型等待/压缩/已思考/工具，不含输出） */
export function buildProcessPhaseSummaryLine(
  items: FlatItem[],
  messages: AssistantMessage[],
  t: StatTranslate,
  options?: ProcessSummaryOptions,
): string {
  void options?.tick
  const segments: string[] = []

  const modelWait = computeModelWaitStats(messages, {
    userMessageCreated: options?.userMessageCreated,
    useNowIfIncomplete: options?.useNowIfIncomplete,
    tick: options?.tick,
    allPartsByMessage: options?.allPartsByMessage,
  })
  const modelWaitLine = formatModelWaitFooterLine(modelWait, t)
  if (modelWaitLine) segments.push(modelWaitLine)

  const phaseStats = computeTurnPhaseStats(items, messages, {
    userMessageCreated: options?.userMessageCreated,
    useNowIfIncomplete: options?.useNowIfIncomplete,
    tick: options?.tick,
    compactPhase: options?.compactPhase,
    allPartsByMessage: options?.allPartsByMessage,
  })
  for (const seg of buildPhaseStatSegments(phaseStats, t, FOOTER_PHASE_SEGMENT_OPTIONS)) {
    segments.push(seg)
  }

  if (segments.length === 0) return ""
  return segments.join(t("ui.sessionTurn.contextGroup.separator"))
}

export function buildProcessCollapsedSummary(
  items: FlatItem[],
  messages: AssistantMessage[],
  t: StatTranslate,
  options?: ProcessSummaryOptions,
): string {
  void options?.tick
  const segments: string[] = []

  if (options?.includePhaseStats !== false) {
    const modelWait = computeModelWaitStats(messages, {
      userMessageCreated: options?.userMessageCreated,
      useNowIfIncomplete: options?.useNowIfIncomplete,
      tick: options?.tick,
      allPartsByMessage: options?.allPartsByMessage,
    })
    const modelWaitLine = formatModelWaitFooterLine(modelWait, t)
    if (modelWaitLine && !segments.includes(modelWaitLine)) segments.push(modelWaitLine)

    const phaseStats = computeTurnPhaseStats(items, messages, {
      userMessageCreated: options?.userMessageCreated,
      useNowIfIncomplete: options?.useNowIfIncomplete,
      tick: options?.tick,
      compactPhase: options?.compactPhase,
      allPartsByMessage: options?.allPartsByMessage,
    })
    for (const seg of buildPhaseStatSegments(phaseStats, t)) {
      if (!segments.includes(seg)) segments.push(seg)
    }
  }

  if (options?.includeActivityCounts !== false) {
    const stats = computeTurnActivityStats(items, messages)
    appendActivityCountSegments(segments, stats, t)
  }

  // 总耗时 = 整轮墙钟（用户发问 → 助手完成/此刻），含首帧等待与步骤间隔；分项为分类累计，勿相加
  if (options?.includeElapsedWallClock !== false) {
    const elapsedSeconds = computeTurnTotalWallClockSeconds(options?.userMessageCreated, messages, {
      useNowIfIncomplete: options?.useNowIfIncomplete,
    })
    if (elapsedSeconds > 0) {
      const elapsedLabel = t("ui.sessionTurn.process.elapsedFor", { seconds: elapsedSeconds })
      if (!segments.includes(elapsedLabel)) segments.push(elapsedLabel)
    }
  }

  if (segments.length === 0) {
    return t("ui.sessionTurn.process.summaryEmpty")
  }
  return segments.join(t("ui.sessionTurn.contextGroup.separator"))
}

/** 过程视口标题副文案：仅次数分项（读取文件/技能等） */
export const UI_HEADER_PROCESS_SUMMARY_OPTIONS: Pick<
  ProcessSummaryOptions,
  "includePhaseStats" | "includeActivityCounts" | "includeElapsedWallClock"
> = {
  includePhaseStats: false,
  includeActivityCounts: true,
  includeElapsedWallClock: false,
}

export type InlinePhaseSummary = {
  line?: string
  shimmer: boolean
}

/** 平铺模式顶栏：流式中逐步追加耗时指标；尚无数据时用阶段文案（等待首帧/思考中等） */
export function resolveInlinePhaseSummary(
  items: FlatItem[],
  messages: AssistantMessage[],
  t: StatTranslate,
  options?: {
    working?: boolean
    userMessageCreated?: unknown
    tick?: number
    compactPhase?: SessionCompactPhase | null
    allPartsByMessage?: Record<string, PartType[] | undefined>
  },
): InlinePhaseSummary {
  void options?.tick
  const working = options?.working === true

  if (working && options?.compactPhase?.active) {
    const headerState = resolveProcessHeaderState({
      working: true,
      hasContent: hasStreamingProcessContent(items),
      flatItems: items.map((x) => ({ part: x.part })),
      processGroups: [],
      canCollapse: false,
      compactPhase: options.compactPhase,
      userMessageCreated: options?.userMessageCreated,
      tick: options?.tick,
      t,
    })
    return {
      line: headerState.subtitle,
      shimmer: headerState.showSubtitleShimmer,
    }
  }

  const awaitingSubtitle = resolveAwaitingFirstFrameSubtitle(items, messages, t, options)
  if (awaitingSubtitle) {
    return { line: awaitingSubtitle, shimmer: false }
  }

  const summaryLine = buildProcessCollapsedSummary(items, messages, t, {
    userMessageCreated: options?.userMessageCreated,
    useNowIfIncomplete: working,
    tick: options?.tick,
    compactPhase: options?.compactPhase,
    allPartsByMessage: options?.allPartsByMessage,
    ...UI_HEADER_PROCESS_SUMMARY_OPTIONS,
  })

  if (!isProcessSummaryEmptyLine(summaryLine, t)) {
    return { line: summaryLine, shimmer: false }
  }

  if (!working) {
    return { line: undefined, shimmer: false }
  }

  const headerState = resolveProcessHeaderState({
    working: true,
    hasContent: hasStreamingProcessContent(items),
    flatItems: items.map((x) => ({ part: x.part })),
    processGroups: [],
    canCollapse: false,
    summaryLine,
    compactPhase: options?.compactPhase,
    userMessageCreated: options?.userMessageCreated,
    tick: options?.tick,
    t,
  })

  return {
    line: headerState.subtitle,
    shimmer: headerState.showSubtitleShimmer,
  }
}
