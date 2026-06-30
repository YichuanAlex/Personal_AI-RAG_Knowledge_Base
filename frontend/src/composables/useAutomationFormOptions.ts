import { computed, ref } from 'vue'
import { useWorkspaceStore } from '@/stores/workspace'

export interface WorkspaceOption {
  directory: string
  label: string
}

export interface AgentOption {
  name: string
  label: string
}

/** 自动化任务默认可执行主智能体，与 agentrt.default-agent 一致 */
export const DEFAULT_AUTOMATION_AGENT = 'build'

/** 与 chatmsg 会话下拉一致：仅 primary 主智能体可选 */
export function isSelectableAutomationAgent(a: {
  hidden?: boolean
  name?: string
  mode?: string
}): boolean {
  return (
    Boolean(a.name) &&
    !a.hidden &&
    a.mode !== 'subagent' &&
    a.mode !== 'coordinator'
  )
}

export function resolveDefaultAutomationAgent(options: AgentOption[]): string {
  if (options.some(o => o.name === DEFAULT_AUTOMATION_AGENT)) {
    return DEFAULT_AUTOMATION_AGENT
  }
  return options[0]?.name ?? DEFAULT_AUTOMATION_AGENT
}

/** 从 JobDef scope 解析 workspace 绝对路径 */
export function scopeToDirectory(scope: string | undefined): string | null {
  if (!scope) return null
  const m = scope.match(/^workspace:(.+)$/)
  return m ? m[1] : null
}

/** 自动化任务打开会话时使用的 directory：优先 job.params.workspace */
export function resolveAutomationSessionDirectory(item: {
  scope?: string
  workspaceDirectory?: string | null
}): string | null {
  const ws = item.workspaceDirectory?.trim()
  if (ws) return ws
  return scopeToDirectory(item.scope)
}

export function useAutomationFormOptions() {
  const workspaceStore = useWorkspaceStore()
  const agents = ref<AgentOption[]>([])
  const agentsLoading = ref(false)

  const workspaceOptions = computed<WorkspaceOption[]>(() => {
    const seen = new Set<string>()
    const options: WorkspaceOption[] = []

    const push = (directory: string, label: string) => {
      if (!directory || seen.has(directory)) return
      seen.add(directory)
      options.push({ directory, label })
    }

    push(workspaceStore.defaultWorkspace, '默认工作空间')
    for (const ws of workspaceStore.workspaces) {
      push(ws.directory, ws.name || ws.directory.split('/').pop() || ws.directory)
    }
    if (workspaceStore.activeWorkspace) {
      const active = workspaceStore.activeWorkspace
      const ws = workspaceStore.workspaces.find(w => w.directory === active)
      push(active, ws?.name || (active === workspaceStore.defaultWorkspace ? '默认工作空间' : active))
    }
    return options
  })

  async function loadAgents() {
    agentsLoading.value = true
    try {
      const res = await fetch('/agentrt/agent')
      if (!res.ok) throw new Error(`GET /agentrt/agent failed: ${res.status}`)
      const json = await res.json()
      const list = Array.isArray(json.data) ? json.data : Array.isArray(json) ? json : []
      agents.value = list
        .filter(isSelectableAutomationAgent)
        .map((a: { name: string; display_name?: string; displayName?: string }) => ({
          name: a.name,
          label: a.display_name || a.displayName || a.name,
        }))
      if (agents.value.length === 0) {
        agents.value = [{ name: DEFAULT_AUTOMATION_AGENT, label: '构建' }]
      }
    } catch {
      agents.value = [{ name: DEFAULT_AUTOMATION_AGENT, label: '构建' }]
    } finally {
      agentsLoading.value = false
    }
  }

  function defaultDirectory(): string {
    return workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace
  }

  function labelForDirectory(directory: string): string {
    if (directory === workspaceStore.defaultWorkspace) return '默认工作空间'
    const ws = workspaceStore.workspaces.find(w => w.directory === directory)
    return ws?.name || directory.split('/').pop() || directory
  }

  return {
    workspaceOptions,
    agents,
    agentsLoading,
    loadAgents,
    defaultDirectory,
    labelForDirectory,
  }
}
