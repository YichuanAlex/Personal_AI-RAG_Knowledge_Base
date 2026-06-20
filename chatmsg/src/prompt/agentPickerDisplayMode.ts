export type AgentPickerDisplayMode = "agent" | "group"

const STORAGE_PREFIX = "chatmsg:agent-picker-display:"

export function readAgentPickerDisplayMode(sessionId?: string): AgentPickerDisplayMode | null {
  if (!sessionId) return null
  try {
    const raw = sessionStorage.getItem(`${STORAGE_PREFIX}${sessionId}`)
    return raw === "agent" || raw === "group" ? raw : null
  } catch {
    return null
  }
}

export function writeAgentPickerDisplayMode(sessionId: string | undefined, mode: AgentPickerDisplayMode): void {
  if (!sessionId) return
  try {
    sessionStorage.setItem(`${STORAGE_PREFIX}${sessionId}`, mode)
  } catch {
    /* ignore quota / private mode */
  }
}

export function clearAgentPickerDisplayMode(sessionId: string | undefined): void {
  if (!sessionId) return
  try {
    sessionStorage.removeItem(`${STORAGE_PREFIX}${sessionId}`)
  } catch {
    /* ignore */
  }
}

/** 底部智能体触发器文案：群组模式显示群组名，单 agent 模式显示 agent display_name */
export function resolveAgentPickerTriggerLabel(input: {
  displayMode: AgentPickerDisplayMode
  groupDisplayName?: string
  agentDisplayName: string
}): string {
  if (input.displayMode === "group" && input.groupDisplayName) {
    return input.groupDisplayName
  }
  return input.agentDisplayName
}
