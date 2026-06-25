export type AgentPickerDisplayMode = "agent" | "group"

const STORAGE_PREFIX = "chatmsg:agent-picker-display:"
const PENDING_GROUP_PREFIX = "chatmsg:pending-group-id:"
const SESSION_AGENT_PREFIX = "chatmsg:session-picker-agent:"
const SESSION_MODEL_PREFIX = "chatmsg:session-picker-model:"
const SESSION_GROUP_PREFIX = "chatmsg:session-picker-group-id:"
const SESSION_GROUP_LABEL_PREFIX = "chatmsg:session-picker-group-label:"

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

export function readPickerModel(storageKey?: string): { modelID: string; providerID: string } | null {
  if (!storageKey?.trim()) return null
  try {
    const raw = sessionStorage.getItem(`${SESSION_MODEL_PREFIX}${storageKey.trim()}`)
    if (!raw) return null
    const parsed = JSON.parse(raw) as { modelID?: string; providerID?: string }
    if (parsed?.modelID && parsed?.providerID) {
      return { modelID: parsed.modelID, providerID: parsed.providerID }
    }
    return null
  } catch {
    return null
  }
}

export function writePickerModel(storageKey: string | undefined, model: { modelID: string; providerID: string } | null): void {
  if (!storageKey?.trim()) return
  try {
    const key = `${SESSION_MODEL_PREFIX}${storageKey.trim()}`
    if (model?.modelID && model?.providerID) {
      sessionStorage.setItem(key, JSON.stringify({ modelID: model.modelID, providerID: model.providerID }))
    } else {
      sessionStorage.removeItem(key)
    }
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

export function readSessionPickerGroupLabel(storageKey?: string): string | null {
  if (!storageKey?.trim()) return null
  try {
    const raw = sessionStorage.getItem(`${SESSION_GROUP_LABEL_PREFIX}${storageKey.trim()}`)
    return raw?.trim() || null
  } catch {
    return null
  }
}

export function writeSessionPickerGroupLabel(storageKey: string | undefined, label: string | null): void {
  if (!storageKey?.trim()) return
  try {
    const key = `${SESSION_GROUP_LABEL_PREFIX}${storageKey.trim()}`
    if (label?.trim()) sessionStorage.setItem(key, label.trim())
    else sessionStorage.removeItem(key)
  } catch {
    /* ignore */
  }
}

/** 会话创建后：把欢迎页上的群组选择和模型选择复制到真实 sessionId（不清欢迎页 storage，避免发送等待期间底部闪回 agent 名） */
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
    const preLabel = readSessionPickerGroupLabel(preKey)
    if (preLabel) writeSessionPickerGroupLabel(sessionId, preLabel)
  }
  if (mode !== "group") {
    const preAgent = readPickerAgent(preKey)
    if (preAgent && !readPickerAgent(sessionId)) {
      writePickerAgent(sessionId, preAgent)
    }
  } else {
    writePickerAgent(sessionId, null)
  }
  // 迁移模型选择：与 agent 同样从 pre-session 复制到真实 sessionId
  const preModel = readPickerModel(preKey)
  if (preModel && !readPickerModel(sessionId)) {
    writePickerModel(sessionId, preModel)
  }
}

/** 进入真实会话页或离开欢迎页后清理欢迎页 picker 缓存 */
export function clearPreSessionPickerState(directory: string | undefined): void {
  const preKey = preSessionPickerKey(directory)
  if (!preKey) return
  clearAgentPickerDisplayMode(preKey)
  writePickerAgent(preKey, null)
  writePickerModel(preKey, null)
  writeSessionPickerGroupLabel(preKey, null)
  writePendingGroupId(directory, null)
}

/** 底部智能体触发器文案：群组模式只显示群组名，绝不回退到单 agent 名 */
export function resolveAgentPickerTriggerLabel(input: {
  displayMode: AgentPickerDisplayMode
  groupDisplayName?: string
  agentDisplayName: string
}): string {
  if (input.displayMode === "group") {
    return input.groupDisplayName?.trim() || "群组会商"
  }
  return input.agentDisplayName
}
