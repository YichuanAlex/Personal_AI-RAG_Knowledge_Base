import type { Component } from "vue"

/** 标题栏菜单扩展项 */
export interface TitleBarMenuItem {
  label: string
  handler: () => void
}

export interface SessionTitleBarProps {
  sessionID: string | undefined
  parentID: string | undefined
  title: string | undefined
  editing: boolean
  draft: string
  saving: boolean
  menuOpen: boolean
  pendingRename: boolean
  centered: boolean
  language: { t: (key: string, params?: Record<string, string | number>) => string }
  onNavigateBack: () => void
  onTitleDblClick: () => void
  onTitleInput: (value: string) => void
  onTitleKeyDown: (event: KeyboardEvent) => void
  onTitleBlur: () => void
  setTitleRef: (el: HTMLInputElement | undefined) => void
  onMenuOpenChange: (open: boolean) => void
  onCloseAutoFocus: (event: Event) => void
  onRename: () => void
  onArchive: (id: string) => void
  onDelete: (id: string) => Promise<void>
  onInjectPrompt?: () => void
  onShareSession?: () => void
  dialogShow: (fn: () => Component) => void
  /** 菜单扩展项，追加到默认菜单项之后 */
  extraMenuItems?: TitleBarMenuItem[]
}
