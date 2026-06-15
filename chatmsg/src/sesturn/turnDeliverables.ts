import type { ToolPart } from "../shared/sdk/client"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"
import { isPartPendingInteraction, isPendingActionGroup } from "./turnProcessInteraction"
import { getSurfaceFormIdIssue } from "../shared/a2ui/surfaceToolFormId"
import { resolveSurfaceToolFormId } from "./turnSurfaceErrors"

const ASK_QUESTION_TOOLS = new Set(["ask_question", "question"])

/** 合并 part 级与 state 级 metadata（后端常写入 state.metadata） */
export function resolveToolPartMetadata(tp: ToolPart): Record<string, unknown> {
  const partMeta = tp.metadata ?? {}
  const state = tp.state as { metadata?: Record<string, unknown> } | undefined
  const stateMeta = state?.metadata ?? {}
  return { ...partMeta, ...stateMeta }
}

function isCompletedToolDeliverable(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (isPendingActionGroup(entry, store, sessionID)) return false
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  if (isPartPendingInteraction(entry.part, store, sessionID)) return false
  const status = (entry.part as ToolPart).state?.status
  if (status === "pending" || status === "running") return false
  return status === "completed"
}

function isDisplayModeTool(tp: ToolPart): boolean {
  if (tp.tool === "display_surface") return true
  return resolveToolPartMetadata(tp).redirectedMode === "display"
}

/**
 * 已完成的 ask_question → viewport 主时间线常显区（不进可折叠过程视口）。
 * pending / running 仍走交互区。
 */
export function isCompletedAskDeliverableGroup(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tp = entry.part as ToolPart
  if (!ASK_QUESTION_TOOLS.has(tp.tool)) return false
  return isCompletedToolDeliverable(entry, store, sessionID)
}

/**
 * 展示型 A2UI（display_surface 或 redirectedMode=display）→ 常显区，与 inline 一致始终可见。
 */
export function isDisplaySurfaceDeliverableGroup(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tp = entry.part as ToolPart
  if (!isDisplayModeTool(tp)) return false
  if (!isCompletedToolDeliverable(entry, store, sessionID)) return false
  // 表单标识无效时不进常显区，错误留在过程视口内工具条
  const formId = resolveSurfaceToolFormId(tp, store)
  return !getSurfaceFormIdIssue(formId)
}

/**
 * 已完成的 blocking await_surface（用户已提交业务表单）→ 常显区。
 * 展示型 redirect 由 {@link isDisplaySurfaceDeliverableGroup} 处理。
 */
export function isCompletedAwaitSurfaceDeliverableGroup(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tp = entry.part as ToolPart
  if (tp.tool !== "await_surface") return false
  if (isDisplayModeTool(tp)) return false
  return isCompletedToolDeliverable(entry, store, sessionID)
}

/** viewport 主时间线常显交付物（不进可折叠过程视口） */
export function isTimelineDeliverableGroup(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  return (
    isCompletedAskDeliverableGroup(entry, store, sessionID) ||
    isDisplaySurfaceDeliverableGroup(entry, store, sessionID) ||
    isCompletedAwaitSurfaceDeliverableGroup(entry, store, sessionID)
  )
}
