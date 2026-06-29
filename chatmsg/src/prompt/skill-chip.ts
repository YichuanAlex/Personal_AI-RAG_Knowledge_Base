import type { AgentSkillItem } from "../session/SkillSessionApi"
import { isGroupMemberChip, materializeGroupMemberChipsInClone } from "./group-member-chip"
import {
  isWorkspaceFileChip,
  materializeWorkspaceFileChipsInClone,
  readWorkspaceFileChips,
  type WorkspaceFileMention,
} from "./workspace-file-chip"
import { isMentionChip, tagMentionChipsInSubtree } from "./mention-chip"
import { recoverSkillsFromLeakedText } from "./skillMessageDisplay"

export const CHATMSG_SKILL_CHIP_ATTR = "data-chatmsg-skill-chip"
export const CHATMSG_SKILL_CHIP_SEL = `[${CHATMSG_SKILL_CHIP_ATTR}]`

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

export function isSkillChip(el: Element | null | undefined): boolean {
  if (!el || !(el instanceof HTMLElement)) return false
  return el.hasAttribute(CHATMSG_SKILL_CHIP_ATTR)
}

export function isComposerChip(el: Element | null | undefined): el is HTMLElement {
  return isMentionChip(el) || isSkillChip(el) || isGroupMemberChip(el) || isWorkspaceFileChip(el)
}

export function buildSkillChipHtml(skill: AgentSkillItem): string {
  const name = escapeText(skill.name)
  const title = escapeAttr(skill.description ?? skill.name)
  const trigger = skill.trigger ? escapeAttr(skill.trigger) : ""
  return (
    `<span class="prompt-skill-chip-inline" contenteditable="false" ${CHATMSG_SKILL_CHIP_ATTR} ` +
    `data-skill-name="${escapeAttr(skill.name)}"` +
    (trigger ? ` data-skill-trigger="${trigger}"` : "") +
    ` title="${title}">` +
    `<span class="prompt-skill-chip-inline__glyph" aria-hidden="true">▣</span>` +
    `<span class="prompt-skill-chip-inline__name">${name}</span>` +
    `<span class="prompt-skill-chip-inline__remove" data-skill-remove role="button" aria-label="remove">×</span>` +
    `</span>${ZWSP}`
  )
}

export function findSkillChip(root: ParentNode): HTMLElement | null {
  return findAllSkillChips(root)[0] ?? null
}

export function findAllSkillChips(root: ParentNode): HTMLElement[] {
  if (!(root instanceof HTMLElement)) return []
  const byAttr = Array.from(root.querySelectorAll(CHATMSG_SKILL_CHIP_SEL)) as HTMLElement[]
  const byClass = Array.from(
    root.querySelectorAll(".prompt-skill-chip-inline:not([data-chatmsg-skill-chip])"),
  ) as HTMLElement[]
  const seen = new Set(byAttr)
  for (const el of byClass) {
    if (!seen.has(el)) {
      seen.add(el)
      byAttr.push(el)
    }
  }
  return byAttr
}

function hasSkillChipWithName(el: HTMLElement, name: string): boolean {
  const key = name.trim()
  if (!key) return false
  return findAllSkillChips(el).some((chip) => chip.getAttribute("data-skill-name")?.trim() === key)
}

function skillChipFromElement(chip: HTMLElement): AgentSkillItem | null {
  let name = chip.getAttribute("data-skill-name")?.trim()
  if (!name) {
    name = chip.querySelector(".prompt-skill-chip-inline__name")?.textContent?.trim() ?? ""
  }
  if (!name) return null
  const trigger = chip.getAttribute("data-skill-trigger")?.trim()
  return {
    name,
    trigger: trigger || undefined,
    description: chip.getAttribute("title") || undefined,
  }
}

function insertSkillChipFragment(el: HTMLElement, frag: DocumentFragment, afterChip: HTMLElement | null): void {
  if (!afterChip) {
    if (el.firstChild) el.insertBefore(frag, el.firstChild)
    else el.appendChild(frag)
    return
  }
  let ref: ChildNode | null = afterChip.nextSibling
  if (ref?.nodeType === Node.TEXT_NODE) {
    const t = ref as Text
    if (t.data === ZWSP || t.data.startsWith(ZWSP)) ref = ref.nextSibling
  }
  if (ref) el.insertBefore(frag, ref)
  else el.appendChild(frag)
}

function focusAfterSkillChip(chip: HTMLElement, el: HTMLElement): void {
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

export function removeAllSkillChips(el: HTMLElement): void {
  findAllSkillChips(el).forEach((node) => {
    removeSkillChipNode(node)
  })
}

export function removeSkillChipNode(chip: HTMLElement): void {
  const parent = chip.parentNode
  if (!parent) {
    chip.remove()
    return
  }
  const idx = Array.prototype.indexOf.call(parent.childNodes, chip)
  const bridge = chip.nextSibling
  if (bridge?.nodeType === Node.TEXT_NODE) {
    const t = bridge as Text
    if (t.data === ZWSP) bridge.remove()
    else if (t.data.startsWith(ZWSP)) t.deleteData(0, 1)
  }
  chip.remove()
  const nr = document.createRange()
  const before = idx > 0 ? parent.childNodes[idx - 1] : null
  if (before?.nodeType === Node.TEXT_NODE) {
    nr.setStart(before as Text, (before as Text).length)
  } else {
    nr.setStart(parent, idx)
  }
  nr.collapse(true)
  const sel = window.getSelection()
  if (sel) {
    sel.removeAllRanges()
    sel.addRange(nr)
  }
}

/** 追加技能 chip（下拉每次点选一项；已存在的同名技能不重复插入） */
export function insertSkillChip(el: HTMLElement, skill: AgentSkillItem): void {
  if (hasSkillChipWithName(el, skill.name)) {
    el.focus()
    return
  }
  const tpl = document.createElement("template")
  tpl.innerHTML = buildSkillChipHtml(skill).trim()
  tagMentionChipsInSubtree(tpl.content)
  const lastChip = findAllSkillChips(el).at(-1) ?? null
  insertSkillChipFragment(el, tpl.content, lastChip)
  const newChip = findAllSkillChips(el).at(-1)
  if (newChip) focusAfterSkillChip(newChip, el)
  else el.focus()
}

export function readSkillFromComposer(el: HTMLElement): AgentSkillItem | null {
  return readSkillsFromComposer(el)[0] ?? null
}

export function readSkillsFromComposer(el: HTMLElement): AgentSkillItem[] {
  return findAllSkillChips(el)
    .map((chip) => skillChipFromElement(chip))
    .filter((item): item is AgentSkillItem => item != null)
}

/** 提交用纯文本：去掉技能 chip 与其后 ZWSP，保留用户正文 */
export function getComposerPlainText(
  el: HTMLElement,
  serialize?: (inputEl: HTMLDivElement) => string,
): string {
  const clone = el.cloneNode(true) as HTMLElement
  removeSkillChipNodesFromClone(clone)
  materializeGroupMemberChipsInClone(clone)
  materializeWorkspaceFileChipsInClone(clone)
  if (serialize) {
    return serialize(clone as HTMLDivElement).replace(/\r\n/g, "\n").trim()
  }
  return (clone.innerText ?? "").replace(/\r\n/g, "\n").trim()
}

function removeSkillChipNodeFromClone(chip: HTMLElement): void {
  const bridge = chip.nextSibling
  if (bridge?.nodeType === Node.TEXT_NODE) {
    const t = bridge as Text
    if (t.data === ZWSP) bridge.remove()
    else if (t.data.startsWith(ZWSP)) t.deleteData(0, 1)
  }
  chip.remove()
}

function removeSkillChipNodesFromClone(root: ParentNode): void {
  if (!(root instanceof HTMLElement)) return
  root.querySelectorAll(`${CHATMSG_SKILL_CHIP_SEL}, .prompt-skill-chip-inline`).forEach((node) => {
    removeSkillChipNodeFromClone(node as HTMLElement)
  })
}

export function parseComposerForSubmit(
  el: HTMLElement,
  serialize?: (inputEl: HTMLDivElement) => string,
): { text: string; skills: AgentSkillItem[]; wsChips: WorkspaceFileMention[] } {
  // 在 materialize（clone）前从原 DOM 读取工作区文件 chip，供提交时生成带 source.text 区间的 file part
  const wsChips = readWorkspaceFileChips(el)
  let text = getComposerPlainText(el, serialize)
  let skills = readSkillsFromComposer(el)
  ;({ text, skills } = recoverSkillsFromLeakedText(text, skills))
  return { text, skills, wsChips }
}
