/** 库内自动写入；宿主插入 chip 时只需 `contenteditable="false"`，无需额外属性或类名 */
export const CHATMSG_MENTION_CHIP_ATTR = "data-chatmsg-mention-chip"

export const CHATMSG_MENTION_CHIP_SEL = `[${CHATMSG_MENTION_CHIP_ATTR}]`

function isContentEditableFalse(el: Element): boolean {
  return el instanceof HTMLElement && el.contentEditable === "false"
}

/** 为子树内尚未标记的 `contenteditable="false"` 节点打上库内标记 */
export function tagMentionChipsInSubtree(root: ParentNode): void {
  const nodes =
    root instanceof DocumentFragment
      ? root.querySelectorAll('[contenteditable="false"]')
      : root.querySelectorAll(
          `[contenteditable="false"]:not([${CHATMSG_MENTION_CHIP_ATTR}]):not([data-chatmsg-skill-chip])`,
        )
  nodes.forEach((el) => {
    if (isContentEditableFalse(el)) {
      el.setAttribute(CHATMSG_MENTION_CHIP_ATTR, "")
    }
  })
}

export function isMentionChip(el: Element | null | undefined): el is HTMLElement {
  if (!el || !(el instanceof HTMLElement)) return false
  return el.hasAttribute(CHATMSG_MENTION_CHIP_ATTR) || isContentEditableFalse(el)
}