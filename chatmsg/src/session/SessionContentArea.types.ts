import type { SessionPageDeps, SessionPageState, SessionPageHandlers } from "../sespage/SessionPage.types"
import type { ReasoningDisplay } from "./types"

export interface SessionContentAreaProps {
  deps: SessionPageDeps
  state: SessionPageState
  handlers: SessionPageHandlers
  hideTitleBar?: boolean
  /** 与 SessionMainColumn.contentBg 一致时，滚动区「纸张」背景与之统一 */
  contentBg?: string
  /** 为 true 时底部与输入区同列融合：仅顶部圆角、由外层容器承担列宽与水平留白 */
  dockPrompt?: boolean
  /** 一体布局且顶部有标题栏时：滚动区顶边不带圆角，避免与标题重复一层「卡片顶」 */
  dockPromptFlatTop?: boolean
  showTurnActions?: boolean
  /** 是否显示文件变更 accordion，默认 false */
  showDiffs?: boolean
  /** 推理过程展示布局，默认 viewport */
  reasoningDisplay?: ReasoningDisplay
  onExportDocx: (msgID: string) => void
  onExportPdf: (msgID: string) => void
  onShare: (msgID: string) => void
  onSaveLocal: (msgID: string) => void
  onExtractSql?: (msgID: string) => void
  onSaveAsQuery?: () => void
  onShareSession?: () => void
  onInjectPrompt?: (text: string) => void
  turnIdentity: {
    botName?: string
    userName?: string
    userAvatar?: string
    botAvatar?: string
  }
}
