import type { AvatarParsedConfig, AvatarPermission } from '@/utils/avatarConfigMarkdown'
import {
  buildConfigFiles,
  createDefaultParsedConfig,
  parseConfigFiles,
  syncAgentMdIdentityBody,
} from '@/utils/avatarConfigMarkdown'

export type ConfigTabKey = 'identity' | 'userProfile' | 'soul' | 'behavior'

export const TAB_FILE_KEY: Record<ConfigTabKey, 'identity.md' | 'user.md' | 'soul.md' | 'agents.md'> = {
  identity: 'identity.md',
  userProfile: 'user.md',
  soul: 'soul.md',
  behavior: 'agents.md',
}

export const LOCAL_PERSON_FILE_KEY: Record<'user.md' | 'soul.md' | 'agents.md', string> = {
  'user.md': 'person/user.md',
  'soul.md': 'person/soul.md',
  'agents.md': 'person/rules.md',
}

export interface ResourcePolicyBlock {
  allow: string[]
  deny: string[]
  ask: string[]
}

export interface AgentBasicForm {
  displayName: string
  description: string
  mode: string
  version: string
  welcomeMessage: string
  promptBody: string
  tools: ResourcePolicyBlock
  skills: ResourcePolicyBlock
  mcp: ResourcePolicyBlock
  a2ui: ResourcePolicyBlock
}

export interface AvatarConfigForm {
  instanceName: string
  avatarCode: string
  displayName: string
  description: string
  workIdentity: string
  responsibilities: string
  modelId: string
  maxTokens: string
  defaultPermission: AvatarPermission
  representative: string
  userPreferences: string
  focusProjects: string
  dislikes: string
  personality: string
  boundaries: string
  skillOrchestration: string
  mcpData: string
  workPrinciples: string[]
  answerBoundaries: string[]
  forbiddenBehaviors: string[]
}

export interface FrontmatterEnvelope {
  format: 'yaml' | 'json' | 'none'
  raw: string
  data: Record<string, unknown>
  body: string
}

const EMPTY_POLICY: ResourcePolicyBlock = { allow: [], deny: [], ask: [] }

export function splitFrontmatterEnvelope(raw: string): FrontmatterEnvelope {
  const trimmed = raw.trimStart()
  if (!trimmed.startsWith('---')) {
    return { format: 'none', raw: '', data: {}, body: raw }
  }
  const end = trimmed.indexOf('\n---', 3)
  if (end < 0) {
    return { format: 'none', raw: '', data: {}, body: raw }
  }
  const block = trimmed.slice(3, end).trim()
  const body = trimmed.slice(end + 4).replace(/^\n/, '')
  const format: FrontmatterEnvelope['format'] = block.startsWith('{') ? 'json' : 'yaml'
  let data: Record<string, unknown> = {}
  try {
    if (format === 'json') {
      data = JSON.parse(block) as Record<string, unknown>
    } else {
      data = parseSimpleYamlMap(block)
    }
  } catch {
    data = {}
  }
  return { format, raw: block, data, body }
}

function parseSimpleYamlMap(text: string): Record<string, unknown> {
  const result: Record<string, unknown> = {}
  let currentKey = ''
  let currentObj: Record<string, unknown> | null = null

  for (const line of text.split('\n')) {
    const trimmed = line.trim()
    if (!trimmed || trimmed.startsWith('#')) continue

    const topMatch = trimmed.match(/^([\w.-]+):\s*(.*)$/)
    if (topMatch && !line.startsWith('  ')) {
      currentKey = topMatch[1]
      const rawVal = topMatch[2].trim()
      if (rawVal === '' || rawVal === null) {
        currentObj = {}
        result[currentKey] = currentObj
      } else if (rawVal === '[]') {
        result[currentKey] = []
        currentObj = null
      } else {
        result[currentKey] = parseScalar(rawVal)
        currentObj = null
      }
      continue
    }

    const nestedMatch = line.match(/^\s{2}([\w.-]+):\s*(.*)$/)
    if (nestedMatch && currentObj) {
      const val = nestedMatch[2].trim()
      if (val === '[]') {
        currentObj[nestedMatch[1]] = []
      } else if (val.startsWith('[') && val.endsWith(']')) {
        currentObj[nestedMatch[1]] = parseInlineList(val)
      } else {
        currentObj[nestedMatch[1]] = parseScalar(val)
      }
      continue
    }

    const listMatch = line.match(/^\s{2}-\s+(.+)$/)
    if (listMatch && currentKey && result[currentKey] instanceof Array) {
      (result[currentKey] as unknown[]).push(parseScalar(listMatch[1].trim()))
    }
  }
  return result
}

function parseInlineList(raw: string): string[] {
  const inner = raw.slice(1, -1).trim()
  if (!inner) return []
  return inner.split(',').map(item => String(parseScalar(item.trim()))).filter(Boolean)
}

function parseScalar(raw: string): unknown {
  if (raw === 'true') return true
  if (raw === 'false') return false
  if (raw === 'null') return null
  if ((raw.startsWith('"') && raw.endsWith('"')) || (raw.startsWith("'") && raw.endsWith("'"))) {
    return raw.slice(1, -1)
  }
  if (raw.startsWith('[') && raw.endsWith(']')) return parseInlineList(raw)
  return raw
}

function quoteYaml(value: string): string {
  if (!value || /[:#\n"'[\]{}]|^\s|\s$/.test(value)) {
    return `"${value.replace(/\\/g, '\\\\').replace(/"/g, '\\"')}"`
  }
  return value
}

function renderPolicyYaml(key: string, policy: ResourcePolicyBlock): string[] {
  return [
    `${key}:`,
    `  allow: ${renderListValue(policy.allow)}`,
    `  deny: ${renderListValue(policy.deny)}`,
    `  ask: ${renderListValue(policy.ask)}`,
  ]
}

function renderListValue(items: string[]): string {
  if (items.length === 0) return '[]'
  if (items.length === 1) return `[${quoteYaml(items[0])}]`
  return `[${items.map(item => quoteYaml(item)).join(', ')}]`
}

function renderPolicyJson(policy: ResourcePolicyBlock): Record<string, string[]> {
  return {
    allow: [...policy.allow],
    deny: [...policy.deny],
    ask: [...policy.ask],
  }
}

export function patchAgentFrontmatter(
  envelope: FrontmatterEnvelope,
  form: Partial<AgentBasicForm> & Partial<AvatarConfigForm>,
): string {
  if (envelope.format === 'json') {
    const next = { ...envelope.data }
    if (form.displayName != null) next.display_name = form.displayName
    if (form.description != null) next.description = form.description
    if (form.mode != null) next.mode = form.mode
    if (form.version != null) next.version = form.version
    if (form.welcomeMessage != null) next.welcome_message = form.welcomeMessage
    if (form.modelId != null) next.model = form.modelId
    if (form.maxTokens != null && form.maxTokens.trim()) next.steps = Number(form.maxTokens) || form.maxTokens
    if (form.instanceName != null) next.instance_name = form.instanceName
    for (const key of ['tools', 'skills', 'mcp', 'a2ui'] as const) {
      if (form[key]) next[key] = renderPolicyJson(form[key]!)
    }
    return `---\n${JSON.stringify(next, null, 2)}\n---\n\n`
  }

  const lines = envelope.raw ? envelope.raw.split('\n') : []
  const setField = (key: string, value: string | undefined) => {
    if (value == null) return
    const idx = lines.findIndex(line => line.trim().startsWith(`${key}:`))
    const rendered = `${key}: ${value.trim() ? quoteYaml(value.trim()) : '""'}`
    if (idx >= 0) lines[idx] = rendered
    else lines.push(rendered)
  }

  setField('display_name', form.displayName)
  setField('description', form.description)
  setField('mode', form.mode)
  setField('version', form.version)
  setField('welcome_message', form.welcomeMessage)
  setField('model', form.modelId)
  setField('steps', form.maxTokens)
  setField('instance_name', form.instanceName)

  let rebuilt = lines.join('\n')
  for (const key of ['tools', 'skills', 'mcp', 'a2ui'] as const) {
    if (!form[key]) continue
    const block = renderPolicyYaml(key, form[key]!).join('\n')
    const pattern = new RegExp(`^${key}:\\n(?:  .+\\n?)+`, 'm')
    if (pattern.test(rebuilt)) {
      rebuilt = rebuilt.replace(pattern, `${block}\n`)
    } else {
      rebuilt = `${rebuilt}\n${block}`
    }
  }
  return `---\n${rebuilt.trim()}\n---\n\n`
}

function parsePolicyBlock(value: unknown): ResourcePolicyBlock {
  if (!value || typeof value !== 'object' || Array.isArray(value)) {
    return { ...EMPTY_POLICY, allow: ['*'] }
  }
  const obj = value as Record<string, unknown>
  return {
    allow: normalizePolicyList(obj.allow, ['*']),
    deny: normalizePolicyList(obj.deny, []),
    ask: normalizePolicyList(obj.ask, []),
  }
}

function normalizePolicyList(value: unknown, fallback: string[]): string[] {
  if (Array.isArray(value)) {
    return value.map(item => String(item).trim()).filter(Boolean)
  }
  if (typeof value === 'object' && value !== null) {
    const entries = Object.entries(value as Record<string, unknown>)
    if (entries.length === 0) return [...fallback]
    return entries.flatMap(([key, val]) => {
      if (val === '*') return [key]
      if (Array.isArray(val)) return val.map(item => `${key}/${item}`)
      return [key]
    })
  }
  if (typeof value === 'string' && value.trim()) return [value.trim()]
  return [...fallback]
}

function stringField(value: unknown): string {
  return value == null ? '' : String(value).trim()
}

export function frontmatterToAgentBasicForm(envelope: FrontmatterEnvelope): AgentBasicForm {
  const data = envelope.data
  return {
    displayName: stringField(data.display_name ?? data.displayName ?? data.instance_name ?? data.name),
    description: stringField(data.description),
    mode: stringField(data.mode) || 'primary',
    version: stringField(data.version),
    welcomeMessage: stringField(data.welcome_message ?? data.welcomeMessage),
    promptBody: envelope.body.trim(),
    tools: parsePolicyBlock(data.tools),
    skills: parsePolicyBlock(data.skills),
    mcp: parsePolicyBlock(data.mcp),
    a2ui: parsePolicyBlock(data.a2ui),
  }
}

export function listToMultiline(items: string[]): string {
  return items.join('\n')
}

export function multilineToList(raw: string): string[] {
  return raw
    .split(/\r?\n|,/)
    .map(item => item.trim())
    .filter(Boolean)
}

export function parseLocalAvatar(files: Record<string, string>, seedName: string): {
  parsed: AvatarParsedConfig
  envelope: FrontmatterEnvelope
  virtualFiles: Record<'identity.md' | 'user.md' | 'soul.md' | 'agents.md', string>
} {
  const envelope = splitFrontmatterEnvelope(files['agent.md'] || '')
  const virtualFiles = {
    'identity.md': envelope.body,
    'user.md': files['person/user.md'] || '',
    'soul.md': files['person/soul.md'] || '',
    'agents.md': files['person/rules.md'] || '',
  }
  const fm = frontmatterToAgentBasicForm(envelope)
  const fallback = createDefaultParsedConfig({
    instanceName: seedName,
    avatarCode: seedName,
    description: fm.description,
    modelId: stringField(envelope.data.model),
    maxTokens: stringField(envelope.data.steps),
  })
  const parsed = parseConfigFiles(virtualFiles, fallback)
  parsed.model.id = stringField(envelope.data.model) || parsed.model.id
  parsed.model.maxTokens = stringField(envelope.data.steps) || parsed.model.maxTokens
  parsed.code = seedName
  return { parsed, envelope, virtualFiles }
}

export function syncAvatarFormFromParsed(parsed: AvatarParsedConfig, envelope: FrontmatterEnvelope): AvatarConfigForm {
  const fm = frontmatterToAgentBasicForm(envelope)
  return {
    instanceName: parsed.identity.instanceName || fm.displayName,
    avatarCode: parsed.code,
    displayName: fm.displayName,
    description: fm.description,
    workIdentity: parsed.identity.workIdentity,
    responsibilities: parsed.identity.responsibilities,
    modelId: parsed.model.id,
    maxTokens: parsed.model.maxTokens,
    defaultPermission: parsed.permissions.defaultPermission,
    representative: parsed.user.representative,
    userPreferences: parsed.user.preferences,
    focusProjects: parsed.user.focusProjects,
    dislikes: parsed.user.dislikes,
    personality: parsed.soul.personality,
    boundaries: parsed.soul.boundaries,
    skillOrchestration: parsed.behavior.skillOrchestration,
    mcpData: parsed.behavior.mcpData,
    workPrinciples: [...parsed.behavior.workPrinciples],
    answerBoundaries: [...parsed.behavior.answerBoundaries],
    forbiddenBehaviors: [...parsed.behavior.forbiddenBehaviors],
  }
}

export function buildParsedFromAvatarForm(form: AvatarConfigForm, parsed: AvatarParsedConfig): AvatarParsedConfig {
  return {
    ...parsed,
    code: form.avatarCode || parsed.code,
    model: {
      id: form.modelId || parsed.model.id,
      maxTokens: form.maxTokens || parsed.model.maxTokens,
      temperature: parsed.model.temperature,
    },
    user: {
      representative: form.representative,
      preferences: form.userPreferences,
      focusProjects: form.focusProjects,
      dislikes: form.dislikes,
    },
    identity: {
      instanceName: form.instanceName,
      description: '',
      workIdentity: form.workIdentity,
      responsibilities: form.responsibilities,
    },
    soul: {
      personality: form.personality,
      boundaries: form.boundaries,
    },
    behavior: {
      skillOrchestration: form.skillOrchestration,
      mcpData: form.mcpData,
      workPrinciples: [...form.workPrinciples],
      answerBoundaries: [...form.answerBoundaries],
      forbiddenBehaviors: [...form.forbiddenBehaviors],
    },
    permissions: {
      defaultPermission: form.defaultPermission,
      resourcePermissionPolicy: parsed.permissions.resourcePermissionPolicy,
    },
  }
}

export function buildMergedAvatarVirtualFiles(
  parsed: AvatarParsedConfig,
  tabMode: Record<ConfigTabKey, 'normal' | 'advanced'>,
  virtualDraft: Record<'identity.md' | 'user.md' | 'soul.md' | 'agents.md', string>,
): Record<'identity.md' | 'user.md' | 'soul.md' | 'agents.md', string> {
  const generated = buildConfigFiles(parsed)
  return {
    'identity.md': tabMode.identity === 'advanced' ? virtualDraft['identity.md'] : generated['identity.md'],
    'user.md': tabMode.userProfile === 'advanced' ? virtualDraft['user.md'] : generated['user.md'],
    'soul.md': tabMode.soul === 'advanced' ? virtualDraft['soul.md'] : generated['soul.md'],
    'agents.md': tabMode.behavior === 'advanced' ? virtualDraft['agents.md'] : generated['agents.md'],
  }
}

export function flushAvatarFormToVirtualFiles(
  form: AvatarConfigForm,
  parsed: AvatarParsedConfig,
  tabMode: Record<ConfigTabKey, 'normal' | 'advanced'>,
  virtualDraft: Record<'identity.md' | 'user.md' | 'soul.md' | 'agents.md', string>,
) {
  const draftParsed = buildParsedFromAvatarForm(form, parsed)
  const generated = buildConfigFiles(draftParsed)
  ;(['identity', 'userProfile', 'soul', 'behavior'] as ConfigTabKey[]).forEach((tab) => {
    if (tabMode[tab] === 'advanced') return
    const key = TAB_FILE_KEY[tab]
    virtualDraft[key] = generated[key]
  })
}

export function buildLocalAvatarSaveFiles(
  form: AvatarConfigForm,
  parsed: AvatarParsedConfig,
  envelope: FrontmatterEnvelope,
  tabMode: Record<ConfigTabKey, 'normal' | 'advanced'>,
  virtualDraft: Record<'identity.md' | 'user.md' | 'soul.md' | 'agents.md', string>,
): Record<string, string> {
  flushAvatarFormToVirtualFiles(form, parsed, tabMode, virtualDraft)
  const draftParsed = buildParsedFromAvatarForm(form, parsed)
  const mergedVirtual = buildMergedAvatarVirtualFiles(draftParsed, tabMode, virtualDraft)
  const frontmatterPrefix = patchAgentFrontmatter(envelope, form)
  const agentMdBody = mergedVirtual['identity.md']
  const agentMd = envelope.format === 'none'
    ? agentMdBody
    : `${frontmatterPrefix}${agentMdBody.trim()}\n`
  return {
    'agent.md': syncAgentMdIdentityBody(agentMd, mergedVirtual['identity.md']),
    [LOCAL_PERSON_FILE_KEY['user.md']]: mergedVirtual['user.md'],
    [LOCAL_PERSON_FILE_KEY['soul.md']]: mergedVirtual['soul.md'],
    [LOCAL_PERSON_FILE_KEY['agents.md']]: mergedVirtual['agents.md'],
  }
}

export function buildLocalAgentSaveFiles(
  basic: AgentBasicForm,
  envelope: FrontmatterEnvelope,
): Record<string, string> {
  const prefix = patchAgentFrontmatter(envelope, basic)
  if (envelope.format === 'none') {
    return { 'agent.md': basic.promptBody.trim() }
  }
  return { 'agent.md': `${prefix}${basic.promptBody.trim()}\n` }
}

export function bindingTotal(bindings: { skills: string[]; tools: string[]; mcp: string[]; a2ui: string[] }): number {
  return bindings.skills.length + bindings.tools.length + bindings.mcp.length + bindings.a2ui.length
}
