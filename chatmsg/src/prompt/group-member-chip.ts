import { tagMentionChipsInSubtree } from "./mention-chip"

export const CHATMSG_GROUP_MEMBER_CHIP_ATTR = "data-chatmsg-group-member-chip"
export const CHATMSG_GROUP_MEMBER_CHIP_SEL = `[${CHATMSG_GROUP_MEMBER_CHIP_ATTR}]`
export const CHATMSG_GROUP_MEMBER_CHIP_FOCUS_ATTR = "data-chatmsg-group-member-focus"

const ZWSP = "\u200b"

export type GroupMemberMention = { seatId: string; displayName: string }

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

export function buildGroupMemberChipHtml(seatId: string, displayName: string, focused = false): string {
  const name = escapeText(displayName)
  const focusAttr = focused ? ` ${CHATMSG_GROUP_MEMBER_CHIP_FOCUS_ATTR}="true"` : ""
  return (
    `<span class="prompt-group-member-chip" contenteditable="false" ${CHATMSG_GROUP_MEMBER_CHIP_ATTR} ` +
    `data-seat-id="${escapeAttr(seatId)}" data-display-name="${escapeAttr(displayName)}"${focusAttr}>` +
    `@${name}</span>${ZWSP}`
  )
}

/** 按 DOM 顺序读取全部 @成员 chip（去重保留首次出现顺序） */
export function readGroupMemberMentionsFromComposer(el: HTMLElement): GroupMemberMention[] {
  const out: GroupMemberMention[] = []
  const seen = new Set<string>()
  el.querySelectorAll(CHATMSG_GROUP_MEMBER_CHIP_SEL).forEach((node) => {
    const chip = node as HTMLElement
    const seatId = chip.getAttribute("data-seat-id")?.trim()
    if (!seatId || seen.has(seatId)) return
    seen.add(seatId)
    const displayName = chip.getAttribute("data-display-name")?.trim() ?? seatId
    out.push({ seatId, displayName })
  })
  return out
}

/** @deprecated 请用 readGroupMemberMentionsFromComposer；保留兼容，返回第一个 */
export function readGroupMemberMentionFromComposer(el: HTMLElement): GroupMemberMention | null {
  return readGroupMemberMentionsFromComposer(el)[0] ?? null
}

export function applyGroupMemberChipFocus(el: HTMLElement, focusSeatId: string | null): void {
  el.querySelectorAll(CHATMSG_GROUP_MEMBER_CHIP_SEL).forEach((node) => {
    const chip = node as HTMLElement
    const seatId = chip.getAttribute("data-seat-id")?.trim()
    if (focusSeatId && seatId === focusSeatId) {
      chip.setAttribute(CHATMSG_GROUP_MEMBER_CHIP_FOCUS_ATTR, "true")
    } else {
      chip.removeAttribute(CHATMSG_GROUP_MEMBER_CHIP_FOCUS_ATTR)
    }
  })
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
  const tpl = document.createElement("template")
  tpl.innerHTML = buildGroupMemberChipHtml(seatId, displayName).trim()
  tagMentionChipsInSubtree(tpl.content)
  const html = tpl.innerHTML
  inputApi.replaceRangeWithHtml(triggerStart, end, html)
  el.dispatchEvent(new InputEvent("input", { bubbles: true }))
  const chip = el.querySelector(`${CHATMSG_GROUP_MEMBER_CHIP_SEL}[data-seat-id="${CSS.escape(seatId)}"]`) as HTMLElement | null
  if (chip) focusAfterGroupMemberChip(chip, el)
  else inputApi.focus()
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
