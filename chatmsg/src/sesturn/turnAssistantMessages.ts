import type { AssistantMessage, Message as MessageType } from "../shared/sdk/client"

/**
 * 解析某条 user 消息对应的 assistant 子消息。
 * parentID 明确指向其它 user 时排除；空/缺省则按消息序（user 与下一 user 之间）归属。
 */
export function resolveAssistantMessagesForUserTurn(
  userMessageId: string,
  messages: MessageType[],
  userIndex: number,
): AssistantMessage[] {
  if (!userMessageId || userIndex < 0) return []
  const result: AssistantMessage[] = []
  for (let i = userIndex + 1; i < messages.length; i++) {
    const item = messages[i]
    if (!item) continue
    if (item.role === "user") break
    if (item.role !== "assistant") continue
    const parentID = item.parentID
    if (parentID && parentID !== userMessageId) continue
    result.push(item as AssistantMessage)
  }
  return result
}
