/**
 * 单轮会话根视图入参（用户消息 + 助手时间线 + 操作栏）
 */

import type { ReasoningDisplay } from "../session/types"

export type { ReasoningDisplay }

export interface ViewProps {
  sessionID: string
  sessionTitle?: string
  messageID: string
  lastUserMessageID?: string
  /** 外部传入的完整回复文案（如分享页整条 turn 的全文），有则覆盖默认「最后一段 text」 */
  responseText?: string
  onUserInteracted?: () => void
  classes?: {
    root?: string
    content?: string
    container?: string
  }
  /** "chat" 启用聊天气泡模式（头像、对齐、操作栏），默认 "default" */
  variant?: "default" | "chat"
  botName?: string
  botAvatar?: string
  userAvatar?: string
  userName?: string
  onExportDocx?: (messageID: string) => void
  onExportPdf?: (messageID: string) => void
  onShare?: (messageID: string) => void
  onSaveLocal?: (messageID: string) => void
  onExtractSql?: (messageID: string) => void
  onThumbsUp?: (messageID: string) => void
  onThumbsDown?: (messageID: string) => void
  /** 是否显示每轮对话底部的操作按钮，默认 true */
  showTurnActions?: boolean
  /** 是否显示文件变更 accordion，默认 false */
  showDiffs?: boolean
  /**
   * 推理过程展示布局：viewport=收进过程视口（默认）；inline=时间线平铺
   */
  reasoningDisplay?: ReasoningDisplay
}