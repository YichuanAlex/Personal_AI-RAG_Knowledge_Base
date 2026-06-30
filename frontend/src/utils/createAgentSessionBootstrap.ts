/** BuildAgent — 挂载 agent_create / avatar_create / job_create / skill_create 技能 */
export const BUILD_AGENT = 'build'
export const JOB_CREATE_SKILL = 'job_create'
export const SKILL_CREATE_SKILL = 'skill_create'

export type CreateAssetKind = 'agent' | 'avatar'

export function preSessionAgentStorageKey(directory: string): string {
  return `chatmsg:session-picker-agent:__pre_session__:${directory}`
}

export function preSessionBootstrapSkillsStorageKey(directory: string): string {
  return `chatmsg:session-bootstrap-skills:__pre_session__:${directory}`
}

export function skillNameForCreateKind(kind: CreateAssetKind): string {
  return kind === 'avatar' ? 'avatar_create' : 'agent_create'
}

/** 不依赖 directory 的一次性 pending（避免路径不一致导致读不到） */
export const GLOBAL_BOOTSTRAP_SKILLS_KEY = 'chatmsg:session-bootstrap-skills:__pending__'
export const GLOBAL_BOOTSTRAP_AGENT_KEY = 'chatmsg:session-picker-agent:__pending__'

function parseSkillNames(raw: string | null): string[] {
  if (!raw?.trim()) return []
  return raw.split(',').map((s) => s.trim()).filter(Boolean)
}

/** 写入欢迎页 pre-session 状态：默认 BuildAgent + 创建技能 chip */
export function prepareCreateSession(directory: string, kind: CreateAssetKind): void {
  prepareBootstrapSession(directory, BUILD_AGENT, skillNameForCreateKind(kind))
}

/** 新建自动化：跳转会话并预挂载 job_create 技能与目标智能体/分身 */
export function prepareJobCreateSession(directory: string, agentName: string): void {
  const agent = agentName?.trim() || BUILD_AGENT
  prepareBootstrapSession(directory, agent, JOB_CREATE_SKILL)
}

/** 新建技能：跳转会话并预挂载 skill_create 技能与目标智能体/分身 */
export function prepareSkillCreateSession(directory: string, agentName: string): void {
  const agent = agentName?.trim() || BUILD_AGENT
  prepareBootstrapSession(directory, agent, SKILL_CREATE_SKILL)
}

function prepareBootstrapSession(directory: string, agent: string, skill: string): void {
  try {
    sessionStorage.setItem(GLOBAL_BOOTSTRAP_SKILLS_KEY, skill)
    sessionStorage.setItem(GLOBAL_BOOTSTRAP_AGENT_KEY, agent)
    if (directory) {
      sessionStorage.setItem(preSessionAgentStorageKey(directory), agent)
      sessionStorage.setItem(preSessionBootstrapSkillsStorageKey(directory), skill)
    }
  } catch {
    /* sessionStorage 不可用时忽略 */
  }
}

/** 读取一次性 bootstrap 技能名（不删除，成功注入 chip 后再 clear） */
export function peekBootstrapSkillNames(directory: string): string[] {
  try {
    const fromDir = directory
      ? parseSkillNames(sessionStorage.getItem(preSessionBootstrapSkillsStorageKey(directory)))
      : []
    if (fromDir.length) return fromDir
    return parseSkillNames(sessionStorage.getItem(GLOBAL_BOOTSTRAP_SKILLS_KEY))
  } catch {
    return []
  }
}

export function peekBootstrapAgentName(directory: string): string | null {
  try {
    if (directory) {
      const fromDir = sessionStorage.getItem(preSessionAgentStorageKey(directory))?.trim()
      if (fromDir) return fromDir
    }
    return sessionStorage.getItem(GLOBAL_BOOTSTRAP_AGENT_KEY)?.trim() || null
  } catch {
    return null
  }
}

export function clearBootstrapSkillNames(directory: string): void {
  try {
    sessionStorage.removeItem(GLOBAL_BOOTSTRAP_SKILLS_KEY)
    if (directory) {
      sessionStorage.removeItem(preSessionBootstrapSkillsStorageKey(directory))
    }
  } catch {
    /* ignore */
  }
}

export function clearBootstrapAgentName(directory: string): void {
  try {
    sessionStorage.removeItem(GLOBAL_BOOTSTRAP_AGENT_KEY)
    if (directory) {
      sessionStorage.removeItem(preSessionAgentStorageKey(directory))
    }
  } catch {
    /* ignore */
  }
}

export function clearCreateSessionBootstrap(directory: string): void {
  clearBootstrapSkillNames(directory)
  clearBootstrapAgentName(directory)
}

/** @deprecated 使用 peek + clear；保留供一次性消费场景 */
export function consumeBootstrapSkillNames(directory: string): string[] {
  const names = peekBootstrapSkillNames(directory)
  if (names.length) clearBootstrapSkillNames(directory)
  return names
}
