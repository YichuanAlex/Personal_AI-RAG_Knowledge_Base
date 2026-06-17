import type { TextPart, ToolPart, Part as PartType } from "../shared/sdk/client"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"
import { isPartPendingInteraction, isPendingActionGroup } from "./turnProcessInteraction"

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
  const meta = resolveToolPartMetadata(tp)
  if (meta.redirectedMode === "display") return true
  const input = (tp.state as { input?: Record<string, unknown> } | undefined)?.input
    ?? (tp as { input?: Record<string, unknown> }).input
  const mode = input?.mode ?? meta.mode
  return mode === "display"
}

/** 用户提交表单后、下一段 assistant 过渡正文（按时间线插在表单之间，不进底部回复区） */
export function isInteractBridgeTextGroup(entry: TimelineGroupEntry): boolean {
  if (entry.kind !== "part" || entry.part.type !== "text") return false
  const meta = (entry.part as TextPart).metadata
  return meta?.afterSurfaceInteract === true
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

/** 是否为展示型 surface 工具 part（display_surface 或 redirectedMode=display） */
export function isDisplaySurfaceToolPart(part: PartType): boolean {
  if (part.type !== "tool") return false
  return isDisplayModeTool(part as ToolPart)
}

/** display 型 surface 是否处于可展示生命周期（含流式 running，不含 error） */
function isDisplaySurfaceVisibleStatus(tp: ToolPart): boolean {
  const status = tp.state?.status
  if (status === "error") return false
  return status === "pending" || status === "running" || status === "completed" || status == null
}

/**
 * 展示型 A2UI（display_surface 或 redirectedMode=display）→ 常显区，与 inline 一致始终可见。
 * pending / running / completed 均进常显区；非阻断，surface store 中残留 request 不影响路由。
 */
export function isDisplaySurfaceDeliverableGroup(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tp = entry.part as ToolPart
  if (!isDisplayModeTool(tp)) return false
  return isDisplaySurfaceVisibleStatus(tp)
}

/**
 * blocking await_surface 表单 → 常显区（pending / running / completed 同一槽位，避免交互区→常显区跳动）。
 * 展示型 redirect 由 {@link isDisplaySurfaceDeliverableGroup} 处理。
 */
export function isAwaitSurfaceFormDeliverableGroup(
  entry: TimelineGroupEntry,
  _store: SessionDataStore,
  _sessionID: string,
): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tp = entry.part as ToolPart
  if (tp.tool !== "await_surface") return false
  if (isDisplayModeTool(tp)) return false
  const status = tp.state?.status
  if (status === "error") return false
  return status === "pending" || status === "running" || status === "completed" || status == null
}

/** @deprecated 使用 {@link isAwaitSurfaceFormDeliverableGroup} */
export function isCompletedAwaitSurfaceDeliverableGroup(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tp = entry.part as ToolPart
  if (tp.state?.status !== "completed") return false
  return isAwaitSurfaceFormDeliverableGroup(entry, store, sessionID)
}

/** viewport 主时间线常显交付物（不进可折叠过程视口） */
export function isTimelineDeliverableGroup(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  return (
    isInteractBridgeTextGroup(entry) ||
    isCompletedAskDeliverableGroup(entry, store, sessionID) ||
    isDisplaySurfaceDeliverableGroup(entry, store, sessionID) ||
    isAwaitSurfaceFormDeliverableGroup(entry, store, sessionID)
  )
}
