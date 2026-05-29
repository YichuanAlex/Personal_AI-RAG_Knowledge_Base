import type { FileDiff } from "../shared/sdk/client"
import type { SelectedLineRange } from "../shared/types/file-workspace"
import type { LineComment } from "../runtime/providers/CommentsProvider"

/** 用于 handoff 的会话快照 */
export type HandoffSession = {
  prompt: string
  files: Record<string, SelectedLineRange | null>
}

/** Diff 展示样式 */
export type DiffStyle = "unified" | "split"

/** 会话 Review 标签页的 props */
export interface SessionReviewTabProps {
  diffs: () => FileDiff[]
  view: () => {
    setScroll: (key: string, value: { x: number; y: number }) => void
    scroll?: (key: string) => { x: number; y: number } | undefined
    review: { open: () => string[] | undefined; setOpen: (open: string[]) => void }
  }
  diffStyle: DiffStyle
  onDiffStyleChange?: (style: DiffStyle) => void
  onViewFile?: (file: string) => void
  onLineComment?: (comment: {
    file: string
    selection: SelectedLineRange
    comment: string
    preview?: string
  }) => void
  comments?: LineComment[]
  focusedComment?: { file: string; id: string } | null
  onFocusedCommentChange?: (focus: { file: string; id: string } | null) => void
  focusedFile?: string
  onScrollRef?: (el: HTMLDivElement) => void
  classes?: {
    root?: string
    header?: string
    container?: string
  }
}

/** 会话页 UI store 形状（用于类型标注） */
export interface SessionUIStore {
  promptHeight: number
  messageId: string | undefined
  turnStart: number
  expanded: Record<string, boolean>
  newSessionWorktree: string
  reviewScroll: HTMLDivElement | undefined
  activeDiff: string | undefined
}

/** 添加评论到上下文的入参 */
export interface AddCommentToContextInput {
  file: string
  selection: SelectedLineRange
  comment: string
  preview?: string
  origin?: "review" | "file"
}

/** 权限请求一次/总是/拒绝 */
export type PermissionResponse = "once" | "always" | "reject"

/** reasoning 显示模式（跨 turn / 会话 UI 共用） */
export type ReasoningDisplay = "hidden" | "auto-collapse" | "always"

// ===== 应用路由/模式类型（从 demo/types.ts 下沉） =====
/** 应用运行模式 */
export type AppMode = "demo" | "agentrt"

/** 首屏模式检测结果 */
export type AppInitialDetect = {
  mode: AppMode
  encodedDir?: string
  sessionId?: string
  routeIsNew?: boolean
}
