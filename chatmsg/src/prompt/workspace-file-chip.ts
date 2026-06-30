import { tagMentionChipsInSubtree } from "./mention-chip"

export const CHATMSG_WORKSPACE_FILE_CHIP_ATTR = "data-chatmsg-workspace-file-chip"
export const CHATMSG_WORKSPACE_FILE_CHIP_SEL = `[${CHATMSG_WORKSPACE_FILE_CHIP_ATTR}]`

const ZWSP = "\u200b"

export type WorkspaceFileMention = {
  path: string
  name: string
  type: "dir" | "file"
}

function escapeAttr(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/"/g, "&quot;")
    .replace(/</g, "&lt;")
}

function escapeText(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
}

export function isWorkspaceFileChip(el: Element | null | undefined): el is HTMLElement {
  if (!el || !(el instanceof HTMLElement)) return false
  return el.hasAttribute(CHATMSG_WORKSPACE_FILE_CHIP_ATTR)
}

/** 从 composer 读取所有工作区文件 chip（提交时用于生成带 source.text 区间的 file part）。 */
export function readWorkspaceFileChips(el: HTMLElement): WorkspaceFileMention[] {
  return Array.from(el.querySelectorAll(CHATMSG_WORKSPACE_FILE_CHIP_SEL))
    .map((node) => {
      const chip = node as HTMLElement
      const path = chip.getAttribute("data-ws-path")?.trim() ?? ""
      const name = chip.getAttribute("data-ws-name")?.trim() ?? ""
      const type = chip.getAttribute("data-ws-type")?.trim()
      if (!path) return null
      return { path, name, type: type === "dir" ? "dir" : "file" } as WorkspaceFileMention
    })
    .filter((x): x is WorkspaceFileMention => x != null)
}

function displayLabel(name: string, type: "dir" | "file"): string {
  const n = escapeText(name)
  return type === "dir" ? `@${n}/` : `@${n}`
}

export function buildWorkspaceFileChipHtml(path: string, name: string, type: "dir" | "file"): string {
  return (
    `<span class="prompt-workspace-file-chip" contenteditable="false" ${CHATMSG_WORKSPACE_FILE_CHIP_ATTR} ` +
    `data-ws-path="${escapeAttr(path)}" data-ws-name="${escapeAttr(name)}" data-ws-type="${escapeAttr(type)}">` +
    `${displayLabel(name, type)}</span>${ZWSP}`
  )
}

function focusAfterWorkspaceFileChip(chip: HTMLElement, el: HTMLElement): void {
  const range = document.createRange()
  const after = chip.nextSibling
  if (after?.nodeType === Node.TEXT_NODE) {
    range.setStart(after as Text, (after as Text).length)
  } else {
    range.setStartAfter(chip)
  }
  range.collapse(true)
  const sel = window.getSelection()
  if (sel) {
    sel.removeAllRanges()
    sel.addRange(range)
  }
  el.focus()
}

export function insertWorkspaceFileChip(
  el: HTMLElement,
  inputApi: {
    replaceRangeWithHtml: (start: number, end: number, html: string) => void
    getCaretOffset: () => number
    focus: () => void
  },
  triggerStart: number,
  triggerEnd: number,
  path: string,
  name: string,
  type: "dir" | "file",
): void {
  const tpl = document.createElement("template")
  tpl.innerHTML = buildWorkspaceFileChipHtml(path, name, type).trim()
  tagMentionChipsInSubtree(tpl.content)
  inputApi.replaceRangeWithHtml(triggerStart, triggerEnd, tpl.innerHTML)
  el.dispatchEvent(new InputEvent("input", { bubbles: true }))
  // 用 find 替代 CSS.escape 属性选择器：绝对路径含 '/' 时 CSS.escape 会过度转义导致匹配失败
  const chip = Array.from(
    el.querySelectorAll(CHATMSG_WORKSPACE_FILE_CHIP_SEL),
  ).find((c) => (c as HTMLElement).getAttribute("data-ws-path") === path) as
    | HTMLElement
    | null
  if (chip) focusAfterWorkspaceFileChip(chip, el)
  else inputApi.focus()
}

export function insertWorkspaceFileChipAtCaret(
  el: HTMLElement,
  inputApi: {
    replaceRangeWithHtml: (start: number, end: number, html: string) => void
    getCaretOffset: () => number
    focus: () => void
  },
  path: string,
  name: string,
  type: "dir" | "file",
): void {
  const end = inputApi.getCaretOffset()
  insertWorkspaceFileChip(el, inputApi, end, end, path, name, type)
}

/** 提交/展示用：将工作空间 chip 转为纯文本 `@path` */
export function materializeWorkspaceFileChipsInClone(root: ParentNode): void {
  if (!(root instanceof HTMLElement)) return
  root.querySelectorAll(CHATMSG_WORKSPACE_FILE_CHIP_SEL).forEach((node) => {
    const chip = node as HTMLElement
    const path = chip.getAttribute("data-ws-path")?.trim() ?? ""
    const type = chip.getAttribute("data-ws-type")?.trim()
    let mention = path ? `@${path}` : (chip.textContent ?? "")
    if (type === "dir" && mention && !mention.endsWith("/")) mention += "/"
    const bridge = chip.nextSibling
    if (bridge?.nodeType === Node.TEXT_NODE) {
      const t = bridge as Text
      if (t.data === ZWSP) bridge.remove()
      else if (t.data.startsWith(ZWSP)) t.deleteData(0, 1)
    }
    chip.replaceWith(document.createTextNode(mention))
  })
}
