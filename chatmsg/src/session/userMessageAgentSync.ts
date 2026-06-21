/** 是否 synthetic user turn（relay / 待办编排注入，不应驱动底部 picker agent） */
export function isSyntheticUserTurn(
  messageId: string | undefined,
  getParts: (messageId: string) => Array<{ type?: string; synthetic?: boolean; ignored?: boolean; text?: string }> | undefined,
): boolean {
  if (!messageId) return false
  const msgParts = getParts(messageId) ?? []
  if (msgParts.length === 0) return false
  let hasTextPart = false
  for (const part of msgParts) {
    if (!part) continue
    if (part.type === "text") {
      hasTextPart = true
      const hasVisibleText =
        !part.synthetic && !part.ignored && (part.text ?? "").trim().length > 0
      if (hasVisibleText) return false
      continue
    }
    return false
  }
  return hasTextPart
}

export function resolveUserMessageAgentName(
  agent: string | { name?: string; id?: string } | undefined,
): string | undefined {
  if (typeof agent === "string") return agent.trim() || undefined
  return agent?.name?.trim() || agent?.id?.trim() || undefined
}

/** 是否应把 user 消息的 agent 同步到底部 picker（排除 relay seat 与 synthetic turn） */
export function shouldSyncPickerAgentFromUserMessage(
  messageId: string | undefined,
  agent: string | { name?: string; id?: string } | undefined,
  getParts: (messageId: string) => Array<{ type?: string; synthetic?: boolean; ignored?: boolean; text?: string }> | undefined,
): boolean {
  if (isSyntheticUserTurn(messageId, getParts)) return false
  const name = resolveUserMessageAgentName(agent)
  if (name?.startsWith("seat-")) return false
  return Boolean(name)
}
