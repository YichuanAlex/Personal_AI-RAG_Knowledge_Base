import type { CopyLabels } from "./markdown-types"
import { DomIcons } from "./DomIcons"

/**
 * Markdown 代码块复制按钮 DOM 与事件
 *
 * 为 `<pre>` 包裹 `markdown-code` 容器、挂载复制按钮并处理剪贴板写入。
 */
export class CodeCopyDom {
  /**
   * 创建带复制/已复制双图标的按钮
   *
   * @param labels - 无障碍与 title 文案
   */
  static createCopyButton(labels: CopyLabels): HTMLButtonElement {
    const button = document.createElement("button")
    button.type = "button"
    button.setAttribute("data-component", "icon-button")
    button.setAttribute("data-variant", "secondary")
    button.setAttribute("data-size", "normal")
    button.setAttribute("data-slot", "markdown-copy-button")
    button.setAttribute("aria-label", labels.copy)
    button.setAttribute("title", labels.copy)
    button.appendChild(DomIcons.createIcon(DomIcons.path("copy"), "copy-icon"))
    button.appendChild(DomIcons.createIcon(DomIcons.path("check"), "check-icon"))
    return button
  }

  /**
   * 切换按钮「已复制」视觉与 aria 状态
   *
   * @param button - 复制按钮
   * @param labels - 文案
   * @param copied - 是否处于已复制态
   */
  static setCopyState(button: HTMLButtonElement, labels: CopyLabels, copied: boolean): void {
    if (copied) {
      button.setAttribute("data-copied", "true")
      button.setAttribute("aria-label", labels.copied)
      button.setAttribute("title", labels.copied)
      return
    }
    button.removeAttribute("data-copied")
    button.setAttribute("aria-label", labels.copy)
    button.setAttribute("title", labels.copy)
  }

  /**
   * 在根节点上为所有 pre 增加复制 UI，并绑定点击复制
   *
   * @param root - Markdown 根容器
   * @param labels - 复制按钮文案
   * @returns 卸载函数：移除监听与未触发的 timeout
   */
  static setupCodeCopy(root: HTMLDivElement, labels: CopyLabels): () => void {
    const timeouts = new Map<HTMLButtonElement, ReturnType<typeof setTimeout>>()

    const updateLabel = (button: HTMLButtonElement) => {
      const copied = button.getAttribute("data-copied") === "true"
      CodeCopyDom.setCopyState(button, labels, copied)
    }

    const ensureWrapper = (block: HTMLPreElement) => {
      const parent = block.parentElement
      if (!parent) return
      const wrapped = parent.getAttribute("data-component") === "markdown-code"
      if (wrapped) return
      const wrapper = document.createElement("div")
      wrapper.setAttribute("data-component", "markdown-code")
      parent.replaceChild(wrapper, block)
      wrapper.appendChild(block)
      wrapper.appendChild(CodeCopyDom.createCopyButton(labels))
    }

    const handleClick = async (event: MouseEvent) => {
      const target = event.target
      if (!(target instanceof Element)) return
      const button = target.closest('[data-slot="markdown-copy-button"]')
      if (!(button instanceof HTMLButtonElement)) return
      const code = button.closest('[data-component="markdown-code"]')?.querySelector("code")
      const content = code?.textContent ?? ""
      if (!content) return
      const clipboard = navigator?.clipboard
      if (!clipboard) return
      await clipboard.writeText(content)
      CodeCopyDom.setCopyState(button, labels, true)
      const existing = timeouts.get(button)
      if (existing) clearTimeout(existing)
      const timeout = setTimeout(() => CodeCopyDom.setCopyState(button, labels, false), 2000)
      timeouts.set(button, timeout)
    }

    const blocks = Array.from(root.querySelectorAll("pre"))
    for (const block of blocks) {
      ensureWrapper(block)
    }

    const buttons = Array.from(root.querySelectorAll('[data-slot="markdown-copy-button"]'))
    for (const button of buttons) {
      if (button instanceof HTMLButtonElement) updateLabel(button)
    }

    root.addEventListener("click", handleClick)

    return () => {
      root.removeEventListener("click", handleClick)
      for (const timeout of timeouts.values()) {
        clearTimeout(timeout)
      }
    }
  }
}
