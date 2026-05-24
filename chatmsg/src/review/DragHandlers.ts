import { SolidDndDraggable, type DragEvent } from "../runtime/stubs/SolidDndDraggable"
import type { LocalPTY } from "../shared/types/terminal"

/** 拖拽处理依赖：设置当前拖拽中的消息/终端 id、tabs/terminal 的 all 与 move */
export interface DragHandlerDeps {
  setActiveDraggable: (id: string | undefined) => void
  setActiveTerminalDraggable: (id: string | undefined) => void
  tabs: () => { all: () => string[]; move: (id: string, index: number) => void }
  terminal: {
    all: () => LocalPTY[]
    move: (id: string, index: number) => void
    active: () => string | undefined
  }
}

/** 消息标签页与终端标签的拖拽排序处理 */
export class DragHandlers {
  /** 开始拖拽时记录当前拖拽项 id（消息标签） */
  handleDragStart(deps: DragHandlerDeps, event: unknown): void {
    const id = SolidDndDraggable.getId(event)
    if (!id) return
    deps.setActiveDraggable(id)
  }

  /** 拖拽经过时根据 droppable 移动标签顺序 */
  handleDragOver(deps: DragHandlerDeps, event: DragEvent): void {
    const { draggable, droppable } = event
    if (draggable && droppable) {
      const currentTabs = deps.tabs().all()
      const fromId = String(draggable.id)
      const toId = String(droppable.id)
      const fromIndex = currentTabs?.indexOf(fromId)
      const toIndex = currentTabs?.indexOf(toId)
      if (fromIndex !== toIndex && toIndex !== undefined) {
        deps.tabs().move(fromId, toIndex)
      }
    }
  }

  /** 拖拽结束清除 activeDraggable */
  handleDragEnd(deps: DragHandlerDeps): void {
    deps.setActiveDraggable(undefined)
  }

  /** 开始拖拽终端标签时记录 id */
  handleTerminalDragStart(deps: DragHandlerDeps, event: unknown): void {
    const id = SolidDndDraggable.getId(event)
    if (!id) return
    deps.setActiveTerminalDraggable(id)
  }

  /** 终端拖拽经过时移动终端顺序 */
  handleTerminalDragOver(deps: DragHandlerDeps, event: DragEvent): void {
    const { draggable, droppable } = event
    if (draggable && droppable) {
      const terminals = deps.terminal.all()
      const fromId = String(draggable.id)
      const toId = String(droppable.id)
      const fromIndex = terminals.findIndex((t: LocalPTY) => t.id === fromId)
      const toIndex = terminals.findIndex((t: LocalPTY) => t.id === toId)
      if (fromIndex !== -1 && toIndex !== -1 && fromIndex !== toIndex) {
        deps.terminal.move(fromId, toIndex)
      }
    }
  }

  /** 终端拖拽结束后清除 active 并聚焦当前激活终端 */
  handleTerminalDragEnd(deps: DragHandlerDeps): void {
    deps.setActiveTerminalDraggable(undefined)
    const activeId = deps.terminal.active()
    if (!activeId) return
    setTimeout(() => {
      const wrapper = document.getElementById(`terminal-wrapper-${activeId}`)
      const element = wrapper?.querySelector('[data-component="terminal"]') as HTMLElement
      if (!element) return
      const textarea = element.querySelector("textarea") as HTMLTextAreaElement
      if (textarea) {
        textarea.focus()
        return
      }
      element.focus()
      element.dispatchEvent(new PointerEvent("pointerdown", { bubbles: true, cancelable: true }))
    }, 0)
  }
}
