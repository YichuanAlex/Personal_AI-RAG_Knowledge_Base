import type { AgentSkillItem } from "../session/SkillSessionApi"

export function filterSkills(items: AgentSkillItem[], query: string): AgentSkillItem[] {
  const q = query.trim().toLowerCase()
  if (!q) return items
  return items.filter((item) => {
    const name = item.name.toLowerCase()
    const desc = (item.description ?? "").toLowerCase()
    const category = (item.category ?? "").toLowerCase()
    return name.includes(q) || desc.includes(q) || category.includes(q)
  })
}

/** 技能列表项左侧圆形标识（首字母） */
export function skillInitial(name: string): string {
  const trimmed = name.trim()
  if (!trimmed) return "?"
  const first = trimmed.replace(/^[^a-zA-Z0-9\u4e00-\u9fff]+/, "").charAt(0)
  return (first || trimmed.charAt(0)).toUpperCase()
}

export function skillAccentHue(name: string): number {
  let hash = 0
  for (let i = 0; i < name.length; i++) {
    hash = name.charCodeAt(i) + ((hash << 5) - hash)
  }
  return Math.abs(hash) % 360
}

function buildSkillsPrefix(skills: AgentSkillItem[]): string {
  const withTrigger = skills.filter((s) => s.trigger)
  const withoutTrigger = skills.filter((s) => !s.trigger)
  const parts: string[] = []
  for (const skill of withTrigger) {
    const trigger = skill.trigger!
    parts.push(trigger.startsWith("/") ? trigger : `/${trigger}`)
  }
  if (withoutTrigger.length === 1) {
    parts.push(`请使用技能「${withoutTrigger[0]!.name}」`)
  } else if (withoutTrigger.length > 1) {
    parts.push(`请使用技能「${withoutTrigger.map((s) => s.name).join("」「")}」`)
  }
  return parts.join(" ")
}

export function applySelectedSkillsToPrompt(text: string, skills: AgentSkillItem[]): string {
  const body = text.trim()
  if (!skills.length) return body
  const prefix = buildSkillsPrefix(skills)
  if (!prefix) return body
  if (!body) return prefix
  const needsColon = skills.some((s) => !s.trigger) && skills.every((s) => !s.trigger)
  return needsColon ? `${prefix}：${body}` : `${prefix} ${body}`
}

export function applySelectedSkillToPrompt(text: string, skill: AgentSkillItem | null): string {
  return applySelectedSkillsToPrompt(text, skill ? [skill] : [])
}
