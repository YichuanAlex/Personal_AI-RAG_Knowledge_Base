import type { Part as PartType, ToolPart } from "../shared/sdk/client"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"
import { isDisplaySurfaceToolPart } from "./turnDeliverables"

import { ACTION_ZONE_TOOLS, DELEGATED_PROCESS_TOOLS } from "./turnActionZone"

const INTERACTIVE_BAND_EXEMPT_TOOLS = new Set([
  ...ACTION_ZONE_TOOLS,
  ...DELEGATED_PROCESS_TOOLS,
])

type TurnToolRef = { messageID?: string; callID?: string } | undefined

function pendingRequestBelongsToTurn(tool: TurnToolRef, assistantMessageIDs: ReadonlySet<string>): boolean {
  const messageID = tool?.messageID
  return typeof messageID === "string" && assistantMessageIDs.has(messageID)
}

/** 会话级：任一 turn 有待交互即 true（勿用于过程区折叠判定） */
export function hasPendingInteraction(store: SessionDataStore, sessionID: string): boolean {
  return (
    (store.permission?.[sessionID]?.length ?? 0) > 0 ||
    (store.question?.[sessionID]?.length ?? 0) > 0 ||
    (store.surface?.[sessionID]?.length ?? 0) > 0
  )
}

/** 当前 turn 是否仍有待用户操作的交互（仅匹配本 turn 的 assistant 消息） */
export function hasTurnPendingInteraction(
  store: SessionDataStore,
  sessionID: string,
  assistantMessageIDs: readonly string[],
): boolean {
  const msgIds = new Set(assistantMessageIDs)
  if (msgIds.size === 0) return false

  for (const p of store.permission?.[sessionID] ?? []) {
    if (pendingRequestBelongsToTurn(p.tool, msgIds)) return true
  }
  for (const q of store.question?.[sessionID] ?? []) {
    if (pendingRequestBelongsToTurn(q.tool, msgIds)) return true
  }
  for (const s of store.surface?.[sessionID] ?? []) {
    if (pendingRequestBelongsToTurn(s.tool, msgIds)) return true
  }
  return false
}

/** 本 turn 过程区内仍有进行中的交互类工具 */
export function hasActiveInteractiveToolInTurn(
  flatItems: { part: PartType }[],
): boolean {
  for (const { part } of flatItems) {
    if (part.type !== "tool") continue
    const tp = part as ToolPart
    if (!INTERACTIVE_BAND_EXEMPT_TOOLS.has(tp.tool)) continue
    const status = tp.state?.status
    if (status === "pending" || status === "running") return true
  }
  return false
}

/** 本 turn 是否在等待用户操作表单/问答（墙钟「已用时」应冻结） */
export function isTurnAwaitingUserInput(
  store: SessionDataStore,
  sessionID: string,
  assistantMessageIDs: readonly string[],
  flatItems: { part: PartType }[],
): boolean {
  if (hasTurnPendingInteraction(store, sessionID, assistantMessageIDs)) return true
  if (hasActiveInteractiveToolInTurn(flatItems)) return true
  return false
}

export function isPartPendingInteraction(
  part: PartType,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (part.type !== "tool") return false
  const tp = part as ToolPart
  const callID = tp.callID
  if (!callID) return false

  for (const p of store.permission?.[sessionID] ?? []) {
    if (p.tool?.callID === callID) return true
  }
  for (const q of store.question?.[sessionID] ?? []) {
    if (q.tool?.callID === callID) return true
  }
  for (const s of store.surface?.[sessionID] ?? []) {
    if (s.tool?.callID === callID) return true
  }
  return false
}

/** 待用户操作的交互条目 → 独立 Action 区，不进入过程区（A2UI 表单走常显交付区） */
export function isPendingActionGroup(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tp = entry.part as ToolPart
  if (isDisplaySurfaceToolPart(entry.part)) return false
  // await_surface 表单从首次出现即在常显区，避免 action→deliverable 视觉跳动
  if (tp.tool === "await_surface") return false
  if (isPartPendingInteraction(entry.part, store, sessionID)) return true
  if (!ACTION_ZONE_TOOLS.has(tp.tool)) return false
  const status = tp.state?.status
  return status === "pending" || status === "running"
}

/** 交互类或待用户操作的 part 不合并进 Activity Band */
export function isExemptFromActivityBand(
  entry: TimelineGroupEntry,
  store: SessionDataStore,
  sessionID: string,
): boolean {
  if (entry.kind !== "part" || entry.part.type !== "tool") return false
  const tool = (entry.part as ToolPart).tool
  if (INTERACTIVE_BAND_EXEMPT_TOOLS.has(tool)) return true
  return isPartPendingInteraction(entry.part, store, sessionID)
}
