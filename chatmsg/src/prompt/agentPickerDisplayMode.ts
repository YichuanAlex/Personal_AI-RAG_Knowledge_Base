export type AgentPickerDisplayMode = "agent" | "group"

const STORAGE_PREFIX = "chatmsg:agent-picker-display:"
const PENDING_GROUP_PREFIX = "chatmsg:pending-group-id:"
const SESSION_AGENT_PREFIX = "chatmsg:session-picker-agent:"
const SESSION_GROUP_PREFIX = "chatmsg:session-picker-group-id:"

/** 欢迎页 / 尚未创建会话时，用工作目录作 picker 状态键 */
export function preSessionPickerKey(directory: string | undefined): string | undefined {
  const dir = directory?.trim()
  if (!dir) return undefined
  return `__pre_session__:${dir}`
}

export function pickerStorageKey(sessionId: string | undefined, directory: string | undefined): string | undefined {
  if (sessionId?.trim()) return sessionId.trim()
  return preSessionPickerKey(directory)
}

export function isGroupPickerMode(sessionId: string | undefined, directory: string | undefined): boolean {
  return readAgentPickerDisplayMode(pickerStorageKey(sessionId, directory)) === "group"
}

export function readAgentPickerDisplayMode(storageKey?: string): AgentPickerDisplayMode | null {
  if (!storageKey) return null
  try {
    const raw = sessionStorage.getItem(`${STORAGE_PREFIX}${storageKey}`)
    return raw === "agent" || raw === "group" ? raw : null
  } catch {
    return null
  }
}

export function writeAgentPickerDisplayMode(storageKey: string | undefined, mode: AgentPickerDisplayMode): void {
  if (!storageKey) return
  try {
    sessionStorage.setItem(`${STORAGE_PREFIX}${storageKey}`, mode)
  } catch {
    /* ignore quota / private mode */
  }
}

export function clearAgentPickerDisplayMode(storageKey: string | undefined): void {
  if (!storageKey) return
  try {
    sessionStorage.removeItem(`${STORAGE_PREFIX}${storageKey}`)
  } catch {
    /* ignore */
  }
}

export function readPendingGroupId(directory: string | undefined): string | null {
  const key = preSessionPickerKey(directory)
  if (!key) return null
  try {
    const raw = sessionStorage.getItem(`${PENDING_GROUP_PREFIX}${key}`)
    return raw?.trim() || null
  } catch {
    return null
  }
}

export function writePendingGroupId(directory: string | undefined, groupId: string | null): void {
  const key = preSessionPickerKey(directory)
  if (!key) return
  try {
    if (groupId) sessionStorage.setItem(`${PENDING_GROUP_PREFIX}${key}`, groupId)
    else sessionStorage.removeItem(`${PENDING_GROUP_PREFIX}${key}`)
  } catch {
    /* ignore */
  }
}

export function readPickerAgent(storageKey?: string): string | null {
  if (!storageKey?.trim()) return null
  try {
    const raw = sessionStorage.getItem(`${SESSION_AGENT_PREFIX}${storageKey.trim()}`)
    return raw?.trim() || null
  } catch {
    return null
  }
}

export function writePickerAgent(storageKey: string | undefined, agentName: string | null): void {
  if (!storageKey?.trim()) return
  try {
    const key = `${SESSION_AGENT_PREFIX}${storageKey.trim()}`
    if (agentName?.trim()) sessionStorage.setItem(key, agentName.trim())
    else sessionStorage.removeItem(key)
  } catch {
    /* ignore */
  }
}

export function readSessionPickerGroupId(storageKey?: string): string | null {
  if (!storageKey?.trim()) return null
  try {
    const raw = sessionStorage.getItem(`${SESSION_GROUP_PREFIX}${storageKey.trim()}`)
    return raw?.trim() || null
  } catch {
    return null
  }
}

export function writeSessionPickerGroupId(storageKey: string | undefined, groupId: string | null): void {
  if (!storageKey?.trim()) return
  try {
    const key = `${SESSION_GROUP_PREFIX}${storageKey.trim()}`
    if (groupId?.trim()) sessionStorage.setItem(key, groupId.trim())
    else sessionStorage.removeItem(key)
  } catch {
    /* ignore */
  }
}

/** 会话创建后：把欢迎页上的群组选择迁移到真实 sessionId */
export function migratePickerStateToSession(directory: string | undefined, sessionId: string): void {
  const preKey = preSessionPickerKey(directory)
  if (!preKey || !sessionId.trim()) return
  const mode = readAgentPickerDisplayMode(preKey)
  if (mode && !readAgentPickerDisplayMode(sessionId)) {
    writeAgentPickerDisplayMode(sessionId, mode)
  }
  const pendingGroup = readPendingGroupId(directory)
  if (pendingGroup) {
    writeSessionPickerGroupId(sessionId, pendingGroup)
  }
  if (mode !== "group") {
    const preAgent = readPickerAgent(preKey)
    if (preAgent && !readPickerAgent(sessionId)) {
      writePickerAgent(sessionId, preAgent)
    }
  } else {
    writePickerAgent(sessionId, null)
  }
  clearAgentPickerDisplayMode(preKey)
  writePickerAgent(preKey, null)
  writePendingGroupId(directory, null)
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
