import { tagMentionChipsInSubtree } from "./mention-chip"

export const CHATMSG_GROUP_MEMBER_CHIP_ATTR = "data-chatmsg-group-member-chip"
export const CHATMSG_GROUP_MEMBER_CHIP_SEL = `[${CHATMSG_GROUP_MEMBER_CHIP_ATTR}]`

const ZWSP = "\u200b"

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

export function isGroupMemberChip(el: Element | null | undefined): el is HTMLElement {
  if (!el || !(el instanceof HTMLElement)) return false
  return el.hasAttribute(CHATMSG_GROUP_MEMBER_CHIP_ATTR)
}

export function buildGroupMemberChipHtml(seatId: string, displayName: string): string {
  const name = escapeText(displayName)
  return (
    `<span class="prompt-group-member-chip" contenteditable="false" ${CHATMSG_GROUP_MEMBER_CHIP_ATTR} ` +
    `data-seat-id="${escapeAttr(seatId)}" data-display-name="${escapeAttr(displayName)}">` +
    `@${name}</span>${ZWSP}`
  )
}

export function readGroupMemberMentionFromComposer(el: HTMLElement): { seatId: string; displayName: string } | null {
  const chip = el.querySelector(CHATMSG_GROUP_MEMBER_CHIP_SEL) as HTMLElement | null
  if (!chip) return null
  const seatId = chip.getAttribute("data-seat-id")?.trim()
  const displayName = chip.getAttribute("data-display-name")?.trim() ?? seatId ?? ""
  if (!seatId) return null
  return { seatId, displayName }
}

function focusAfterGroupMemberChip(chip: HTMLElement, el: HTMLElement): void {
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

export function removeAllGroupMemberChips(el: HTMLElement): void {
  el.querySelectorAll(CHATMSG_GROUP_MEMBER_CHIP_SEL).forEach((node) => {
    const chip = node as HTMLElement
    const bridge = chip.nextSibling
    if (bridge?.nodeType === Node.TEXT_NODE && (bridge as Text).data === ZWSP) {
      bridge.remove()
    }
    chip.remove()
  })
}

/** 在输入框内插入 @成员 chip（微信式，单条消息仅保留一个点名） */
export function insertGroupMemberChipIntoComposer(
  el: HTMLElement,
  seatId: string,
  displayName: string,
): void {
  removeAllGroupMemberChips(el)

  const tpl = document.createElement("template")
  tpl.innerHTML = buildGroupMemberChipHtml(seatId, displayName).trim()
  tagMentionChipsInSubtree(tpl.content)
  const frag = tpl.content

  const sel = window.getSelection()
  const range =
    sel && sel.rangeCount > 0 && el.contains(sel.anchorNode)
      ? sel.getRangeAt(0).cloneRange()
      : null

  if (range) {
    range.deleteContents()
    range.insertNode(frag)
    const chip = el.querySelector(CHATMSG_GROUP_MEMBER_CHIP_SEL) as HTMLElement | null
    if (chip) focusAfterGroupMemberChip(chip, el)
    else el.focus()
    el.dispatchEvent(new InputEvent("input", { bubbles: true }))
    return
  }

  el.appendChild(frag)
  const chip = el.querySelector(CHATMSG_GROUP_MEMBER_CHIP_SEL) as HTMLElement | null
  if (chip) focusAfterGroupMemberChip(chip, el)
  else el.focus()

  el.dispatchEvent(new InputEvent("input", { bubbles: true }))
}

export function insertGroupMemberChip(
  el: HTMLElement,
  inputApi: {
    replaceRangeWithHtml: (start: number, end: number, html: string) => void
    getCaretOffset: () => number
    focus: () => void
  },
  triggerStart: number,
  seatId: string,
  displayName: string,
): void {
  const end = inputApi.getCaretOffset()
  removeAllGroupMemberChips(el)
  const tpl = document.createElement("template")
  tpl.innerHTML = buildGroupMemberChipHtml(seatId, displayName).trim()
  tagMentionChipsInSubtree(tpl.content)
  const html = tpl.innerHTML
  inputApi.replaceRangeWithHtml(triggerStart, end, html)
  inputApi.focus()
}

export function stripGroupMemberChipsFromClone(root: ParentNode): void {
  if (!(root instanceof HTMLElement)) return
  root.querySelectorAll(CHATMSG_GROUP_MEMBER_CHIP_SEL).forEach((node) => {
    const chip = node as HTMLElement
    const bridge = chip.nextSibling
    if (bridge?.nodeType === Node.TEXT_NODE && (bridge as Text).data === ZWSP) {
      bridge.remove()
    }
    chip.remove()
  })
}

/** 提交/展示用：将 @成员 chip 转为纯文本 `@displayName `，保留在消息气泡中 */
export function materializeGroupMemberChipsInClone(root: ParentNode): void {
  if (!(root instanceof HTMLElement)) return
  root.querySelectorAll(CHATMSG_GROUP_MEMBER_CHIP_SEL).forEach((node) => {
    const chip = node as HTMLElement
    const displayName =
      chip.getAttribute("data-display-name")?.trim() ||
      chip.textContent?.replace(/^@/, "").trim() ||
      ""
    const mention = displayName ? `@${displayName} ` : (chip.textContent ?? "")
    const bridge = chip.nextSibling
    if (bridge?.nodeType === Node.TEXT_NODE) {
      const t = bridge as Text
      if (t.data === ZWSP) bridge.remove()
      else if (t.data.startsWith(ZWSP)) t.deleteData(0, 1)
    }
    chip.replaceWith(document.createTextNode(mention))
  })
}
