/**
 * 单轮会话根视图入参（用户消息 + 助手时间线 + 操作栏）
 *
 * 自路线 1 重构以来：单轮内容采用「扁平时间线」渲染（reasoning/tool/text 严格按时间序），
 * 不再有「步骤区/回复汇总区」双区结构。
 *
 * reasoning 展示模式不再由父组件传入，统一由 TurnView 内部从后端配置
 * `sync.data.config.ui.timeline.reasoning_display` 推导（hidden | auto-collapse | always）。
 */

export type { ReasoningDisplay } from "../session/types"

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
  /** 是否显示每轮对话底部的操作按钮，默认 false */
  showTurnActions?: boolean
  /** 是否显示文件变更 accordion，默认 false */
  showDiffs?: boolean
}