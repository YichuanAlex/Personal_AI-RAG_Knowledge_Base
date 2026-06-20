import type { GroupRoutingPayload } from "./groupRouting"
import {
  consumePendingGroupRouting,
  detectMixedGroupRouting,
  resolveGroupRoutingForSubmit,
  shouldSubmitImmediatelyWhileBusy,
} from "./groupRouting"
import { readGroupMemberMentionFromComposer } from "../prompt/group-member-chip"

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

  const mention = inputEl ? readGroupMemberMentionFromComposer(inputEl) : null
  const pending = consumePendingGroupRouting()
  const mixed = detectMixedGroupRouting(pending, mention?.seatId ?? null)
  if (mixed) return { action: "reject", error: mixed }

  const groupRouting = resolveGroupRoutingForSubmit(pending, mention?.seatId ?? null)
  if (shouldSubmitImmediatelyWhileBusy(groupRouting)) {
    return { action: "submit", text: trimmed, groupRouting }
  }
  return { action: "enqueue", text: trimmed, groupRouting }
}
