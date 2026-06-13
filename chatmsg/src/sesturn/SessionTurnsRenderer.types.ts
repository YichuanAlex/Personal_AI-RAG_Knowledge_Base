import type { UserMessage } from "../shared/sdk"
import type { ReasoningDisplay } from "../session/types"

export interface SessionTurnsRendererProps {
  sessionID: string
  messages: UserMessage[]
  lastUserMessageID?: string
  responseTextMap?: Record<string, string>
  variant?: "default" | "chat"
  botName?: string
  botAvatar?: string
  userAvatar?: string
  userName?: string
  sessionTitle?: string
  turnClasses?: { root?: string; content?: string; container?: string }
  anchorFn?: (id: string) => string
  wrapperClassList?: (messageID: string) => Record<string, boolean>
  /** 当前视口/scroll spy 对应的用户消息 id（高亮时间轴圆点） */
  activeMessageID?: string
  /** 点击时间轴圆点跳转到对应 turn */
  onNavigateToTurn?: (messageID: string) => void
  /** 是否显示左侧竖向时间轴，默认 true */
  showTurnRail?: boolean
  onExportDocx?: (messageID: string) => void
  onExportPdf?: (messageID: string) => void
  onShare?: (messageID: string) => void
  onSaveLocal?: (messageID: string) => void
  onExtractSql?: (messageID: string) => void
  onThumbsUp?: (messageID: string) => void
  onThumbsDown?: (messageID: string) => void
  /** 是否显示每轮对话底部的操作按钮，默认 false */
  showTurnActions?: boolean
  /** 是否显示文件变更 accordion，默认 false */
  showDiffs?: boolean
  /** 推理过程展示布局，默认 viewport */
  reasoningDisplay?: ReasoningDisplay
}
