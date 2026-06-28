const DEFAULT_ICON_MARKERS = [
  'default/placeholder.svg',
  '/api/app-agents/icon?key=default/',
  '/api/avatars/icon?key=default/',
] as const

function isDefaultIconUrl(url: string): boolean {
  const lower = url.toLowerCase()
  return DEFAULT_ICON_MARKERS.some((marker) => lower.includes(marker))
}

/** Fix legacy SVG data URLs encoded with '+' instead of '%20'. */
function normalizeSvgDataUrl(dataUrl: string): string {
  const trimmed = dataUrl.trim()
  if (!trimmed.startsWith('data:image/svg+xml,')) return trimmed
  const payload = trimmed.slice('data:image/svg+xml,'.length)
  if (!payload.includes('+')) return trimmed
  try {
    const svg = decodeURIComponent(payload.replace(/\+/g, ' '))
    if (svg.startsWith('<svg') && svg.includes('</svg>')) {
      return `data:image/svg+xml,${encodeURIComponent(svg.trim())}`
    }
  } catch {
    // keep original
  }
  return trimmed
}

/** 从 AgentCC iconConfig 提取可展示的图标 URL */
export function resolveCatalogIconUrl(iconConfig?: Record<string, unknown> | null): string {
  const raw = iconConfig?.iconUrl
  if (typeof raw !== 'string') return ''
  const trimmed = raw.trim()
  if (!trimmed || trimmed === 'default' || isDefaultIconUrl(trimmed)) return ''
  if (trimmed.startsWith('data:image/svg+xml')) return normalizeSvgDataUrl(trimmed)
  // 管理端 API 路径在个人端不可达，交给 img @error 回退默认图标
  if (trimmed.startsWith('/api/')) return ''
  return trimmed
}

/** ISO / 时间戳 → 简短日期文案 */
export function formatCatalogActivity(raw?: string | null): string {
  if (!raw?.trim()) return ''
  const date = new Date(raw)
  if (Number.isNaN(date.getTime())) return ''
  const now = new Date()
  const sameDay =
    date.getFullYear() === now.getFullYear()
    && date.getMonth() === now.getMonth()
    && date.getDate() === now.getDate()
  if (sameDay) {
    return `今天 ${pad(date.getHours())}:${pad(date.getMinutes())}`
  }
  return `${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

export type ActivityKind = 'called' | 'active' | 'updated'

/** 带语义的最近活动文案，如「06-17 调用」 */
export function formatActivityLabel(kind: ActivityKind, raw?: string | null): string {
  const when = formatCatalogActivity(raw)
  if (!when) return ''
  const label = kind === 'called' ? '调用' : kind === 'active' ? '活跃' : '更新'
  return `${when} ${label}`
}

/** 解析 catalog 返回的名称列表（数组或逗号分隔字符串） */
export function parseNameList(raw: unknown): string[] {
  if (Array.isArray(raw)) {
    return raw.map((item) => String(item).trim()).filter(Boolean)
  }
  if (typeof raw === 'string' && raw.trim()) {
    return raw.split(/[、,;|]/).map((item) => item.trim()).filter(Boolean)
  }
  return []
}

/** 合并技能/工具/MCP/A2UI 名称，取前 N 个用于卡片预览 */
export function previewBindingNames(
  names: {
    skillNames?: string[]
    toolNames?: string[]
    mcpNames?: string[]
    a2uiNames?: string[]
  },
  limit = 4,
): string[] {
  const merged = [
    ...(names.skillNames ?? []),
    ...(names.toolNames ?? []),
    ...(names.mcpNames ?? []),
    ...(names.a2uiNames ?? []),
  ].filter(Boolean)
  return merged.slice(0, limit)
}

/** 格式化版本号展示 */
export function formatVersionNo(raw?: string | null): string {
  if (!raw?.trim()) return ''
  const v = raw.trim()
  return v.startsWith('v') ? v : `v${v}`
}

function pad(n: number): string {
  return n < 10 ? `0${n}` : String(n)
}
