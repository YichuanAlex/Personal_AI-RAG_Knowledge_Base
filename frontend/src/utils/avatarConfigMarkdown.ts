export type AvatarPermission = 'allow' | 'ask' | 'deny'
export type AvatarPublishStatus = 'draft' | 'published'

export interface ResourcePermissionPolicy {
  skills: { inheritAll: boolean; allowList: string[] }
  mcp: { inheritAll: boolean; allowList: string[] }
  a2ui: { inheritAll: boolean; allowList: string[] }
}

export function createDefaultResourcePermissionPolicy(): ResourcePermissionPolicy {
  return {
    skills: { inheritAll: true, allowList: [] },
    mcp: { inheritAll: true, allowList: [] },
    a2ui: { inheritAll: true, allowList: [] },
  }
}

export function normalizeResourcePermissionPolicy(value: unknown): ResourcePermissionPolicy {
  const base = createDefaultResourcePermissionPolicy()
  const record = value && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {}
  for (const kind of ['skills', 'mcp', 'a2ui'] as const) {
    const entry = record[kind]
    if (entry && typeof entry === 'object' && !Array.isArray(entry)) {
      const obj = entry as Record<string, unknown>
      base[kind].inheritAll = obj.inheritAll !== false
      if (Array.isArray(obj.allowList)) {
        base[kind].allowList = obj.allowList.map(item => String(item).trim()).filter(Boolean)
      }
    }
  }
  return base
}

export type AvatarConfigFileKey = 'identity.md' | 'user.md' | 'soul.md' | 'agents.md'

export interface AvatarMarkdownExtensionSection {
  title: string
  content: string
}

/** stock-team 席位 md 与 UI 表单一一对应 */
export interface AvatarParsedConfig {
  code: string
  publishStatus: AvatarPublishStatus
  model: {
    id: string
    maxTokens: string
    temperature: string
  }
  resourceBindings: {
    skills: string[]
    tools: string[]
    mcp: string[]
    a2ui: string[]
    knowledge: string[]
  }
  user: {
    representative: string
    preferences: string
    focusProjects: string
    dislikes: string
  }
  identity: {
    instanceName: string
    description: string
    workIdentity: string
    responsibilities: string
  }
  soul: {
    personality: string
    boundaries: string
  }
  behavior: {
    skillOrchestration: string
    mcpData: string
    workPrinciples: string[]
    answerBoundaries: string[]
    forbiddenBehaviors: string[]
  }
  permissions: {
    defaultPermission: AvatarPermission
    resourcePermissionPolicy: ResourcePermissionPolicy
  }
  extensions: Partial<Record<AvatarConfigFileKey, AvatarMarkdownExtensionSection[]>>
}

export interface AvatarConfigSeed {
  instanceName: string
  description?: string
  ownerName?: string
  scene?: string
  roleDescription?: string
  defaultPermission?: AvatarPermission
  avatarCode?: string
  modelId?: string
  maxTokens?: string
  temperature?: string
  publishStatus?: AvatarPublishStatus
  resourceBindings?: {
    skills: string[]
    tools: string[]
    mcp: string[]
    a2ui: string[]
    knowledge: string[]
  }
  customConfig?: Record<string, unknown> | null
  configFiles?: Record<string, string> | null
}

const STOCK_TEAM_IDENTITY_TITLES = ['分身名称', '工作身份', '职责'] as const
const STOCK_TEAM_USER_TITLES = ['代表用户', '用户偏好', '关注项目', '禁忌/不喜欢的方式'] as const
const STOCK_TEAM_SOUL_TITLES = ['人格', '边界'] as const
const STOCK_TEAM_RULES_TITLES = ['技能编排', 'MCP 与数据', '工作原则', '回答边界', '禁止行为'] as const

function toRecord(value: unknown): Record<string, unknown> {
  return value && typeof value === 'object' && !Array.isArray(value)
    ? (value as Record<string, unknown>)
    : {}
}

function asString(value: unknown, fallback = ''): string {
  return typeof value === 'string' ? value : fallback
}

function optionalString(value: string | null | undefined): string | undefined {
  return value ?? undefined
}

function optionalPermission(value: AvatarPermission | null | undefined): AvatarPermission | undefined {
  return value ?? undefined
}

function asList(value: unknown): string[] {
  if (Array.isArray(value)) {
    return value.map((item) => String(item).trim()).filter(Boolean)
  }
  if (typeof value === 'string') {
    return value
      .split(/\r?\n|、|,/)
      .map((item) => item.replace(/^[-*]\s*/, '').trim())
      .filter(Boolean)
  }
  return []
}

function asPermission(value: unknown, fallback: AvatarPermission = 'ask'): AvatarPermission {
  return value === 'allow' || value === 'deny' || value === 'ask' ? value : fallback
}

function asPublishStatus(value: unknown, fallback: AvatarPublishStatus = 'draft'): AvatarPublishStatus {
  return value === 'draft' || value === 'published' ? value : fallback
}

export function stripFrontmatter(markdown: string): { frontmatter: Record<string, unknown>; body: string } {
  const trimmed = markdown.trimStart()
  if (!trimmed.startsWith('---')) {
    return { frontmatter: {}, body: markdown }
  }
  const endMatch = trimmed.indexOf('\n---', 3)
  if (endMatch === -1) {
    return { frontmatter: {}, body: markdown }
  }
  const yamlBlock = trimmed.slice(3, endMatch)
  const body = trimmed.slice(endMatch + 4).trimStart()
  const frontmatter: Record<string, unknown> = {}
  const lines = yamlBlock.split('\n')
  let currentKey = ''
  let currentMap: Record<string, unknown> | null = null

  for (const line of lines) {
    const trimmedLine = line.trim()
    if (!trimmedLine) continue

    const kvMatch = trimmedLine.match(/^(\w[\w_-]*):\s*(.*)$/)
    if (!kvMatch) {
      const listMatch = trimmedLine.match(/^-\s+(.+)$/)
      if (listMatch && currentKey) {
        const existing = frontmatter[currentKey]
        if (Array.isArray(existing)) {
          existing.push(listMatch[1])
        } else if (currentMap) {
          // skip
        }
      }
      const nestedKvMatch = trimmedLine.match(/^(\w[\w_-]*):\s*(.*)$/)
      if (nestedKvMatch && currentMap) {
        const rawVal = nestedKvMatch[2].trim()
        currentMap[nestedKvMatch[1]] = parseYamlValue(rawVal)
      }
      continue
    }

    currentKey = kvMatch[1]
    const rawVal = kvMatch[2].trim()
    if (rawVal === '' || rawVal.startsWith('\n')) {
      if (line.includes(':') && trimmedLine.endsWith(':')) {
        currentMap = {} as Record<string, unknown>
        frontmatter[currentKey] = currentMap
      } else {
        frontmatter[currentKey] = ''
        currentMap = null
      }
    } else {
      frontmatter[currentKey] = parseYamlValue(rawVal)
      currentMap = null
    }
  }
  return { frontmatter, body }
}

function parseYamlValue(raw: string): unknown {
  if (raw === '[]') return []
  if (raw.startsWith('"') && raw.endsWith('"')) return raw.slice(1, -1)
  if (raw.startsWith("'") && raw.endsWith("'")) return raw.slice(1, -1)
  if (raw === 'true') return true
  if (raw === 'false') return false
  if (raw === 'null' || raw === '') return null
  return raw
}

function yamlValue(value: unknown): string {
  if (value === null || value === undefined) return ''
  const str = String(value)
  if (str === '' || str.includes(':') || str.includes('#') || str.includes('"') || str.includes("'") || str.includes('\n')) {
    return `"${str.replace(/"/g, '\\"')}"`
  }
  return str
}

export function buildFrontmatterYAML(data: Record<string, unknown>): string {
  const lines: string[] = ['---']
  for (const [key, val] of Object.entries(data)) {
    if (val && typeof val === 'object' && !Array.isArray(val)) {
      lines.push(`${key}:`)
      for (const [subKey, subVal] of Object.entries(val as Record<string, unknown>)) {
        lines.push(`  ${subKey}: ${yamlValue(subVal)}`)
      }
    } else if (Array.isArray(val)) {
      if (val.length === 0) {
        lines.push(`${key}: []`)
      } else {
        lines.push(`${key}:`)
        for (const item of val) {
          lines.push(`  - ${yamlValue(item)}`)
        }
      }
    } else {
      lines.push(`${key}: ${yamlValue(val)}`)
    }
  }
  lines.push('---')
  return lines.join('\n') + '\n'
}

function parseFields(markdown: string): Record<string, string> {
  const fields: Record<string, string> = {}
  const lines = markdown.split(/\r?\n/)
  let currentKey = ''

  for (const rawLine of lines) {
    const line = rawLine.trim()
    if (!line || line.startsWith('#')) continue

    const fieldMatch = line.match(/^[-*]?\s*([^:：]+)\s*[:：]\s*(.*)$/)
    if (fieldMatch) {
      currentKey = fieldMatch[1].trim()
      fields[currentKey] = fieldMatch[2].trim()
      continue
    }

    if (currentKey && /^[-*]\s+/.test(line)) {
      const nextValue = line.replace(/^[-*]\s+/, '').trim()
      fields[currentKey] = fields[currentKey]
        ? `${fields[currentKey]}\n${nextValue}`
        : nextValue
    }
  }

  return fields
}

function parseMarkdownSections(markdown: string): AvatarMarkdownExtensionSection[] {
  const sections: AvatarMarkdownExtensionSection[] = []
  const lines = markdown.split(/\r?\n/)
  type CurrentSection = { title: string; lines: string[] }
  let current: CurrentSection | null = null
  const pushCurrent = (section: CurrentSection) => {
    sections.push({ title: section.title, content: section.lines.join('\n').trim() })
  }

  lines.forEach((rawLine) => {
    const sectionMatch = rawLine.match(/^##\s+(.+?)\s*$/)
    if (sectionMatch) {
      if (current) {
        pushCurrent(current)
      }
      current = { title: sectionMatch[1].trim(), lines: [] }
      return
    }

    if (current) current.lines.push(rawLine)
  })

  if (current) {
    pushCurrent(current)
  }

  return sections
}

function sectionMap(markdown: string): Record<string, string> {
  return Object.fromEntries(parseMarkdownSections(markdown).map((section) => [section.title, section.content]))
}

function extensionSections(markdown: string, knownTitles: readonly string[]): AvatarMarkdownExtensionSection[] {
  const knownSet = new Set<string>(knownTitles)
  return parseMarkdownSections(markdown).filter((section) => !knownSet.has(section.title))
}

const IDENTITY_DESCRIPTION_TITLES = new Set(['描述', '实例描述'])

function hasIdentityDescriptionSection(sections: AvatarMarkdownExtensionSection[]): boolean {
  return sections.some((section) => IDENTITY_DESCRIPTION_TITLES.has(section.title))
}

function mergeIdentityExtensions(
  identityBody: string,
  frontmatterDescription: string,
  fallbackExtensions: AvatarMarkdownExtensionSection[] = [],
): AvatarMarkdownExtensionSection[] {
  const fromBody = extensionSections(identityBody, STOCK_TEAM_IDENTITY_TITLES)
  const merged = fromBody.length > 0 ? [...fromBody] : [...fallbackExtensions]
  if (frontmatterDescription.trim() && !hasIdentityDescriptionSection(merged)) {
    merged.unshift({ title: '描述', content: frontmatterDescription.trim() })
  }
  return merged
}

export function readIdentityDescriptionExtension(parsed: AvatarParsedConfig): string {
  const sections = parsed.extensions['identity.md'] || []
  const hit = sections.find((section) => IDENTITY_DESCRIPTION_TITLES.has(section.title))
  return hit?.content.trim() || ''
}

function listFromSection(content: string): string[] {
  const bulletItems = content
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter((line) => /^[-*]\s+/.test(line))
    .map((line) => line.replace(/^[-*]\s+/, '').trim())
    .filter(Boolean)

  if (bulletItems.length > 0) return bulletItems

  return content
    .split(/\r?\n|、|,/)
    .map((item) => item.replace(/^[-*]\s*/, '').trim())
    .filter(Boolean)
}

function textFromSection(content: string): string {
  const fields = parseFields(content)
  return fields['默认行为'] || fields['处理方式'] || content.trim()
}

function listSection(title: string, items: string[]): string {
  if (items.length === 0) {
    return `## ${title}\n- `.trim()
  }
  return `## ${title}\n${items.map((item) => `- ${item}`).join('\n')}`.trim()
}

function textSection(title: string, content: string): string {
  return `## ${title}\n${content}`.trim()
}

function appendExtensions(
  fileKey: AvatarConfigFileKey,
  markdown: string,
  parsed: AvatarParsedConfig,
  knownTitles: readonly string[]
): string {
  const knownSet = new Set<string>(knownTitles)
  const extensions = (parsed.extensions[fileKey] || []).filter((section) => !knownSet.has(section.title))
  if (extensions.length === 0) return markdown
  const extensionMarkdown = extensions
    .map((section) => `## ${section.title}\n${section.content}`.trim())
    .join('\n\n')
  return `${markdown.trimEnd()}\n\n${extensionMarkdown}\n`
}

function parseResponsibilities(sections: Record<string, string>, fallback: string): string {
  return textFromSection(sections['职责'] || '') || fallback
}

function parsePersonality(sections: Record<string, string>, fallback: string): string {
  return textFromSection(sections['人格'] || '') || fallback
}

function parseBoundaries(sections: Record<string, string>, fallback: string): string {
  return textFromSection(sections['边界'] || '') || fallback
}

function parseSkillOrchestration(sections: Record<string, string>, fallback: string): string {
  return (sections['技能编排'] || '').trim() || fallback
}

export function syncAgentMdIdentityBody(agentMd: string, identityMd: string): string {
  if (!identityMd.trim()) return agentMd
  const identityBody = stripFrontmatter(identityMd).body.trim()
  if (!agentMd.trim()) return identityMd

  const trimmed = agentMd.trimStart()
  if (!trimmed.startsWith('---')) {
    return identityBody ? `${identityBody}\n` : agentMd
  }
  const endMatch = trimmed.indexOf('\n---', 3)
  if (endMatch === -1) return agentMd
  const prefix = trimmed.slice(0, endMatch + 4)
  return `${prefix}\n${identityBody}\n`
}

export function createDefaultParsedConfig(seed: AvatarConfigSeed): AvatarParsedConfig {
  const customConfig = toRecord(seed.customConfig)
  const identity = toRecord(customConfig.identity)
  const behavior = toRecord(customConfig.behavior)

  const workIdentity = asString(identity.workIdentity, seed.roleDescription || seed.description || seed.instanceName)
  const responsibilities = asString(
    identity.responsibilities,
    asString(customConfig.roleDescription, seed.roleDescription || seed.description || ''),
  )

  return {
    code: seed.avatarCode || '',
    publishStatus: seed.publishStatus || 'draft',
    model: {
      id: seed.modelId || '',
      maxTokens: seed.maxTokens || '',
      temperature: seed.temperature || '0.7',
    },
    resourceBindings: seed.resourceBindings || { skills: [], tools: [], mcp: [], a2ui: [], knowledge: [] },
    user: {
      representative: seed.ownerName || '当前登录用户',
      preferences: asString(identity.userPreferences, ''),
      focusProjects: asString(identity.focusProjects, ''),
      dislikes: asString(identity.dislikes, ''),
    },
    identity: {
      instanceName: seed.instanceName,
      description: '',
      workIdentity,
      responsibilities,
    },
    soul: {
      personality: asString(identity.personality ?? identity.personalityTraits, '冷静、数据驱动，保持边界感并尊重用户最终判断。'),
      boundaries: asString(identity.boundaries, '- 明确职责范围，不越席替代其他角色'),
    },
    behavior: {
      skillOrchestration: asString(behavior.skillOrchestration ?? behavior.toolOrchestration, ''),
      mcpData: asString(behavior.mcpData, ''),
      workPrinciples: asList(behavior.workPrinciples).length > 0
        ? asList(behavior.workPrinciples)
        : ['先明确任务边界，再给出结构化结论'],
      answerBoundaries: asList(behavior.answerBoundaries).length > 0
        ? asList(behavior.answerBoundaries)
        : ['引用信息时注明来源', '遇到超出能力范围的问题时主动说明'],
      forbiddenBehaviors: asList(behavior.forbiddenBehaviors).length > 0
        ? asList(behavior.forbiddenBehaviors)
        : ['不代替最终业务判断', '不编造事实'],
    },
    permissions: {
      defaultPermission: asPermission(customConfig.defaultPermission, asPermission(seed.defaultPermission)),
      resourcePermissionPolicy: normalizeResourcePermissionPolicy(customConfig),
    },
    extensions: seed.description?.trim()
      ? { 'identity.md': [{ title: '描述', content: seed.description.trim() }] }
      : {},
  }
}

export function buildConfigFiles(parsed: AvatarParsedConfig): Record<AvatarConfigFileKey, string> {
  const identityBody = `${[
    textSection('分身名称', parsed.identity.instanceName),
    textSection('工作身份', parsed.identity.workIdentity),
    textSection('职责', parsed.identity.responsibilities),
  ].join('\n\n')}\n`

  const userMarkdown = `# user.md - 用户画像\n\n${[
    textSection('代表用户', parsed.user.representative),
    textSection('用户偏好', parsed.user.preferences),
    textSection('关注项目', parsed.user.focusProjects),
    textSection('禁忌/不喜欢的方式', parsed.user.dislikes),
  ].join('\n\n')}\n`

  const soulMarkdown = `# soul.md - 灵魂文件\n\n${[
    textSection('人格', parsed.soul.personality),
    textSection('边界', parsed.soul.boundaries),
  ].join('\n\n')}\n`

  const rulesSections: string[] = []
  if (parsed.behavior.skillOrchestration.trim()) {
    rulesSections.push(textSection('技能编排', parsed.behavior.skillOrchestration.trim()))
  }
  if (parsed.behavior.mcpData.trim()) {
    rulesSections.push(textSection('MCP 与数据', parsed.behavior.mcpData.trim()))
  }
  rulesSections.push(
    listSection('工作原则', parsed.behavior.workPrinciples),
    listSection('回答边界', parsed.behavior.answerBoundaries),
    listSection('禁止行为', parsed.behavior.forbiddenBehaviors),
  )
  const agentsMarkdown = `# rules.md - 行为准则\n\n${rulesSections.join('\n\n')}\n`

  return {
    'identity.md': appendExtensions('identity.md', identityBody, parsed, STOCK_TEAM_IDENTITY_TITLES),
    'user.md': appendExtensions('user.md', userMarkdown, parsed, STOCK_TEAM_USER_TITLES),
    'soul.md': appendExtensions('soul.md', soulMarkdown, parsed, STOCK_TEAM_SOUL_TITLES),
    'agents.md': appendExtensions('agents.md', agentsMarkdown, parsed, STOCK_TEAM_RULES_TITLES),
  }
}

export function parseConfigFiles(files: Partial<Record<string, string>>, fallback: AvatarParsedConfig): AvatarParsedConfig {
  const identityRaw = files['identity.md'] || ''
  const { frontmatter: identityFm, body: identityBody } = stripFrontmatter(identityRaw)
  const userMarkdown = files['user.md'] || ''
  const soulMarkdown = files['soul.md'] || ''
  const agentsMarkdown = files['agents.md'] || files['rules.md'] || ''

  const fmModel = toRecord(identityFm.model)
  const fmPermissions = toRecord(identityFm.permissions)
  const fmBindings = toRecord(identityFm.resourceBindings)

  const identity = parseFields(identityBody)
  const identitySections = sectionMap(identityBody)
  const user = parseFields(userMarkdown)
  const userSections = sectionMap(userMarkdown)
  const soul = parseFields(soulMarkdown)
  const soulSections = sectionMap(soulMarkdown)
  const agents = parseFields(agentsMarkdown)
  const agentSections = sectionMap(agentsMarkdown)

  const frontmatterDescription = asString(identityFm.description, '')

  return {
    code: asString(identityFm.code, fallback.code),
    publishStatus: asPublishStatus(identityFm.publishStatus, fallback.publishStatus),
    model: {
      id: asString(fmModel.id ?? identityFm.model, fallback.model.id),
      maxTokens: asString(fmModel.maxTokens ?? identityFm.steps, fallback.model.maxTokens),
      temperature: asString(fmModel.temperature, fallback.model.temperature),
    },
    resourceBindings: {
      skills: asList(fmBindings.skills).length > 0 ? asList(fmBindings.skills) : fallback.resourceBindings.skills,
      tools: asList(fmBindings.tools).length > 0 ? asList(fmBindings.tools) : fallback.resourceBindings.tools,
      mcp: asList(fmBindings.mcp).length > 0 ? asList(fmBindings.mcp) : fallback.resourceBindings.mcp,
      a2ui: asList(fmBindings.a2ui).length > 0 ? asList(fmBindings.a2ui) : fallback.resourceBindings.a2ui,
      knowledge: asList(fmBindings.knowledge).length > 0 ? asList(fmBindings.knowledge) : fallback.resourceBindings.knowledge,
    },
    user: {
      representative: textFromSection(userSections['代表用户'] || user['代表用户'] || '') || fallback.user.representative,
      preferences: textFromSection(userSections['用户偏好'] || user['用户偏好'] || '') || fallback.user.preferences,
      focusProjects: textFromSection(userSections['关注项目'] || user['关注项目'] || '') || fallback.user.focusProjects,
      dislikes: textFromSection(userSections['禁忌/不喜欢的方式'] || user['禁忌/不喜欢的方式'] || '') || fallback.user.dislikes,
    },
    identity: {
      instanceName: textFromSection(identitySections['分身名称'] || identity['分身名称'] || '') || fallback.identity.instanceName,
      description: '',
      workIdentity: textFromSection(identitySections['工作身份'] || identity['工作身份'] || '') || fallback.identity.workIdentity,
      responsibilities: parseResponsibilities(identitySections, fallback.identity.responsibilities),
    },
    soul: {
      personality: parsePersonality(soulSections, fallback.soul.personality),
      boundaries: parseBoundaries(soulSections, fallback.soul.boundaries),
    },
    behavior: {
      skillOrchestration: parseSkillOrchestration(agentSections, fallback.behavior.skillOrchestration),
      mcpData: (agentSections['MCP 与数据'] || agents['MCP 与数据'] || '').trim() || fallback.behavior.mcpData,
      workPrinciples: listFromSection(agentSections['工作原则'] || agents['工作原则'] || '').length > 0
        ? listFromSection(agentSections['工作原则'] || agents['工作原则'] || '')
        : fallback.behavior.workPrinciples,
      answerBoundaries: listFromSection(agentSections['回答边界'] || agents['回答边界'] || '').length > 0
        ? listFromSection(agentSections['回答边界'] || agents['回答边界'] || '')
        : fallback.behavior.answerBoundaries,
      forbiddenBehaviors: listFromSection(agentSections['禁止行为'] || agents['禁止行为'] || '').length > 0
        ? listFromSection(agentSections['禁止行为'] || agents['禁止行为'] || '')
        : fallback.behavior.forbiddenBehaviors,
    },
    permissions: {
      defaultPermission: asPermission(fmPermissions.default, fallback.permissions.defaultPermission),
      resourcePermissionPolicy: fallback.permissions.resourcePermissionPolicy,
    },
    extensions: {
      'identity.md': mergeIdentityExtensions(
        identityBody,
        frontmatterDescription,
        fallback.extensions['identity.md'] || [],
      ),
      'user.md': extensionSections(userMarkdown, STOCK_TEAM_USER_TITLES),
      'soul.md': extensionSections(soulMarkdown, STOCK_TEAM_SOUL_TITLES),
      'agents.md': extensionSections(agentsMarkdown, STOCK_TEAM_RULES_TITLES),
    },
  }
}

export function createConfigBundle(seed: AvatarConfigSeed): { files: Record<AvatarConfigFileKey, string>; parsed: AvatarParsedConfig } {
  const fallback = createDefaultParsedConfig(seed)
  const files = {
    ...buildConfigFiles(fallback),
    ...(seed.configFiles as Partial<Record<AvatarConfigFileKey, string>> || {}),
  }
  return {
    files,
    parsed: parseConfigFiles(files, fallback),
  }
}

export function hasPersistedConfigFiles(configFiles?: Record<string, string> | null): boolean {
  if (!configFiles) return false
  return Object.values(configFiles).some((value) => String(value || '').trim().length > 0)
}
