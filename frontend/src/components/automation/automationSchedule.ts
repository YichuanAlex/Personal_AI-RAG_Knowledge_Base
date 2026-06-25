export type ScheduleMode = 'cron' | 'interval' | 'once'

export interface ScheduleForm {
  mode: ScheduleMode
  hour: number
  minute: number
  intervalMinutes: number
  onceAtMs: number | null
}

export function dailyCron(hour: number, minute: number): string {
  return `0 ${minute} ${hour} * * ?`
}

export function parseDailyCron(expr: string | undefined): { hour: number; minute: number } | null {
  if (!expr) return null
  const parts = expr.trim().split(/\s+/)
  if (parts.length < 6) return null
  const minute = Number.parseInt(parts[1], 10)
  const hour = Number.parseInt(parts[2], 10)
  if (Number.isNaN(minute) || Number.isNaN(hour)) return null
  if (parts[3] !== '*' || parts[4] !== '*') return null
  return { hour, minute }
}

export function parseIntervalMinutes(expr: string | undefined): number | null {
  if (!expr) return null
  const m = expr.trim().match(/^fixed_delay:(\d+)([smh])?$/i)
  if (!m) return null
  const n = Number.parseInt(m[1], 10)
  const unit = (m[2] || 'm').toLowerCase()
  if (Number.isNaN(n)) return null
  if (unit === 's') return Math.max(1, Math.round(n / 60))
  if (unit === 'h') return n * 60
  return n
}

export function defaultScheduleForm(): ScheduleForm {
  return {
    mode: 'cron',
    hour: 9,
    minute: 0,
    intervalMinutes: 30,
    onceAtMs: null,
  }
}

/** 单次默认：当前时间 + 1 小时（本地） */
export function defaultOnceAtMs(): number {
  return Date.now() + 3600_000
}

/** datetime-local 控件用本地时区格式化 */
export function toDatetimeLocalValue(ms: number | null | undefined): string {
  if (ms == null || !Number.isFinite(ms)) return ''
  const d = new Date(ms)
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

export function parseDatetimeLocalValue(value: string): number | null {
  if (!value.trim()) return null
  const ms = new Date(value).getTime()
  return Number.isFinite(ms) ? ms : null
}

export function validateOnceAtMs(
  onceAtMs: number | null | undefined,
  options?: { now?: number; allowPast?: boolean },
): string | null {
  const now = options?.now ?? Date.now()
  if (onceAtMs == null || !Number.isFinite(onceAtMs)) {
    return '请选择执行时间'
  }
  if (!options?.allowPast && onceAtMs < now) {
    return '单次执行时间不能早于当前时间'
  }
  return null
}

export function scheduleFormFromView(view: {
  scheduleLabel?: string
  nextFireAt?: number
  onceAtMs?: number
}): ScheduleForm {
  const form = defaultScheduleForm()
  const label = view.scheduleLabel || ''
  if (label.startsWith('每 ') && label.includes('分钟')) {
    form.mode = 'interval'
    const n = Number.parseInt(label.replace(/\D/g, ''), 10)
    if (!Number.isNaN(n)) form.intervalMinutes = n
    return form
  }
  if (label === '单次') {
    form.mode = 'once'
    if (view.onceAtMs != null && view.onceAtMs > 0) {
      form.onceAtMs = view.onceAtMs
    } else {
      form.onceAtMs = view.nextFireAt != null && view.nextFireAt > 0
        ? view.nextFireAt
        : null
    }
    return form
  }
  const m = label.match(/每天\s+(\d{2}):(\d{2})/)
  if (m) {
    form.mode = 'cron'
    form.hour = Number.parseInt(m[1], 10)
    form.minute = Number.parseInt(m[2], 10)
  }
  return form
}

export function toUpsertSchedule(form: ScheduleForm): {
  scheduleMode: string
  cronExpr?: string
  intervalExpr?: string
  onceAtMs?: number
} {
  switch (form.mode) {
    case 'interval':
      return {
        scheduleMode: 'INTERVAL',
        intervalExpr: `${form.intervalMinutes}m`,
      }
    case 'once':
      return {
        scheduleMode: 'ONCE',
        onceAtMs: form.onceAtMs != null && Number.isFinite(form.onceAtMs)
          ? form.onceAtMs
          : defaultOnceAtMs(),
      }
    default:
      return {
        scheduleMode: 'CRON',
        cronExpr: dailyCron(form.hour, form.minute),
      }
  }
}

export function slugifyName(displayName: string): string {
  const slug = displayName
    .trim()
    .toLowerCase()
    .replace(/[^a-z0-9.-]+/g, '-')
    .replace(/^-+|-+$/g, '')
  return slug || `automation-${Date.now()}`
}

export function lastRunBadgeLabel(lastRun?: { status?: string }): string {
  if (!lastRun?.status) return '未运行'
  switch (lastRun.status) {
    case 'completed': return '已完成'
    case 'failed': return '失败'
    case 'running': return '运行中'
    case 'pending': return '待执行'
    case 'killed': return '已中止'
    case 'timeout': return '超时'
    default: return lastRun.status
  }
}
