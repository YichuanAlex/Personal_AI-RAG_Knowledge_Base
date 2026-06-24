import type { AssistantMessage, Part as PartType } from "../shared/sdk/client"
import type { UiI18nKey, UiI18nParams } from "../shared/types/i18n"
import type { SessionCompactPhase } from "../session/SessionDataContext"
import { coerceEpochMs } from "./turnTimeUtils"
import { isActiveReasoningPart, isOpenReasoningPart } from "./turnProcessReasoning"
import { isToolPartInProgress } from "./turnProcessCollapse"
import type { ContextToolPart } from "./PartUtils"
import { resolveAwaitingFirstFrameSubtitle } from "./turnPhaseStats"

export type ProcessHeaderPhase = "awaiting" | "compact" | "reasoning" | "tooling" | "continuing" | "settled"

export type ProcessHeaderTranslator = (key: UiI18nKey, params?: UiI18nParams) => string

type TimelineItem = { part: PartType }

type ProcessGroupRef =
  | { kind: "part"; part: PartType }
  | { kind: "context" | "mcp"; parts: { part: ContextToolPart }[] }

export function hasActiveReasoningInProcess(
  flatItems: TimelineItem[],
  working: boolean,
): boolean {
  if (!working) return false
  return flatItems.some((x) => isOpenReasoningPart(x.part, flatItems, working))
}

export function isProcessToolGroupBusy(parts: { part: ContextToolPart }[]): boolean {
  return parts.some((x) => {
    const st = (x.part as { state?: { status?: string } }).state?.status
    return st === "pending" || st === "running"
  })
}

export function hasActiveToolInProcess(input: {
  working: boolean
  flatItems: TimelineItem[]
  processGroups: ProcessGroupRef[]
}): boolean {
  if (!input.working) return false
  if (input.flatItems.some((x) => x.part.type === "tool" && isToolPartInProgress(x.part))) {
    return true
  }
  for (const g of input.processGroups) {
    if (g.kind === "context" || g.kind === "mcp") {
      if (isProcessToolGroupBusy(g.parts)) return true
    }
  }
  return false
}

/** 流式中过程区是否仍有活跃步骤（含步骤间空窗） */
export function hasActiveProcessWhileWorking(input: {
  working: boolean
  hasContent: boolean
  flatItems: TimelineItem[]
  processGroups: ProcessGroupRef[]
}): boolean {
  if (!input.working) return false
  if (!input.hasContent) return true
  if (hasActiveReasoningInProcess(input.flatItems, input.working)) return true
  if (hasActiveToolInProcess(input)) return true
  return true
}

export type ProcessHeaderState = {
  phase: ProcessHeaderPhase
  subtitle?: string
  showSubtitleShimmer: boolean
  headerDotActive: boolean
}

/**
 * 思考区标题栏：主标题固定「推理过程」，副标题按阶段变化，流式中不消失。
 */
export function resolveProcessHeaderState(input: {
  working: boolean
  hasContent: boolean
  flatItems: TimelineItem[]
  processFlatItems?: Array<{ messageID: string; message: AssistantMessage; part: PartType }>
  processGroups: ProcessGroupRef[]
  canCollapse: boolean
  summaryLine?: string
  compactPhase?: SessionCompactPhase | null
  userMessageCreated?: unknown
  assistantMessages?: AssistantMessage[]
  allPartsByMessage?: Record<string, PartType[] | undefined>
  tick?: number
  t: ProcessHeaderTranslator
}): ProcessHeaderState {
  void input.tick
  if (!input.working) {
    const summary = input.canCollapse ? input.summaryLine : undefined
    return {
      phase: "settled",
      subtitle: summary,
      showSubtitleShimmer: false,
      headerDotActive: false,
    }
  }
  if (input.compactPhase?.active) {
    const started = coerceEpochMs(input.compactPhase.startedAt)
    const seconds = started ? Math.max(1, Math.ceil((Date.now() - started) / 1000)) : 1
    return {
      phase: "compact",
      subtitle: input.t("ui.sessionTurn.process.phase.compacting", { seconds }),
      showSubtitleShimmer: true,
      headerDotActive: true,
    }
  }
  if (!input.hasContent) {
    const started = coerceEpochMs(input.userMessageCreated)
    const seconds = started ? Math.max(1, Math.ceil((Date.now() - started) / 1000)) : undefined
    return {
      phase: "awaiting",
      subtitle: seconds
        ? input.t("ui.sessionTurn.process.phase.awaitingTtft", { seconds })
        : input.t("ui.sessionTurn.process.phase.awaiting"),
      showSubtitleShimmer: true,
      headerDotActive: true,
    }
  }

  const summaryEmpty = input.t("ui.sessionTurn.process.summaryEmpty")
  const awaitingSubtitle =
    input.processFlatItems && input.assistantMessages && input.assistantMessages.length > 0
      ? resolveAwaitingFirstFrameSubtitle(
          input.processFlatItems,
          input.assistantMessages,
          input.t,
          {
            working: true,
            userMessageCreated: input.userMessageCreated,
            tick: input.tick,
            allPartsByMessage: input.allPartsByMessage,
          },
        )
      : undefined
  if (awaitingSubtitle) {
    return {
      phase: "awaiting",
      subtitle: awaitingSubtitle,
      showSubtitleShimmer: true,
      headerDotActive: true,
    }
  }
  if (
    input.summaryLine?.trim() &&
    input.summaryLine.trim() !== summaryEmpty.trim()
  ) {
    let phase: ProcessHeaderPhase = "continuing"
    if (hasActiveReasoningInProcess(input.flatItems, true)) phase = "reasoning"
    else if (hasActiveToolInProcess(input)) phase = "tooling"
    return {
      phase,
      subtitle: input.summaryLine,
      showSubtitleShimmer: false,
      headerDotActive: true,
    }
  }

  if (hasActiveReasoningInProcess(input.flatItems, true)) {
    return {
      phase: "reasoning",
      subtitle: input.t("ui.sessionTurn.process.phase.reasoning"),
      showSubtitleShimmer: true,
      headerDotActive: true,
    }
  }

  if (hasActiveToolInProcess(input)) {
    return {
      phase: "tooling",
      subtitle: input.t("ui.sessionTurn.process.phase.tooling"),
      showSubtitleShimmer: true,
      headerDotActive: true,
    }
  }

  return {
    phase: "continuing",
    subtitle: input.t("ui.sessionTurn.process.phase.continuing"),
    showSubtitleShimmer: false,
    headerDotActive: true,
  }
}
