import { readGroupMemberMentionsFromComposer } from "../prompt/group-member-chip"
import type { PromptGroupRouting } from "./promptGroup"

/** 与后端 {@code PromptRequest.group.routing} 对齐；{@link GroupRoutingPayload} 为兼容别名。 */
export type GroupRoutingPayload = PromptGroupRouting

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
  const mentionSeatIds = el ? readGroupMemberMentionsFromComposer(el).map((m) => m.seatId) : []
  const pending = peekPendingGroupRouting()
  const mixed = detectMixedGroupRouting(pending, mentionSeatIds)
  if (mixed) return mixed
  const routing = resolveGroupRoutingForSubmit(pending, mentionSeatIds)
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

export function buildDirectMentionRouting(seatIds: string | string[]): GroupRoutingPayload {
  const ids = (Array.isArray(seatIds) ? seatIds : [seatIds]).filter(Boolean)
  return {
    mode: "direct",
    seatIds: ids,
    source: "mention",
    resolvedBy: "explicit",
  }
}

/** 提交时合并 pending routing 与 composer 内 @ 成员 chip（按 DOM 顺序） */
export function resolveGroupRoutingForSubmit(
  pending: GroupRoutingPayload | null,
  mentionSeatIds: string[],
): GroupRoutingPayload | null {
  if (pending) return pending
  if (mentionSeatIds.length) return buildDirectMentionRouting(mentionSeatIds)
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
  mentionSeatIds: string[],
): string | null {
  const hasSlash = Boolean(pending?.slashCommand)
  const hasDirect = isDirectExplicitRouting(pending) || mentionSeatIds.length > 0
  if (hasSlash && hasDirect) {
    return "不可在同一条消息中混用 slash 命令与 @/成员点名"
  }
  if (pending?.slashCommand && mentionSeatIds.length && !pending.seatIds?.length) {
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
