import type { GroupRoutingPayload } from "./groupRouting"
import {
  consumePendingGroupRouting,
  detectMixedGroupRouting,
  resolveGroupRoutingForSubmit,
  shouldSubmitImmediatelyWhileBusy,
} from "./groupRouting"
import { readGroupMemberMentionsFromComposer } from "../prompt/group-member-chip"

export type GroupBusySubmitPlan =
  | { action: "enqueue"; text: string; groupRouting: GroupRoutingPayload | null }
  | { action: "submit"; text: string; groupRouting: GroupRoutingPayload | null }
  | { action: "reject"; error: string }

/** 群组 bound + session busy 时的统一提交计划（与 §8.8 对齐） */
export function planGroupBusySubmit(
  text: string,
  inputEl: HTMLDivElement | null,
): GroupBusySubmitPlan {
  const trimmed = text.trim()
  if (!trimmed) return { action: "reject", error: "empty" }

  const mentionSeatIds = inputEl ? readGroupMemberMentionsFromComposer(inputEl).map((m) => m.seatId) : []
  const pending = consumePendingGroupRouting()
  const mixed = detectMixedGroupRouting(pending, mentionSeatIds)
  if (mixed) return { action: "reject", error: mixed }

  const groupRouting = resolveGroupRoutingForSubmit(pending, mentionSeatIds)
  if (shouldSubmitImmediatelyWhileBusy(groupRouting)) {
    return { action: "submit", text: trimmed, groupRouting }
  }
  return { action: "enqueue", text: trimmed, groupRouting }
}
