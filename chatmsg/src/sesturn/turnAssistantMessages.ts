import type { AssistantMessage, Message as MessageType, Part as PartType } from "../shared/sdk/client"
import { isPlanHandoffSyntheticUserMessage } from "./turnPlanHandoff"

export type ResolveAssistantMessagesOptions = {
  getParts?: (messageId: string) => PartType[] | undefined
}

function collectAssistantSegment(
  anchorUserId: string,
  messages: MessageType[],
  startIndex: number,
): { assistants: AssistantMessage[]; nextIndex: number } {
  const assistants: AssistantMessage[] = []
  for (let i = startIndex; i < messages.length; i++) {
    const item = messages[i]
    if (!item) continue
    if (item.role === "user") {
      return { assistants, nextIndex: i }
    }
    if (item.role !== "assistant") continue
    const parentID = item.parentID
    if (parentID && parentID !== anchorUserId) continue
    assistants.push(item as AssistantMessage)
  }
  return { assistants, nextIndex: messages.length }
}

/**
 * 解析某条 user 消息对应的 assistant 子消息。
 * parentID 明确指向其它 user 时排除；空/缺省则按消息序（user 与下一 user 之间）归属。
 *
 * plan_enter 后的 synthetic user 轮次会折叠进本条真实 user turn，避免「进入规划」下方再另起推理过程。
 */
export function resolveAssistantMessagesForUserTurn(
  userMessageId: string,
  messages: MessageType[],
  userIndex: number,
  options?: ResolveAssistantMessagesOptions,
): AssistantMessage[] {
  if (!userMessageId || userIndex < 0) return []

  const getParts = options?.getParts
  const result: AssistantMessage[] = []
  let anchorUserId = userMessageId
  let cursor = userIndex + 1

  while (cursor < messages.length) {
    const segment = collectAssistantSegment(anchorUserId, messages, cursor)
    result.push(...segment.assistants)

    if (segment.nextIndex >= messages.length) break
    const nextUser = messages[segment.nextIndex]
    if (!nextUser || nextUser.role !== "user") break
    if (!getParts || !isPlanHandoffSyntheticUserMessage(nextUser, getParts(nextUser.id))) break

    anchorUserId = nextUser.id
    cursor = segment.nextIndex + 1
  }

  return result
}
