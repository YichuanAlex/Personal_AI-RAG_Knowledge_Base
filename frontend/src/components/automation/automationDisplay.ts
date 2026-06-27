import type { AutomationView, AutomationRunView } from '@/types/automation'

const WEEKDAYS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

export function formatAutomationDateTime(ms: number | null | undefined): string {
  if (ms == null || !Number.isFinite(ms) || ms <= 0) return '—'
  const d = new Date(ms)
  const date = `${d.getFullYear()}/${String(d.getMonth() + 1).padStart(2, '0')}/${String(d.getDate()).padStart(2, '0')}`
  const time = `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`
  return `${date} ${WEEKDAYS[d.getDay()]} ${time}`
}

export function formatNextFireLabel(item: AutomationView): string {
  if (!item.enabled) return '已暂停'
  const now = Date.now()
  const candidate = resolveNextFireMs(item)
  if (candidate == null || candidate <= 0) {
    if (item.triggerType === 'once') return '无'
    return '—'
  }
  if (candidate <= now && item.triggerType === 'once') return '已触发'
  return formatAutomationDateTime(candidate)
}

function resolveNextFireMs(item: AutomationView): number | null {
  if (item.nextFireAt != null && item.nextFireAt > Date.now()) {
    return item.nextFireAt
  }
  if (item.triggerType === 'once') {
    if (item.onceAtMs != null && item.onceAtMs > Date.now()) return item.onceAtMs
    if (item.nextFireAt != null && item.nextFireAt > 0) return item.nextFireAt
    return null
  }
  if (item.nextFireAt != null && item.nextFireAt > 0) return item.nextFireAt
  return null
}

export function runStatusLabel(status?: string): string {
  switch (status) {
    case 'completed': return '已完成'
    case 'failed': return '失败'
    case 'running': return '运行中'
    case 'pending': return '待执行'
    case 'killed': return '已中止'
    case 'timeout': return '超时'
    default: return status || '未知'
  }
}

export function runTriggerLabel(mode?: string): string {
  switch (mode) {
    case 'manual': return '手动'
    case 'once': return '单次'
    case 'cron': return '定时'
    case 'fixed_delay':
    case 'fixed_rate': return '间隔'
    default: return mode || '执行'
  }
}

export function runSortTime(run: AutomationRunView): number {
  return run.startedAt ?? run.fireAt ?? run.finishedAt ?? 0
}

export function runTitle(run: AutomationRunView): string {
  const time = formatAutomationDateTime(runSortTime(run))
  return `${runTriggerLabel(run.triggerMode)} · ${time}`
}

export function jobSessionId(todoId: string): string {
  const base = todoId.replace(/^job_/, '').slice(0, 22)
  return `ses_job_${base}`
}
