/** 与后端 {@code PromptRequest.groupRouting} 对齐（v0.6） */
import { readGroupMemberMentionFromComposer } from "../prompt/group-member-chip"

export type GroupRoutingPayload = {
  mode?: "host" | "direct"
  seatIds?: string[]
  utteranceKind?: string
  slashCommand?: string
  source?: string
  resolvedBy?: string
}

let pendingGroupRouting: GroupRoutingPayload | null = null

export function setPendingGroupRouting(routing: GroupRoutingPayload | null): void {
  pendingGroupRouting = routing
}

export function consumePendingGroupRouting(): GroupRoutingPayload | null {
  const value = pendingGroupRouting
  pendingGroupRouting = null
  return value
}

export function peekPendingGroupRouting(): GroupRoutingPayload | null {
  return pendingGroupRouting
}

/** 提交前从 composer 合并 pending + @ chip（须在清空输入框之前调用） */
export function commitComposerGroupRouting(el: HTMLElement | null): string | null {
  const mentionSeatId = el ? readGroupMemberMentionFromComposer(el)?.seatId ?? null : null
  const pending = peekPendingGroupRouting()
  const mixed = detectMixedGroupRouting(pending, mentionSeatId)
  if (mixed) return mixed
  const routing = resolveGroupRoutingForSubmit(pending, mentionSeatId)
  if (routing) setPendingGroupRouting(routing)
  return null
}

export function buildDiscussRouting(): GroupRoutingPayload {
  return {
    mode: "host",
    utteranceKind: "OPEN_TOPIC",
    slashCommand: "discuss",
    source: "slash",
    resolvedBy: "explicit",
  }
}

export function buildContinueRouting(): GroupRoutingPayload {
  return {
    mode: "host",
    utteranceKind: "CONTINUE",
    slashCommand: "continue",
    source: "slash",
    resolvedBy: "explicit",
  }
}

export function buildCloseRouting(): GroupRoutingPayload {
  return {
    mode: "host",
    utteranceKind: "CLOSE_REQUEST",
    slashCommand: "close",
    source: "slash",
    resolvedBy: "explicit",
  }
}

export function buildDirectChipRouting(seatId: string): GroupRoutingPayload {
  return {
    mode: "direct",
    seatIds: [seatId],
    source: "chip",
    resolvedBy: "explicit",
  }
}

export function buildDirectMentionRouting(seatId: string): GroupRoutingPayload {
  return {
    mode: "direct",
    seatIds: [seatId],
    source: "mention",
    resolvedBy: "explicit",
  }
}

/** 提交时合并 pending routing 与 composer 内 @ 成员 chip */
export function resolveGroupRoutingForSubmit(
  pending: GroupRoutingPayload | null,
  mentionSeatId: string | null,
): GroupRoutingPayload | null {
  if (pending) return pending
  if (mentionSeatId) return buildDirectMentionRouting(mentionSeatId)
  return null
}

export function isDirectExplicitRouting(routing: GroupRoutingPayload | null | undefined): boolean {
  return routing?.mode === "direct" && Boolean(routing.seatIds?.length)
}

export function isHostExplicitRouting(routing: GroupRoutingPayload | null | undefined): boolean {
  if (!routing) return false
  return routing.mode === "host" && Boolean(routing.slashCommand || routing.utteranceKind)
}

/** MVP：slash 与 @ 成员 chip 不可同条提交 */
export function detectMixedGroupRouting(
  pending: GroupRoutingPayload | null,
  mentionSeatId: string | null,
): string | null {
  const hasSlash = Boolean(pending?.slashCommand)
  const hasDirect = isDirectExplicitRouting(pending) || Boolean(mentionSeatId)
  if (hasSlash && hasDirect) {
    return "不可在同一条消息中混用 slash 命令与 @/成员点名"
  }
  if (pending?.slashCommand && mentionSeatId && !pending.seatIds?.length) {
    return "不可在同一条消息中混用 slash 命令与 @/成员点名"
  }
  return null
}

/** busy 时仅 direct 点名走 submit（后端 mentionJump）；其余入队 */
export function shouldSubmitImmediatelyWhileBusy(
  routing: GroupRoutingPayload | null | undefined,
): boolean {
  return isDirectExplicitRouting(routing)
}
