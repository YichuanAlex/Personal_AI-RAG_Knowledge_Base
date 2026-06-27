import type { MemoryTabId, MemoryTypeEnum } from '@/types/memory'
import { C } from '@/theme/colors'

export interface MemoryTab {
  id: MemoryTabId
  label: string
  type?: MemoryTypeEnum
}

export const MEMORY_TABS: MemoryTab[] = [
  { id: 'all', label: '全部' },
  { id: 'identity', label: '身份', type: 'IDENTITY' },
  { id: 'preference', label: '偏好', type: 'PREFERENCE' },
  { id: 'practice', label: '习惯', type: 'PRACTICE' },
  { id: 'portrait', label: '画像', type: 'PROJECT_PORTRAIT' },
  { id: 'journal', label: '日志', type: 'PROJECT_JOURNAL' },
  { id: 'lesson', label: '教训', type: 'PROJECT_LESSON' },
  { id: 'archived', label: '归档' },
]

export const PORTRAIT_CHAPTERS = [
  '概况与架构',
  '技术栈与决策',
  '协作与流程',
  '进展与里程碑',
] as const

export const MEMORY_TYPE_OPTIONS: { value: MemoryTypeEnum; label: string }[] = [
  { value: 'IDENTITY', label: '身份' },
  { value: 'PREFERENCE', label: '偏好' },
  { value: 'PRACTICE', label: '习惯' },
  { value: 'PROJECT_PORTRAIT', label: '画像' },
  { value: 'PROJECT_JOURNAL', label: '日志' },
  { value: 'PROJECT_LESSON', label: '教训' },
]

export function showSecondaryFilters(tabId: MemoryTabId): boolean {
  return tabId === 'all' || tabId === 'archived'
}

export function showDurationMountColumns(tabId: MemoryTabId): boolean {
  return tabId === 'all' || tabId === 'archived'
}

export function tabToApiTab(tabId: MemoryTabId): MemoryTabId {
  if (tabId === 'archived') return 'all'
  return tabId
}

export function isArchivedTab(tabId: MemoryTabId): boolean {
  return tabId === 'archived'
}

export function isUserLevelType(type: MemoryTypeEnum): boolean {
  return type === 'IDENTITY' || type === 'PREFERENCE' || type === 'PRACTICE'
}

export function isPortraitType(type: MemoryTypeEnum): boolean {
  return type === 'PROJECT_PORTRAIT'
}

export function maxContentLength(type: MemoryTypeEnum): number {
  return type === 'PROJECT_PORTRAIT' ? 3000 : 300
}

export function formatRelativeTime(ms: number): string {
  if (!ms) return '-'
  const diff = Date.now() - ms
  const minute = 60_000
  const hour = 60 * minute
  const day = 24 * hour
  if (diff < minute) return '刚刚'
  if (diff < hour) return `${Math.floor(diff / minute)} 分钟前`
  if (diff < day) return `${Math.floor(diff / hour)} 小时前`
  if (diff < 7 * day) return `${Math.floor(diff / day)} 天前`
  return new Date(ms).toLocaleDateString()
}

export function lastRunBadgeLabel(status?: string): string {
  if (!status || status === 'ACTIVE') return '活跃'
  if (status === 'ARCHIVED') return '已归档'
  return status
}

export function typeBadgeStyle(type: string): { background: string; color: string } {
  switch (type) {
    case 'IDENTITY':
    case 'identity':
      return { background: C.blueSoft, color: C.blue }
    case 'PREFERENCE':
    case 'preference':
      return { background: C.accentSoft, color: C.accentStrong }
    case 'PRACTICE':
    case 'practice':
      return { background: C.amberSoft, color: C.amber }
    case 'PROJECT_PORTRAIT':
    case 'portrait':
      return { background: C.panelAlt, color: C.textDim }
    case 'PROJECT_JOURNAL':
    case 'journal':
      return { background: C.panelAlt, color: C.textMute }
    case 'PROJECT_LESSON':
    case 'lesson':
      return { background: C.redSoft, color: C.red }
    default:
      return { background: C.panelAlt, color: C.textMute }
  }
}
