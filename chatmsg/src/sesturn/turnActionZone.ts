import type { ToolPart } from "../shared/sdk/client"
import type { SessionDataStore } from "../session/SessionDataContext"
import type { TimelineGroupEntry } from "./TimelineGroupEntriesView"

/** 需要用户确认/作答的交互，进入 Action 区 */
export const ACTION_ZONE_TOOLS = new Set(["ask_question", "await_surface"])

/** 委派执行（子智能体 task 等）留在过程区，不占「待您确认」；display_surface 走常显交付区 */
export const DELEGATED_PROCESS_TOOLS = new Set(["task"])

export type ActionZoneKind = "confirm" | "question" | "permission"

const ACTION_TITLE_KEYS: Record<ActionZoneKind, string> = {
  confirm: "ui.sessionTurn.action.title.confirm",
  question: "ui.sessionTurn.action.title.question",
  permission: "ui.sessionTurn.action.title.permission",
}

export function actionZoneTitleKey(kind: ActionZoneKind): string {
  return ACTION_TITLE_KEYS[kind]
}

/** 根据当前 Action 区条目推断标题场景（权限 > 问答 > 表单确认） */
export function resolveActionZoneKind(
  entries: TimelineGroupEntry[],
  store: SessionDataStore,
  sessionID: string,
): ActionZoneKind {
  for (const entry of entries) {
    if (entry.kind !== "part" || entry.part.type !== "tool") continue
    const tp = entry.part as ToolPart
    const callID = tp.callID
    if (!callID) continue
    if ((store.permission?.[sessionID] ?? []).some((p) => p.tool?.callID === callID)) {
      return "permission"
    }
  }
  for (const entry of entries) {
    if (entry.kind !== "part" || entry.part.type !== "tool") continue
    const tp = entry.part as ToolPart
    const callID = tp.callID
    if (tp.tool === "ask_question") return "question"
    if (callID && (store.question?.[sessionID] ?? []).some((q) => q.tool?.callID === callID)) {
      return "question"
    }
  }
  return "confirm"
}
