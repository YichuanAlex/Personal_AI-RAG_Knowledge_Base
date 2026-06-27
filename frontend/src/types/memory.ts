export type MemoryTabId =
  | 'all'
  | 'identity'
  | 'preference'
  | 'practice'
  | 'portrait'
  | 'journal'
  | 'lesson'
  | 'archived'

export type MemoryTypeEnum =
  | 'IDENTITY'
  | 'PREFERENCE'
  | 'PRACTICE'
  | 'PROJECT_PORTRAIT'
  | 'PROJECT_JOURNAL'
  | 'PROJECT_LESSON'

export type DurationFilter = 'all' | 'long' | 'short'
export type MountFilter = 'all' | 'global' | 'workspace'

export interface MemoryView {
  id: string
  memoryType: MemoryTypeEnum
  typeLabel: string
  duration: 'long' | 'short'
  durationLabel: string
  mount: 'global' | 'workspace'
  mountLabel: string
  workspaceScope: string
  content: string
  summary: string
  status: 'ACTIVE' | 'ARCHIVED'
  confidence: number
  origin?: 'ui' | 'extract' | 'unknown'
  sourceHint?: string
  createdAt: number
  updatedAt: number
  portraitChapter?: string
}

export interface MemorySummaryView {
  directory: string
  totalMemoryCount: number
  globalCount: number
  workspaceCount: number
  longTermCount: number
  archiveCount?: number
  types?: Record<string, number>
}

export interface MemoryListRequest {
  directory: string
  userId?: string
  keyword?: string
  tab?: MemoryTabId
  duration?: DurationFilter
  mount?: MountFilter
  status?: 'ACTIVE' | 'ARCHIVED' | 'all'
  page?: number
  size?: number
}

export interface MemoryCreatePayload {
  directory: string
  userId?: string
  memoryType: MemoryTypeEnum
  content: string
  portraitChapter?: string
}

export interface MemoryUpdatePayload {
  id: string
  content?: string
  portraitChapter?: string
}

export interface PageResponse<T> {
  content: T[]
  totalElements: number
  totalPages: number
  size: number
  number: number
  first: boolean
  last: boolean
  empty: boolean
}
