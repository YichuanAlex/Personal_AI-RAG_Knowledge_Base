import type { Part as PartType, ToolPart } from "../shared/sdk/client"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"
import { isDisplaySurfaceToolPart } from "./turnDeliverables"
import { coerceEpochMs } from "./turnTimeUtils"

import { ACTION_ZONE_TOOLS, DELEGATED_PROCESS_TOOLS } from "./turnActionZone"

/** 需用户作答/确认的交互工具（等待时间不计入「本轮用时」） */
export const USER_WAIT_INTERACTION_TOOLS = new Set([...ACTION_ZONE_TOOLS, "question"])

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

/** 本 turn 过程区内仍有进行中的交互类工具（含 task 委派，用于 Activity Band 等） */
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

function findToolPartByCallId(
  flatItems: { part: PartType }[],
  callID: string | undefined,
): ToolPart | undefined {
  if (!callID) return undefined
  for (const { part } of flatItems) {
    if (part.type !== "tool") continue
    const tp = part as ToolPart
    if (tp.callID === callID) return tp
  }
  return undefined
}

/** surface store 条目是否对应 blocking 表单（排除 display_surface） */
function isBlockingSurfaceStoreRequest(
  flatItems: { part: PartType }[],
  surfaceReq: { tool?: TurnToolRef },
): boolean {
  const callID = surfaceReq.tool?.callID
  const matched = findToolPartByCallId(flatItems, callID)
  if (matched) return !isDisplaySurfaceToolPart(matched)
  return true
}

/** 本 turn 是否有进行中的「等人」类 tool（不含 task / display_surface） */
export function hasActiveUserWaitToolInTurn(
  flatItems: { part: PartType }[],
): boolean {
  for (const { part } of flatItems) {
    if (part.type !== "tool") continue
    if (isDisplaySurfaceToolPart(part)) continue
    const tp = part as ToolPart
    if (!USER_WAIT_INTERACTION_TOOLS.has(tp.tool)) continue
    const status = tp.state?.status
    if (status === "pending" || status === "running") return true
  }
  return false
}

/** 本 turn 是否仍有待用户操作的 permission / 问答 / blocking 表单（用于计时冻结与扣除） */
export function hasTurnPendingUserAction(
  store: SessionDataStore,
  sessionID: string,
  assistantMessageIDs: readonly string[],
  flatItems: { part: PartType }[],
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
    if (!pendingRequestBelongsToTurn(s.tool, msgIds)) continue
    if (isBlockingSurfaceStoreRequest(flatItems, s)) return true
  }
  return false
}

/**
 * 是否处于「等待用户操作」——仅 permission / ask / blocking await，不含 task 与 display_surface。
 * 用于「本轮用时」冻结与 session 级等人累计。
 */
export function isTurnAwaitingUserAction(
  store: SessionDataStore,
  sessionID: string,
  assistantMessageIDs: readonly string[],
  flatItems: { part: PartType }[],
): boolean {
  if (hasTurnPendingUserAction(store, sessionID, assistantMessageIDs, flatItems)) return true
  if (hasActiveUserWaitToolInTurn(flatItems)) return true
  return false
}

function toolWaitDurationMs(
  part: PartType,
  options?: { useNowIfIncomplete?: boolean; now?: number },
): number {
  if (part.type !== "tool") return 0
  const st = (part as ToolPart).state as { time?: { start?: unknown; end?: unknown }; status?: string } | undefined
  const start = coerceEpochMs(st?.time?.start)
  if (typeof start !== "number") return 0
  let end = coerceEpochMs(st?.time?.end)
  const running = st?.status === "pending" || st?.status === "running"
  if (!end && running && options?.useNowIfIncomplete) {
    end = options.now ?? Date.now()
  }
  if (typeof end !== "number" || end <= start) return 0
  return end - start
}

/** 累计 ask/await/question 及 permission 挂起 tool 的时长（主要为等待用户操作） */
export function computeUserInteractionWaitSeconds(
  flatItems: { part: PartType }[],
  options?: {
    store?: SessionDataStore
    sessionID?: string
    useNowIfIncomplete?: boolean
    now?: number
  },
): number {
  let totalMs = 0
  const sessionID = options?.sessionID

  for (const { part } of flatItems) {
    if (part.type !== "tool") continue
    const tp = part as ToolPart
    if (isDisplaySurfaceToolPart(part)) continue

    const isUserWaitTool = USER_WAIT_INTERACTION_TOOLS.has(tp.tool)
    const isPermissionWait = sessionID
      && options?.store
      && isPartPendingInteraction(part, options.store, sessionID)

    if (!isUserWaitTool && !isPermissionWait) continue
    totalMs += toolWaitDurationMs(part, options)
  }

  if (totalMs <= 0) return 0
  return Math.ceil(totalMs / 1000)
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
