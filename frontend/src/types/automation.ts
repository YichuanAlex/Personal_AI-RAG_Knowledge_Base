export interface LastRunView {
  status: string
  finishedAt?: number
  summary?: string
}

export interface AutomationView {
  jobKey: string
  name: string
  displayName: string
  agent: string
  prompt: string
  scope: string
  scheduleLabel: string
  enabled: boolean
  createdAt: number
  updatedAt: number
  nextFireAt: number
  runCount: number
  /** 单次计划时间，nextFireAt 消费为 0 后仍可从后端读取 */
  onceAtMs?: number
  lastRun?: LastRunView
  origin?: 'ui' | 'conversation'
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
  enabled: boolean
}
