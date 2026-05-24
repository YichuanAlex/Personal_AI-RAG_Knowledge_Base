/** DB 层 CHAR(19) 时间与毫秒时间戳互转（北京时间 Asia/Shanghai，格式 YYYY-MM-DD HH:MM:SS） */

const CHAR19_RE = /^(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2}):(\d{2})$/

function partsToChar19(ms: number): string {
  const parts = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Shanghai",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  }).formatToParts(new Date(ms))
  const get = (type: Intl.DateTimeFormatPartTypes): string =>
    parts.find((p) => p.type === type)?.value ?? ""
  return `${get("year")}-${get("month")}-${get("day")} ${get("hour")}:${get("minute")}:${get("second")}`
}

/** 毫秒时间戳 → CHAR(19) 字符串 "YYYY-MM-DD HH:MM:SS"（北京时间） */
export function toDbTime(ms: number): string {
  return partsToChar19(ms)
}

/**
 * CHAR(19) 字符串或存量 BIGINT 毫秒 → 毫秒时间戳。
 * 纯数字字符串按毫秒时间戳解析，便于迁移过渡。
 */
export function fromDbTime(input: string | number | null | undefined): number {
  if (input == null) return 0
  if (typeof input === "number" && Number.isFinite(input)) return input
  const s = String(input).trim()
  if (!s) return 0
  if (/^\d+$/.test(s)) {
    const n = Number(s)
    return Number.isFinite(n) ? n : 0
  }
  const m = s.match(CHAR19_RE)
  if (!m) return 0
  const y = Number(m[1])
  const mo = Number(m[2])
  const d = Number(m[3])
  const h = Number(m[4])
  const mi = Number(m[5])
  const se = Number(m[6])
  // 中国大陆无 DST， wall clock 按 UTC+8 转瞬时
  return Date.UTC(y, mo - 1, d, h - 8, mi, se, 0)
}
