import type { Message as MessageType, Part as PartType, TextPart, UserMessage } from "../shared/sdk/client"

const PLAN_HANDOFF_MARKERS = [
  "用户已通过 plan_enter 进入规划模式",
  "User entered plan mode via plan_enter",
  "用户已请求进入规划模式",
  "User has requested to enter plan mode",
] as const

/** plan_enter 异步注入的合成 user 消息（非待办执行 synthetic turn） */
export function isPlanHandoffSyntheticUserMessage(
  message: Pick<MessageType, "role"> | undefined,
  parts: PartType[] | undefined,
): boolean {
  if (!message || message.role !== "user") return false
  const msgParts = parts ?? []
  if (msgParts.length === 0) return false

  let text = ""
  for (const part of msgParts) {
    if (!part || part.type !== "text") return false
    const tp = part as TextPart & { synthetic?: boolean }
    if (!tp.synthetic) return false
    text += `${tp.text ?? ""}\n`
  }

  const normalized = text.trim()
  if (!normalized) return false
  return PLAN_HANDOFF_MARKERS.some((marker) => normalized.includes(marker))
}

export function isHiddenPlanHandoffUserTurn(
  message: UserMessage,
  getParts: (messageId: string) => PartType[] | undefined,
): boolean {
  return isPlanHandoffSyntheticUserMessage(message, getParts(message.id))
}
