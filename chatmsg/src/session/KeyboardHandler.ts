/** 键盘处理依赖：inputRef、弹窗是否激活、终端是否打开、标记滚动手势 */
export interface KeyboardHandlerDeps {
  inputRef: () => HTMLDivElement | undefined
  dialogActive: () => boolean
  terminalOpened: () => boolean
  markScrollGesture: () => void
}

/** 会话页全局键盘：输入框外单字符聚焦输入框，Escape 失焦，PageUp/PageDown 等标记滚动手势 */
export class KeyboardHandler {
  /** 处理 keydown：非输入/弹窗/终端时单键聚焦输入框，PageUp/PageDown/Home/End 标记滚动手势 */
  handleKeyDown(deps: KeyboardHandlerDeps, event: KeyboardEvent): void {
    const activeElement = document.activeElement as HTMLElement | undefined
    if (activeElement) {
      const isProtected = activeElement.closest("[data-prevent-autofocus]")
      const isInput =
        /^(INPUT|TEXTAREA|SELECT|BUTTON)$/.test(activeElement.tagName) || activeElement.isContentEditable
      if (isProtected || isInput) return
    }
    if (deps.dialogActive()) return

    const input = deps.inputRef()
    if (activeElement === input) {
      if (event.key === "Escape") input?.blur()
      return
    }

    if (deps.terminalOpened()) return

    if (event.key === "PageUp" || event.key === "PageDown" || event.key === "Home" || event.key === "End") {
      deps.markScrollGesture()
      return
    }

    if (event.key.length === 1 && event.key !== "Unidentified" && !(event.ctrlKey || event.metaKey)) {
      input?.focus()
    }
  }
}
