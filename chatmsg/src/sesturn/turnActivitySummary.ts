import type { AssistantMessage, Part as PartType, ReasoningPart, ToolPart } from "../shared/sdk/client"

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

const READ_TOOLS = new Set(["read"])
const CREATE_TOOLS = new Set(["write", "apply_patch", "patch"])
const EDIT_TOOLS = new Set(["edit", "multiedit"])
const COMMAND_TOOLS = new Set(["bash"])
const QUESTION_TOOLS = new Set(["ask_question"])

function isBashProbeFailure(part: ToolPart): boolean {
  return part.tool === "bash" && part.state?.status === "error"
}

function resolvePartTimeBounds(part: PartType): { start?: number; end?: number } {
  if (part.type === "reasoning") {
    const r = part as ReasoningPart
    return { start: r.time?.start, end: r.time?.end }
  }
  if (part.type === "tool") {
    const st = (part as ToolPart).state as { time?: { start?: number; end?: number } } | undefined
    return { start: st?.time?.start, end: st?.time?.end }
  }
  return {}
}

/** 过程区墙钟时长：最早 reasoning/tool start 至最晚 end，覆盖工具执行间隙 */
export function computeProcessWallClockSeconds(items: FlatItem[]): number {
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

  if (!sawStart || !sawEnd || maxEnd <= minStart) return 0
  return Math.max(1, Math.ceil((maxEnd - minStart) / 1000))
}

export function countProbeFailures(items: FlatItem[]): number {
  return items.filter(
    (x) => x.part.type === "tool" && isBashProbeFailure(x.part as ToolPart),
  ).length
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
      const input = tp.state?.input as { todos?: unknown[] } | undefined
      stats.planSteps += input?.todos?.length ?? 0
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

  stats.processSeconds = computeProcessWallClockSeconds(items)

  if (stats.processSeconds === 0) {
    for (const msg of _messages) {
      const created = msg.time?.created
      const completed = msg.time?.completed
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

export function formatTurnDurationSeconds(totalSeconds: number): string {
  if (totalSeconds < 60) return `${totalSeconds} 秒`
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  if (seconds === 0) return `${minutes} 分`
  return `${minutes} 分 ${seconds} 秒`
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

export function buildProcessCollapsedSummary(
  items: FlatItem[],
  messages: AssistantMessage[],
  t: (key: string, params?: Record<string, string | number>) => string,
): string {
  const stats = computeTurnActivityStats(items, messages)
  const segments: string[] = []

  if (stats.processSeconds > 0) {
    segments.push(
      t("ui.sessionTurn.process.elapsedFor", { seconds: stats.processSeconds }),
    )
  }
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

  if (segments.length === 0) {
    return t("ui.sessionTurn.process.summaryEmpty")
  }
  return segments.join(t("ui.sessionTurn.contextGroup.separator"))
}
