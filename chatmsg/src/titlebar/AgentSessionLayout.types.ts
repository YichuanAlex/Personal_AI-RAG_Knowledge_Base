import type { Component } from "vue"
import type { CommandOption } from "../runtime/providers/CommandProvider"

export interface AgentSessionTurnIdentity {
  botName?: string
  botAvatar?: string
  userAvatar?: string
  userName?: string
}

export interface AgentSaveQueryDialogProps {
  directory: string
  initialName?: string
  initialSqlList?: string[]
  analyzePromise?: Promise<{
    sqls: string[]
    sqlTitles: string[]
    suggestedName: string
    suggestedDescription: string
    suggestedTags: string[]
    generated?: boolean
  }>
  defaultScope?: "personal" | "library"
  userId?: string
  onSaved?: () => void
}

/** 宿主注入的会话页布局片段（顶栏、新建视图、页签组件等） */
export interface AgentSessionLayoutConfig {
  Header: Component
  NewSessionView: Component
  NewSessionWelcome?: Component
  setScrollRef?: (el: HTMLDivElement | undefined) => void
  modelSelectorHideSearchBar?: boolean
  showFileTree?: boolean
  showTerminal?: boolean
  extraCommands?: CommandOption[]
  overrideCommand?: (id: string) => CommandOption | undefined
  contextPanelEnabled?: () => boolean
  showInContentTitleBar?: boolean
  SaveQueryDialog?: Component
  turnIdentity?: () => AgentSessionTurnIdentity
  SortableTab?: Component<{ tab: string; onTabClose: (tab: string) => void }>
  FileVisual?: Component<{ path: string; active?: boolean }>
  SessionContextTab?: Component
  SortableTerminalTab?: Component
}
