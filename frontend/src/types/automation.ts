export interface LastRunView {
  status: string
  finishedAt?: number
  summary?: string
}

export interface ScheduleUiMeta {
  mode: 'cycle' | 'interval' | 'once'
  cycleKind?: 'daily' | 'weekly' | 'biweekly' | 'monthly' | 'yearly'
  hour?: number
  minute?: number
  intervalHours?: number
  weekdays?: number[]
  onceDate?: string
  onceTime?: string
}

export interface AutomationView {
  jobKey: string
  name: string
  displayName: string
  agent: string
  prompt: string
  scope: string
  scopeLabel?: string
  /** job 绑定的前端工作空间（spec.params.workspace） */
  workspaceDirectory?: string | null
  yamlPath?: string
  scheduleLabel: string
  triggerType?: string
  triggerExpr?: string
  scheduleUi?: ScheduleUiMeta
  enabled: boolean
  createdAt: number
  updatedAt: number
  nextFireAt: number
  runCount: number
  /** 单次计划时间，nextFireAt 消费为 0 后仍可从后端读取 */
  onceAtMs?: number
  lastRun?: LastRunView
  origin?: 'ui' | 'conversation' | 'yaml'
}

export interface AutomationRunView {
  todoId: string
  sessionId: string
  status: string
  triggerMode?: string
  fireAt?: number
  startedAt?: number
  finishedAt?: number
  summary?: string
  errorMessage?: string
}

export interface AutomationUpsertPayload {
  directory: string
  name: string
  displayName: string
  agent: string
  prompt: string
  scheduleMode: string
  cronExpr?: string
  intervalExpr?: string
  onceAtMs?: number
  scheduleUi?: ScheduleUiMeta
  enabled: boolean
}
