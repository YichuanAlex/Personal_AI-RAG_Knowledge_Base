export type SkillMessageSegment = {
  text: string
  type?: "skill"
}

const SKILL_HINT_RE = /^[\s\u200b]*请使用技能((?:「[^」]+」)+)(?:[：:]([\s\S]*))?[\s\u200b]*$/
const SKILL_NAME_RE = /「([^」]+)」/g
const LEAKED_SKILL_RE = /▣[\s\u200b]*([\s\S]*?)[\s\u200b]*×/

function isLeakedSkillOnlyMessage(text: string): boolean {
  const name = extractLeakedSkillName(text)
  if (!name) return false
  const residual = text
    .replace(LEAKED_SKILL_RE, "")
    .replace(/\u200b/g, "")
    .replace(/[×x✕]/gi, "")
    .replace(/▣/g, "")
    .trim()
  return residual.length === 0
}

/** 展示前：将误提交的 chip 文本规范为「请使用技能「…」」 */
export function normalizeSkillMessageForDisplay(text: string): string {
  if (!isLeakedSkillOnlyMessage(text)) return text
  const name = extractLeakedSkillName(text)!
  return `请使用技能「${name}」`
}

/** 从误提交的 chip innerText 中提取技能名 */
export function extractLeakedSkillName(text: string): string | null {
  const m = text.trim().match(LEAKED_SKILL_RE)
  if (!m) return null
  const name = m[1].replace(/\s+/g, " ").trim()
  return name || null
}

/** 提交前：chip 未识别时从泄漏文本恢复技能列表 */
export function recoverSkillsFromLeakedText(
  text: string,
  skills: { name: string; trigger?: string; description?: string }[],
): { text: string; skills: { name: string; trigger?: string; description?: string }[] } {
  if (skills.length) return { text, skills }
  const name = extractLeakedSkillName(text)
  if (!name) return { text, skills }
  if (!isLeakedSkillOnlyMessage(text)) return { text, skills }
  return { text: "", skills: [{ name }] }
}

/** 侧边栏 / 顶栏：技能消息标题只保留技能名，去掉 ▣、× 等 chip 残留 */
export function formatSessionTitle(text: string): string {
  const raw = text?.replace(/\u200b/g, "").trim()
  if (!raw) return text ?? ""

  if (isLeakedSkillOnlyMessage(raw)) {
    return extractLeakedSkillName(raw) ?? raw
  }

  const hint = raw.match(SKILL_HINT_RE)
  if (hint) {
    const names = [...hint[1].matchAll(SKILL_NAME_RE)].map((m) => m[1]!)
    const body = hint[2]?.trim()
    if (names.length === 1 && !body) return names[0]!
    if (names.length > 1 && !body) return names.join("、")
    if (names.length === 1 && body) return `${names[0]}：${body}`
    if (names.length > 1 && body) return `${names.join("、")}：${body}`
  }

  if (raw.includes("▣") && raw.includes("×")) {
    const leaked = extractLeakedSkillName(raw)
    if (leaked) return leaked
  }

  return raw.replace(/\s+/g, " ").trim()
}

function skillSegmentsFromNames(names: string[], body?: string): SkillMessageSegment[] {
  const chips: SkillMessageSegment[] = names.map((name) => ({ text: name, type: "skill" as const }))
  const rest = body?.trim()
  if (!rest) return chips
  return [...chips, { text: rest }]
}

/** 将用户消息纯文本拆成技能 chip 段 + 正文 */
export function splitSkillMessageTokens<T extends { text: string; type?: string }>(
  segments: T[],
): Array<{ text: string; type?: T["type"] | "skill" }> {
  return segments.flatMap((seg): Array<{ text: string; type?: T["type"] | "skill" }> => {
    if (seg.type) return [seg]
    const t = seg.text
    if (!t) return [{ text: t }]

    const hint = t.match(SKILL_HINT_RE)
    if (hint) {
      const names = [...hint[1].matchAll(SKILL_NAME_RE)].map((m) => m[1]!)
      if (names.length) return skillSegmentsFromNames(names, hint[2])
    }

    const leakedName = extractLeakedSkillName(t)
    if (leakedName && isLeakedSkillOnlyMessage(t)) {
      return [{ text: leakedName, type: "skill" }]
    }

    return [{ text: t }]
  })
}
