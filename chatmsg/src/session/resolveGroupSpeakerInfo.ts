/** 群组席位 / agent 名 → 展示名与头像（匹配 seat-{id} 分身） */
export interface SpeakerAgentLike {
  name: string
  display_name?: string
  __avatar?: {
    instanceId?: string
    instanceName?: string
    avatarUrl?: string
    avatarDir?: string
  }
}

export interface ResolvedSpeakerInfo {
  displayName: string
  avatarUrl?: string
}

/** 群组席位 / 总管内部 id → 中文展示名（catalog 未就绪时兜底） */
const KNOWN_SPEAKER_LABELS: Record<string, string> = {
  stkhds: "操盘总管",
  mdtms: "MDT秘书",
  emolin: "情绪主线席",
  ldrone: "龙头研判席",
  lngtwo: "补涨策略席",
  fundfl: "资金验真席",
  riskct: "风控排雷席",
}

export function knownSpeakerDisplayName(rawName: string): string | undefined {
  if (!rawName) return undefined
  return KNOWN_SPEAKER_LABELS[rawName] ?? KNOWN_SPEAKER_LABELS[rawName.replace(/^seat-/, "")]
}

export interface GroupMemberProfile {
  id: string
  role?: string
  displayName?: string
  avatarUrl?: string
  instanceId?: string
  /** 席位 effective hidden（席位 hidden 覆盖实体 hidden）；true=不在圆桌展示 */
  hidden?: boolean
}

export function groupMembersToSpeakerAgents(members: GroupMemberProfile[]): SpeakerAgentLike[] {
  const agents: SpeakerAgentLike[] = []
  for (const m of members) {
    if (m.hidden) continue  // effective hidden=true 的席位不进圆桌发言列表
    const instanceId = m.instanceId ?? `seat-${m.id}`
    const entry: SpeakerAgentLike = {
      name: m.id,
      display_name: m.displayName ?? m.role,
      __avatar: {
        instanceId,
        instanceName: m.displayName,
        avatarUrl: m.avatarUrl,
        avatarDir: m.id,
      },
    }
    agents.push(entry)
    if (instanceId !== m.id) {
      agents.push({ ...entry, name: instanceId })
    }
  }
  return agents
}

export function resolveGroupSpeakerInfo(
  rawName: string,
  agents: SpeakerAgentLike[],
): ResolvedSpeakerInfo | null {
  if (!rawName) return null

  const direct = agents.find((a) => a.name === rawName)
  if (direct) {
    return {
      displayName: direct.display_name ?? direct.__avatar?.instanceName ?? direct.name,
      avatarUrl: direct.__avatar?.avatarUrl,
    }
  }

  const seat = agents.find((a) => a.name === `seat-${rawName}`)
  if (seat) {
    return {
      displayName: seat.display_name ?? seat.__avatar?.instanceName ?? rawName,
      avatarUrl: seat.__avatar?.avatarUrl,
    }
  }

  const byInstance = agents.find((a) => a.__avatar?.instanceId === rawName)
  if (byInstance) {
    return {
      displayName: byInstance.display_name ?? byInstance.__avatar?.instanceName ?? rawName,
      avatarUrl: byInstance.__avatar?.avatarUrl,
    }
  }

  if (rawName.startsWith("seat-")) {
    const seatId = rawName.slice("seat-".length)
    const bySeatId = agents.find((a) => a.name === seatId || a.__avatar?.avatarDir === seatId)
    if (bySeatId) {
      return {
        displayName: bySeatId.display_name ?? bySeatId.__avatar?.instanceName ?? seatId,
        avatarUrl: bySeatId.__avatar?.avatarUrl,
      }
    }
  }

  const byDir = agents.find((a) => a.__avatar?.avatarDir === rawName)
  if (byDir) {
    return {
      displayName: byDir.display_name ?? byDir.__avatar?.instanceName ?? rawName,
      avatarUrl: byDir.__avatar?.avatarUrl,
    }
  }

  const fallback = knownSpeakerDisplayName(rawName)
  if (fallback) {
    return { displayName: fallback }
  }

  return null
}
