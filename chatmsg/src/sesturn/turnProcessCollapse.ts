import { isActiveReasoningPart } from "./turnProcessReasoning"
import { sortTimelinePartRefs } from "./turnTimelineOrder"

type TimelinePartRef = {
  part: {
    id: string
    type: string
    state?: { status?: string; time?: { start?: number; end?: number } }
    time?: { start?: number; end?: number }
  }
}

export { sortTimelinePartRefs }

export function isToolPartInProgress(part: { type: string; state?: { status?: string } }): boolean {
  if (part.type !== "tool") return false
  const st = part.state?.status
  if (st === "pending" || st === "running") return true
  if (st === "completed" || st === "error") return false
  return true
}

/** 时间线上是否仍有进行中的 reasoning / 工具（含子智能体 task） */
export function hasInProgressProcessSteps(
  items: TimelinePartRef[],
  working: boolean,
): boolean {
  for (const { part } of items) {
    if (part.type === "reasoning" && isActiveReasoningPart(part, items, working)) return true
    if (isToolPartInProgress(part)) return true
  }
  return false
}

/** 目标 part 之后是否还有 tool/reasoning（按时间线序，非 partId 字典序） */
export function hasProcessStepsAfterPart(items: TimelinePartRef[], targetPartId: string): boolean {
  const ordered = sortTimelinePartRefs(items)
  const idx = ordered.findIndex((x) => x.part.id === targetPartId)
  if (idx < 0) return false
  return ordered.slice(idx + 1).some((x) => x.part.type === "tool" || x.part.type === "reasoning")
}

/**
 * 无 metadata.segment 时的 legacy 推断（仅用于旧会话数据）。
 * 有 segment 时请用 {@link resolvePartTextUiSegment}。
 */
export function resolveFinalTextPartID(input: {
  finalTextPartID?: string
  working?: boolean
  hasInProgressProcessSteps?: boolean
  hasProcessStepsAfterTarget?: boolean
  /** 最后一条 assistant 消息是否已写入 time.completed */
  assistantTurnComplete?: boolean
  /** 目标 text 所在 step 的 step-finish.reason（store 序解析） */
  stepFinishReason?: "tool-calls" | "end-turn" | undefined
  /** 最后一条 assistant 消息的 finish（无 step 标记时的兜底） */
  messageFinish?: string
  metadataSegment?: "transition" | "response"
}): string | undefined {
  if (!input.finalTextPartID) return undefined

  if (input.metadataSegment === "transition") return undefined
  if (input.metadataSegment === "response") {
    if (input.messageFinish === "aborted") return undefined
    if (input.hasProcessStepsAfterTarget) return undefined
    return input.finalTextPartID
  }

  if (input.hasProcessStepsAfterTarget) return undefined
  if (input.hasInProgressProcessSteps) return undefined
  if (input.stepFinishReason === "tool-calls") return undefined
  if (input.messageFinish === "aborted") return undefined

  /** 无 segment 且流式中：step 未闭合时先留过程区，避免回复区闪入后再被收进折叠条 */
  if (input.working) {
    if (input.stepFinishReason === undefined) return undefined
    return input.finalTextPartID
  }

  if (!input.assistantTurnComplete) return undefined

  if (input.stepFinishReason === "end-turn") return input.finalTextPartID
  if (input.messageFinish === "end-turn") return input.finalTextPartID

  return undefined
}

type TurnCompletionMessage = {
  time?: { completed?: number }
  finish?: string
}

/**
 * 整轮 user turn 是否仍在进行（含 plan_enter 后 session 短暂 idle、plan 续跑）。
 * 勿仅用 session_status：build 步结束与 plan 步开始之间会误判为可收起。
 */
export function isUserTurnStillStreaming(
  assistantMessages: TurnCompletionMessage[],
  sessionWorking: boolean,
): boolean {
  if (sessionWorking) return true
  if (assistantMessages.length === 0) return false
  const last = assistantMessages.at(-1)
  if (!last) return false
  if (typeof last.time?.completed !== "number") return true
  const finish = last.finish
  if (finish === "end-turn" || finish === "aborted") return false
  return true
}

/**
 * 过程区是否应收起为摘要。
 * 交互后继续思考/跑工具时，即使回复区已有正文，仍保持「思考中」未收起态。
 */
export function isProcessSettled(input: {
  working?: boolean
  hasFinalResponse: boolean
  hasActiveProcess: boolean
}): boolean {
  if (!input.working) return true
  if (input.hasActiveProcess) return false
  // 流式未结束前不因回复区乐观正文而 settle，避免过程区标题「思考中」与完成态来回闪
  return false
}

/** 正文是否已开始输出（仅当已路由进回复区，勿把过程区过渡语算正文） */
export function hasFinalResponseStarted(input: {
  textParts: { id: string; text?: string }[]
  finalTextPartID?: string
  hasResponseEntry: boolean
  working?: boolean
}): boolean {
  return input.hasResponseEntry || !!input.finalTextPartID
}

type PromoteReasoningItem = {
  part: {
    id: string
    type: string
    text?: string
  }
}

/**
 * 仅「整轮只有一段 reasoning、无工具/正文」时提升到回复区。
 * 有多步过程（含停止后）时留在过程区，避免「思考过程摘要 + 已思考 N 秒」重复。
 */
export function shouldPromoteReasoningAsReply(input: {
  working?: boolean
  hasFinalText: boolean
  lastReasoningPartId?: string
  visibleItems: PromoteReasoningItem[]
}): boolean {
  if (input.working || input.hasFinalText || !input.lastReasoningPartId) return false
  const lastId = input.lastReasoningPartId
  const hasOtherProcessContent = input.visibleItems.some((x) => {
    const part = x.part
    if (part.type === "tool") return true
    if (part.type === "text" && part.text?.trim()) return true
    if (part.type === "reasoning" && part.id !== lastId) return true
    return false
  })
  return !hasOtherProcessContent
}

/**
 * 时间线路由：viewport / 待办批量执行期间禁止把 reasoning 挪到回复区，
 * 否则已完成轮次的「推理过程」折叠条会在 reasoning 结束后消失。
 */
export function shouldPromoteReasoningInTimeline(input: {
  viewportMode: boolean
  batchExecutionActive: boolean
  working?: boolean
  hasFinalText: boolean
  lastReasoningPartId?: string
  visibleItems: PromoteReasoningItem[]
}): boolean {
  if (input.viewportMode) return false
  if (input.batchExecutionActive) return false
  return shouldPromoteReasoningAsReply(input)
}
