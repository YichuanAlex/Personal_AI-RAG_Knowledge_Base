import type { UserMessage } from "../shared/sdk"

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
}
