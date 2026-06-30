import type { AgentOption } from "../sespage/SessionMainColumn.types"

/** 会话输入区模式智能体固定顺序 */
const MODE_AGENT_ORDER = ["build", "plan", "ask"] as const

function isAvatarAgent(agent: AgentOption): boolean {
  return Boolean(agent.__avatar)
}

function isModeAgent(agent: AgentOption): boolean {
  return (MODE_AGENT_ORDER as readonly string[]).includes(agent.name)
}

function modeAgentRank(name: string): number {
  const idx = (MODE_AGENT_ORDER as readonly string[]).indexOf(name)
  return idx >= 0 ? idx : MODE_AGENT_ORDER.length
}

/**
 * 会话智能体下拉顺序：Build → Plan → Ask → 应用智能体 → 分身。
 * 各段内保持 API 返回的相对顺序。
 */
export function sortSessionDropdownAgents(agents: AgentOption[]): AgentOption[] {
  const modes: AgentOption[] = []
  const appAgents: AgentOption[] = []
  const avatars: AgentOption[] = []

  for (const agent of agents) {
    if (isAvatarAgent(agent)) avatars.push(agent)
    else if (isModeAgent(agent)) modes.push(agent)
    else appAgents.push(agent)
  }

  modes.sort((a, b) => modeAgentRank(a.name) - modeAgentRank(b.name))

  return [...modes, ...appAgents, ...avatars]
}

/**
 * 按 picker 存储的 name 在 catalog 中查找 AgentOption。
 * 智能体按 name 精确匹配；分身额外支持 avatarDir 别名（本地「立即使用」曾写入目录名）。
 */
export function resolveAgentOptionByPickerName(
  name: string | undefined,
  pool: AgentOption[],
): AgentOption | undefined {
  const trimmed = name?.trim()
  if (!trimmed) return undefined
  for (const agent of pool) {
    if (agent?.name === trimmed) return agent
  }
  for (const agent of pool) {
    if (!agent?.__avatar) continue
    const avatarDir = agent.__avatar.avatarDir?.trim()
    if (avatarDir && avatarDir === trimmed) return agent
  }
  return undefined
}

/** 下拉项展示名：去掉「数字分身」等冗余前缀，避免与分组标题重复。 */
export function sessionAgentDropdownLabel(agent: AgentOption): string {
  let label = (agent.display_name ?? agent.name).trim()
  label = label.replace(/数字分身/g, "").trim()
  label = label.replace(/^[·•\-–—\s]+|[·•\-–—\s]+$/g, "").trim()
  return label || agent.name
}
