/** contenteditable 内文本偏移 → DOM 文本节点（与 PromptInput 偏移语义一致） */
function collectTextNodes(el: HTMLElement): Text[] {
  const acc: Text[] = []
  const w = document.createTreeWalker(el, NodeFilter.SHOW_TEXT)
  let n: Node | null
  while ((n = w.nextNode())) acc.push(n as Text)
  return acc
}

function textNodeUnitLength(t: Text): number {
  return (t.textContent ?? "").replace(/\r\n/g, "\n").length
}

function resolveOffsetToTextPoint(
  el: HTMLElement,
  offset: number,
  mode: "start" | "end",
): { node: Text; o: number } | null {
  const nodes = collectTextNodes(el)
  if (nodes.length === 0) {
    const t = document.createTextNode("")
    el.appendChild(t)
    return { node: t, o: 0 }
  }
  let acc = 0
  for (let i = 0; i < nodes.length; i++) {
    const t = nodes[i]
    const len = textNodeUnitLength(t)
    if (offset < acc + len) {
      return { node: t, o: offset - acc }
    }
    if (offset === acc + len) {
      if (mode === "start" && i + 1 < nodes.length) {
        return { node: nodes[i + 1], o: 0 }
      }
      return { node: t, o: len }
    }
    acc += len
  }
  const last = nodes[nodes.length - 1]
  return { node: last, o: textNodeUnitLength(last) }
}

function caretRectFromRange(range: Range): DOMRect | null {
  const r = range.cloneRange()
  r.collapse(true)
  const rects = r.getClientRects()
  if (rects.length > 0) {
    const last = rects[rects.length - 1]
    if (last.width > 0 || last.height > 0) return last
  }
  const box = r.getBoundingClientRect()
  if (box.height > 0) return box

  const marker = document.createElement("span")
  marker.textContent = "\u200b"
  marker.setAttribute("data-caret-measure", "1")
  try {
    r.insertNode(marker)
    const mr = marker.getBoundingClientRect()
    marker.remove()
    if (mr.width > 0 || mr.height > 0) return mr
  } catch {
    marker.remove()
  }
  return box.width > 0 || box.height > 0 ? box : null
}

/** 将全文偏移转为视口内 caret 矩形（用于 @ 弹层锚点） */
export function getCaretRectAtTextOffset(el: HTMLElement, offset: number): DOMRect | null {
  const point = resolveOffsetToTextPoint(el, offset, "end")
  if (!point) return null
  const range = document.createRange()
  range.setStart(point.node, point.o)
  range.collapse(true)
  return caretRectFromRange(range)
}

/**
 * 优先用当前选区（输入中实时光标），否则回退到 trigger 记录的文本偏移。
 */
export function getComposerCaretRect(
  inputEl: HTMLElement,
  fallbackTextOffset?: number,
): DOMRect | null {
  const sel = window.getSelection()
  if (sel && sel.rangeCount > 0) {
    const range = sel.getRangeAt(0)
    if (inputEl.contains(range.startContainer)) {
      const rect = caretRectFromRange(range)
      if (rect) return rect
    }
  }
  if (fallbackTextOffset != null && fallbackTextOffset >= 0) {
    return getCaretRectAtTextOffset(inputEl, fallbackTextOffset)
  }
  return null
}

export type CaretAnchorPoint = { x: number; y: number; height: number }

export function caretRectToAnchor(rect: DOMRect): CaretAnchorPoint {
  return {
    x: rect.left + rect.width / 2,
    y: rect.top,
    height: rect.height || 18,
  }
}

/** 以字符矩形右上角为锚点（弹层左缘对齐 @ 右缘） */
export function caretRectToAnchorTopRight(rect: DOMRect): CaretAnchorPoint {
  return {
    x: rect.right,
    y: rect.top,
    height: rect.height || 18,
  }
}

/** @ 触发符在输入框内的矩形（triggerStart 为 @ 起点文本偏移） */
export function getMentionTriggerRect(el: HTMLElement, triggerStart: number): DOMRect | null {
  const start = getCaretRectAtTextOffset(el, triggerStart)
  if (!start) return null
  const after = getCaretRectAtTextOffset(el, triggerStart + 1)
  if (!after) return start
  const left = start.left
  const top = Math.min(start.top, after.top)
  const right = Math.max(start.right, after.left)
  const bottom = Math.max(start.bottom, after.bottom)
  const width = Math.max(right - left, start.width || 8)
  const height = Math.max(bottom - top, start.height || 18)
  return new DOMRect(left, top, width, height)
}

const POPUP_MIN_W = 260
const POPUP_MAX_W = 320
const VIEWPORT_EDGE = 12
const CARET_GAP = 10
const BEAK_SIZE = 10
const BEAK_EDGE = 18

export type MentionPopupLayout = {
  popup: Record<string, string>
  beak: Record<string, string>
}

/** 以插入符为锚点，计算弹层 fixed 坐标与小三角相对位置 */
export function layoutMentionPopupAboveCaret(
  anchor: CaretAnchorPoint,
  popupWidth = POPUP_MAX_W,
): MentionPopupLayout {
  const vw = typeof window !== "undefined" ? window.innerWidth : 1024
  const vh = typeof window !== "undefined" ? window.innerHeight : 768
  const width = Math.min(POPUP_MAX_W, Math.max(POPUP_MIN_W, popupWidth))

  let left = anchor.x - width / 2
  left = Math.max(VIEWPORT_EDGE, Math.min(left, vw - width - VIEWPORT_EDGE))

  const bottom = vh - anchor.y + CARET_GAP

  let beakLeft = anchor.x - left
  beakLeft = Math.max(BEAK_EDGE, Math.min(beakLeft, width - BEAK_EDGE))

  return {
    popup: {
      position: "fixed",
      left: `${left}px`,
      bottom: `${bottom}px`,
      width: `${width}px`,
    },
    beak: {
      left: `${beakLeft}px`,
      marginLeft: `${-BEAK_SIZE / 2}px`,
    },
  }
}

/** 弹层左缘对齐 @ 右上角，向上展开（不居中） */
export function layoutMentionPopupAtCaretTopRight(
  anchor: CaretAnchorPoint,
  popupWidth = POPUP_MAX_W,
): MentionPopupLayout {
  const vw = typeof window !== "undefined" ? window.innerWidth : 1024
  const vh = typeof window !== "undefined" ? window.innerHeight : 768
  const width = Math.min(POPUP_MAX_W, Math.max(POPUP_MIN_W, popupWidth))

  let left = anchor.x
  left = Math.max(VIEWPORT_EDGE, Math.min(left, vw - width - VIEWPORT_EDGE))

  const bottom = vh - anchor.y + CARET_GAP

  let beakLeft = anchor.x - left
  beakLeft = Math.max(BEAK_EDGE, Math.min(beakLeft, width - BEAK_EDGE))

  return {
    popup: {
      position: "fixed",
      left: `${left}px`,
      bottom: `${bottom}px`,
      width: `${width}px`,
    },
    beak: {
      left: `${beakLeft}px`,
      marginLeft: `${-BEAK_SIZE / 2}px`,
    },
  }
}
