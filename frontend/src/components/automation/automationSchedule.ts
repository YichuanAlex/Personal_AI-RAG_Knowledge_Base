export type ScheduleMode = 'cycle' | 'interval' | 'once'

export type CycleKind = 'daily' | 'weekly' | 'biweekly' | 'monthly' | 'yearly'

export interface ScheduleUiMeta {
  mode: ScheduleMode
  cycleKind?: CycleKind
  hour?: number
  minute?: number
  intervalHours?: number
  weekdays?: number[]
  onceDate?: string
  onceTime?: string
}

export interface ScheduleForm {
  mode: ScheduleMode
  cycleKind: CycleKind
  hour: number
  minute: number
  intervalHours: number
  /** 0=周日, 1=周一 … 6=周六 */
  weekdays: number[]
  onceDate: string
  onceTime: string
  onceAtMs: number | null
}

export const CYCLE_KIND_OPTIONS: { value: CycleKind; label: string }[] = [
  { value: 'daily', label: '每天' },
  { value: 'weekly', label: '每周' },
  { value: 'biweekly', label: '双周' },
  { value: 'monthly', label: '每月' },
  { value: 'yearly', label: '每年' },
]

export const WEEKDAY_OPTIONS: { value: number; label: string }[] = [
  { value: 1, label: '周一' },
  { value: 2, label: '周二' },
  { value: 3, label: '周三' },
  { value: 4, label: '周四' },
  { value: 5, label: '周五' },
  { value: 6, label: '周六' },
  { value: 0, label: '周日' },
]

const CRON_DOW: Record<number, string> = {
  0: 'SUN', 1: 'MON', 2: 'TUE', 3: 'WED', 4: 'THU', 5: 'FRI', 6: 'SAT',
}

const REVERSE_CRON_DOW: Record<string, number> = {
  SUN: 0, MON: 1, TUE: 2, WED: 3, THU: 4, FRI: 5, SAT: 6,
}

export function defaultScheduleForm(): ScheduleForm {
  const once = defaultOnceParts()
  return {
    mode: 'cycle',
    cycleKind: 'daily',
    hour: 9,
    minute: 0,
    intervalHours: 4,
    weekdays: [1, 3, 4, 6, 0],
    onceDate: once.date,
    onceTime: once.time,
    onceAtMs: null,
  }
}

function pad2(n: number): string {
  return String(n).padStart(2, '0')
}

export function formatTimeValue(hour: number, minute: number): string {
  return `${pad2(hour)}:${pad2(minute)}`
}

export function parseTimeValue(value: string): { hour: number; minute: number } | null {
  const m = value.trim().match(/^(\d{1,2}):(\d{2})$/)
  if (!m) return null
  const hour = Number.parseInt(m[1], 10)
  const minute = Number.parseInt(m[2], 10)
  if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return null
  return { hour, minute }
}

function defaultOnceParts(): { date: string; time: string; ms: number } {
  const d = new Date(Date.now() + 3600_000)
  return {
    date: `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`,
    time: formatTimeValue(d.getHours(), d.getMinutes()),
    ms: d.getTime(),
  }
}

export function defaultOnceAtMs(): number {
  return defaultOnceParts().ms
}

export function oncePartsFromMs(ms: number | null | undefined): { date: string; time: string } {
  if (ms == null || !Number.isFinite(ms)) return defaultOnceParts()
  const d = new Date(ms)
  return {
    date: `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`,
    time: formatTimeValue(d.getHours(), d.getMinutes()),
  }
}

export function mergeOnceDateTime(date: string, time: string): number | null {
  if (!date.trim() || !time.trim()) return null
  const ms = new Date(`${date}T${time}`).getTime()
  return Number.isFinite(ms) ? ms : null
}

export function toDatetimeLocalValue(ms: number | null | undefined): string {
  if (ms == null || !Number.isFinite(ms)) return ''
  const p = oncePartsFromMs(ms)
  return `${p.date}T${p.time}`
}

export function parseDatetimeLocalValue(value: string): number | null {
  return mergeOnceDateTime(value.slice(0, 10), value.slice(11, 16))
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

export function buildScheduleUi(form: ScheduleForm): ScheduleUiMeta {
  return {
    mode: form.mode,
    cycleKind: form.cycleKind,
    hour: form.hour,
    minute: form.minute,
    intervalHours: form.intervalHours,
    weekdays: [...form.weekdays],
    onceDate: form.onceDate,
    onceTime: form.onceTime,
  }
}

function cronWeekdays(weekdays: number[]): string {
  const list = weekdays
    .filter((d) => d >= 0 && d <= 6)
    .map((d) => CRON_DOW[d])
  if (list.length === 0 || list.length === 7) return '*'
  return list.join(',')
}

function cycleCron(form: ScheduleForm): string {
  const mm = form.minute
  const hh = form.hour
  switch (form.cycleKind) {
    case 'weekly':
      return `0 ${mm} ${hh} ? * MON`
    case 'monthly':
      return `0 ${mm} ${hh} 1 * ?`
    case 'yearly':
      return `0 ${mm} ${hh} 1 1 ?`
    case 'daily':
    default:
      return `0 ${mm} ${hh} * * ?`
  }
}

function intervalCron(form: ScheduleForm): string {
  const hours = Math.max(1, Math.min(24, form.intervalHours || 1))
  const dow = cronWeekdays(form.weekdays)
  return `0 0 0/${hours} ? * ${dow}`
}

export function toUpsertSchedule(form: ScheduleForm): {
  scheduleMode: string
  cronExpr?: string
  intervalExpr?: string
  onceAtMs?: number
  scheduleUi: ScheduleUiMeta
} {
  const scheduleUi = buildScheduleUi(form)
  switch (form.mode) {
    case 'interval':
      return {
        scheduleMode: 'CRON',
        cronExpr: intervalCron(form),
        scheduleUi,
      }
    case 'once': {
      const onceAtMs = mergeOnceDateTime(form.onceDate, form.onceTime) ?? defaultOnceAtMs()
      return {
        scheduleMode: 'ONCE',
        onceAtMs,
        scheduleUi,
      }
    }
    default:
      if (form.cycleKind === 'biweekly') {
        return {
          scheduleMode: 'INTERVAL',
          intervalExpr: '336h',
          scheduleUi,
        }
      }
      return {
        scheduleMode: 'CRON',
        cronExpr: cycleCron(form),
        scheduleUi,
      }
  }
}

function parseScheduleUi(raw: unknown): ScheduleUiMeta | null {
  if (!raw || typeof raw !== 'object') return null
  const o = raw as Record<string, unknown>
  const mode = o.mode
  if (mode !== 'cycle' && mode !== 'interval' && mode !== 'once') return null
  const weekdays = Array.isArray(o.weekdays)
    ? o.weekdays.filter((d): d is number => typeof d === 'number' && d >= 0 && d <= 6)
    : undefined
  return {
    mode,
    cycleKind: typeof o.cycleKind === 'string' ? o.cycleKind as CycleKind : undefined,
    hour: typeof o.hour === 'number' ? o.hour : undefined,
    minute: typeof o.minute === 'number' ? o.minute : undefined,
    intervalHours: typeof o.intervalHours === 'number' ? o.intervalHours : undefined,
    weekdays,
    onceDate: typeof o.onceDate === 'string' ? o.onceDate : undefined,
    onceTime: typeof o.onceTime === 'string' ? o.onceTime : undefined,
  }
}

function applyScheduleUi(form: ScheduleForm, ui: ScheduleUiMeta) {
  form.mode = ui.mode
  if (ui.cycleKind) form.cycleKind = ui.cycleKind
  if (ui.hour != null) form.hour = ui.hour
  if (ui.minute != null) form.minute = ui.minute
  if (ui.intervalHours != null) form.intervalHours = ui.intervalHours
  if (ui.weekdays?.length) form.weekdays = [...ui.weekdays]
  if (ui.onceDate) form.onceDate = ui.onceDate
  if (ui.onceTime) form.onceTime = ui.onceTime
}

function parseCronToForm(form: ScheduleForm, expr: string | undefined) {
  if (!expr?.trim()) return
  const parts = expr.trim().split(/\s+/)
  if (parts.length < 6) return
  const minute = Number.parseInt(parts[1], 10)
  const hour = Number.parseInt(parts[2], 10)
  if (Number.isNaN(minute) || Number.isNaN(hour)) return

  if (parts[3] === '*' && parts[4] === '*') {
    form.mode = 'cycle'
    form.cycleKind = 'daily'
    form.hour = hour
    form.minute = minute
    return
  }
  if (parts[3] === '1' && parts[4] === '*') {
    form.mode = 'cycle'
    form.cycleKind = 'monthly'
    form.hour = hour
    form.minute = minute
    return
  }
  if (parts[3] === '1' && parts[4] === '1') {
    form.mode = 'cycle'
    form.cycleKind = 'yearly'
    form.hour = hour
    form.minute = minute
    return
  }
  if (parts[3] === '?' && parts[4] === '*') {
    const step = parts[2].match(/^0\/(\d+)$/)
    if (step) {
      form.mode = 'interval'
      form.intervalHours = Number.parseInt(step[1], 10)
      form.weekdays = parts[5] === '*'
        ? [0, 1, 2, 3, 4, 5, 6]
        : parts[5].split(',').map((d) => REVERSE_CRON_DOW[d.trim().toUpperCase()]).filter((n) => n != null)
      return
    }
    form.mode = 'cycle'
    form.cycleKind = 'weekly'
    form.hour = hour
    form.minute = minute
  }
}

function parseIntervalToForm(form: ScheduleForm, expr: string | undefined) {
  if (!expr?.trim()) return
  const m = expr.trim().match(/^fixed_delay:(\d+)([smh])?$/i)
  if (!m) return
  const n = Number.parseInt(m[1], 10)
  const unit = (m[2] || 'm').toLowerCase()
  if (unit === 'h' && n === 336) {
    form.mode = 'cycle'
    form.cycleKind = 'biweekly'
    return
  }
  form.mode = 'interval'
  form.intervalHours = unit === 'h' ? n : unit === 's' ? Math.max(1, Math.round(n / 3600)) : Math.max(1, Math.round(n / 60))
}

export function scheduleFormFromView(view: {
  scheduleLabel?: string
  triggerType?: string
  triggerExpr?: string
  onceAtMs?: number
  nextFireAt?: number
  scheduleUi?: ScheduleUiMeta | Record<string, unknown>
}): ScheduleForm {
  const form = defaultScheduleForm()
  const ui = parseScheduleUi(view.scheduleUi)
  if (ui) {
    applyScheduleUi(form, ui)
    if (form.mode === 'once') {
      const ms = view.onceAtMs ?? view.nextFireAt
      if (ms != null && ms > 0) {
        form.onceAtMs = ms
        const p = oncePartsFromMs(ms)
        form.onceDate = p.date
        form.onceTime = p.time
      } else if (form.onceDate && form.onceTime) {
        form.onceAtMs = mergeOnceDateTime(form.onceDate, form.onceTime)
      }
    }
    return form
  }

  const triggerType = view.triggerType?.toLowerCase()
  if (triggerType === 'once') {
    form.mode = 'once'
    const ms = view.onceAtMs ?? (view.nextFireAt != null && view.nextFireAt > 0 ? view.nextFireAt : null)
    if (ms != null) {
      form.onceAtMs = ms
      const p = oncePartsFromMs(ms)
      form.onceDate = p.date
      form.onceTime = p.time
    }
    return form
  }
  if (triggerType === 'fixed_delay' || triggerType === 'fixed_rate') {
    parseIntervalToForm(form, view.triggerExpr)
    return form
  }
  if (triggerType === 'cron') {
    parseCronToForm(form, view.triggerExpr)
    return form
  }

  const label = view.scheduleLabel || ''
  if (label === '单次') {
    form.mode = 'once'
    const ms = view.onceAtMs ?? view.nextFireAt
    if (ms != null && ms > 0) {
      form.onceAtMs = ms
      const p = oncePartsFromMs(ms)
      form.onceDate = p.date
      form.onceTime = p.time
    }
    return form
  }
  const daily = label.match(/每天\s+(\d{2}):(\d{2})/)
  if (daily) {
    form.mode = 'cycle'
    form.cycleKind = 'daily'
    form.hour = Number.parseInt(daily[1], 10)
    form.minute = Number.parseInt(daily[2], 10)
  }
  return form
}

export function validateScheduleForm(
  form: ScheduleForm,
  options?: { allowPastOnce?: boolean },
): string | null {
  if (form.mode === 'once') {
    const ms = mergeOnceDateTime(form.onceDate, form.onceTime)
    return validateOnceAtMs(ms, { allowPast: options?.allowPastOnce })
  }
  if (form.mode === 'interval') {
    if (!form.intervalHours || form.intervalHours < 1) return '请填写间隔小时数'
    if (form.weekdays.length === 0) return '请至少选择一天'
  }
  return null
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
