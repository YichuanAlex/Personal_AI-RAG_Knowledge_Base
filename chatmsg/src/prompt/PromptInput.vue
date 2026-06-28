<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from "vue"
import type { Component } from "vue"
import type {
  InlineTriggerSpec,
  InlineTriggerContext,
  InlinePaletteContext,
  PromptInputApi,
  InlineTriggerSubmitResult,
} from "./inline-trigger.types"
import InlineCommandPalette from "./InlineCommandPalette.vue"
import { tagMentionChipsInSubtree } from "./mention-chip"
import { isComposerChip, isSkillChip, removeSkillChipNode } from "./skill-chip"
import { isGroupMemberChip, CHATMSG_GROUP_MEMBER_CHIP_SEL } from "./group-member-chip"
import {
  insertWorkspaceFileChipAtCaret,
} from "./workspace-file-chip"
import {
  WORKSPACE_NODE_DRAG_MIME,
  parseWorkspaceDragPayload,
} from "./workspace-drag"

const props = defineProps<{
  class?: string
  inputRef?: (el: HTMLDivElement) => void
  newSessionWorktree?: string
  onNewSessionWorktreeReset?: () => void
  onSubmit?: () => void
  modelSelectorHideSearchBar?: boolean
  resolveQueryFileContent?: (path: string, directory: string) => Promise<string | null>
  queryListProvider?: () => Promise<
    Array<{ id: string; name: string; scope: "library" | "personal"; userId?: string }>
  >
  placeholder?: string
  sending?: boolean
  onAbort?: () => void
  /** 为 true 时去掉外框与圆角，用于嵌入 PromptArea 一体化 composer，避免双边框 */
  composerEmbedded?: boolean
  /** 内联触发器列表：宿主声明哪些前缀要拦截 */
  inlineTriggers?: InlineTriggerSpec[]
  /**
   * 内联弹窗挂载组件（宿主传入）。若浮层 Teleport 到 `body`，根节点请加 `data-chatmsg-inline-ui`，
   * 以便点击外部区域时与内置命令面板一并关闭（见 PromptInput 文档说明）。
   */
  inlinePopupSlot?: Component
  /** 群组成员列表（@ mention popover，v0.6 P2） */
  members?: Array<{ id: string; displayName: string; avatarUrl?: string }>
  /** 内联触发返回 `{ submitPrompt }` 时调用，与 SessionMainColumn 快捷按钮同源提交 */
  onInlineSubmitPrompt?: (payload: InlineTriggerSubmitResult) => void
  /** composer 内容变化（含 @ chip 增删） */
  onComposerChange?: () => void
  /** 点击 @成员 chip 切换技能/连接器焦点 */
  onGroupMemberChipClick?: (seatId: string) => void
}>()

const root = ref<HTMLDivElement | null>(null)
/** 当前激活的触发上下文（补全/弹窗激活期间保留，关闭时置 null） */
const activeTriggerCtx = ref<InlineTriggerContext | null>(null)
/** 前缀未写完时的命令面板 */
const activePaletteCtx = ref<InlinePaletteContext | null>(null)
const paletteActiveIndex = ref(0)
/** IME 组字中（compositionstart → compositionend） */
const imeComposing = ref(false)
/**
 * compositionend 后可能再收到一次 Enter keydown（macOS）。
 * 若该 keydown 未出现，须在微任务中清除，避免误拦用户下一次回车。
 */
let ignoreNextEnterForSubmit = false
let compositionEndToken = 0

function onCompositionStart() {
  imeComposing.value = true
  ignoreNextEnterForSubmit = false
  compositionEndToken++
}

function onCompositionEnd() {
  imeComposing.value = false
  const token = ++compositionEndToken
  ignoreNextEnterForSubmit = true
  queueMicrotask(() => {
    if (compositionEndToken === token && ignoreNextEnterForSubmit) {
      ignoreNextEnterForSubmit = false
    }
  })
}

/**
 * 本次 Enter 交给输入法，不发送。
 * 组字中不 preventDefault，以免打断 IME；composition 已结束则 preventDefault，避免 contenteditable 插入换行。
 */
function blockEnterSubmitForIme(e: KeyboardEvent): boolean {
  if (e.isComposing || imeComposing.value) return true
  if (e.keyCode === 229) return true
  if (ignoreNextEnterForSubmit) {
    ignoreNextEnterForSubmit = false
    compositionEndToken++
    e.preventDefault()
    return true
  }
  return false
}

function notifyRef() {
  if (props.inputRef && root.value) props.inputRef(root.value)
}

onMounted(notifyRef)
watch(root, notifyRef)

// ===== PromptInputApi =====
function getText(): string {
  return (root.value?.innerText ?? "").replace(/\r\n/g, "\n")
}

function getCaretOffset(): number {
  const el = root.value
  if (!el) return 0
  const sel = window.getSelection()
  if (!sel || sel.rangeCount === 0) return getText().length
  const range = sel.getRangeAt(0)
  const pre = document.createRange()
  pre.selectNodeContents(el)
  pre.setEnd(range.startContainer, range.startOffset)
  return pre.toString().replace(/\r\n/g, "\n").length
}

function setCaretOffset(offset: number): void {
  const el = root.value
  if (!el) return
  const range = document.createRange()
  const sel = window.getSelection()
  if (!sel) return
  let charIndex = 0
  let found = false
  const walk = (node: Node) => {
    if (found) return
    if (node.nodeType === Node.TEXT_NODE) {
      const nextIndex = charIndex + (node as Text).length
      if (nextIndex >= offset) {
        range.setStart(node, offset - charIndex)
        range.collapse(true)
        found = true
        return
      }
      charIndex = nextIndex
    } else {
      for (const child of node.childNodes) walk(child)
    }
  }
  walk(el)
  if (!found) {
    range.selectNodeContents(el)
    range.collapse(false)
  }
  sel.removeAllRanges()
  sel.addRange(range)
}

function replaceRange(start: number, end: number, text: string): void {
  const el = root.value
  if (!el) return
  const current = getText()
  const before = current.slice(0, start)
  const after = current.slice(end)
  el.textContent = before + text + after
  setCaretOffset(start + text.length)
  el.focus()
}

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

function replaceRangeWithHtml(start: number, end: number, html: string): void {
  const el = root.value
  if (!el) return
  const startP = resolveOffsetToTextPoint(el, start, "start")
  const endP = resolveOffsetToTextPoint(el, end, "end")
  if (!startP || !endP) return
  const range = document.createRange()
  range.setStart(startP.node, startP.o)
  range.setEnd(endP.node, endP.o)
  range.deleteContents()
  const tpl = document.createElement("template")
  tpl.innerHTML = html.trim()
  const frag = tpl.content
  tagMentionChipsInSubtree(frag)
  const anchor = frag.lastChild ?? frag.firstChild
  range.insertNode(frag)
  if (anchor?.parentNode) {
    range.setStartAfter(anchor)
    range.collapse(true)
  }
  const sel = window.getSelection()
  if (sel) {
    sel.removeAllRanges()
    sel.addRange(range)
  }
  el.focus()
}

function clearInlineUi(): void {
  activeTriggerCtx.value = null
  activePaletteCtx.value = null
  paletteActiveIndex.value = 0
}

function dismissInlineTrigger(): void {
  clearInlineUi()
}

function dismissInlinePalette(): void {
  activePaletteCtx.value = null
  paletteActiveIndex.value = 0
}

function insertAtCaret(text: string): void {
  const offset = getCaretOffset()
  replaceRange(offset, offset, text)
}

function focus(): void {
  root.value?.focus()
}

function onClick(e: MouseEvent): void {
  const target = e.target as HTMLElement | null
  if (!target) return

  const memberChip = target.closest(CHATMSG_GROUP_MEMBER_CHIP_SEL)
  if (memberChip instanceof HTMLElement) {
    const seatId = memberChip.getAttribute("data-seat-id")?.trim()
    if (seatId) {
      e.preventDefault()
      props.onGroupMemberChipClick?.(seatId)
    }
    return
  }

  if (!target.closest("[data-skill-remove]")) return
  const chip = target.closest("[data-chatmsg-skill-chip]")
  if (chip instanceof HTMLElement) {
    e.preventDefault()
    removeSkillChipNode(chip)
  }
}

/** 不可编辑提及 chip：浏览器常无法在一次退格中删掉，需在边界整颗移除（标记由 replaceRangeWithHtml 自动写入） */
/** 与宿主 chip 尾随 ZWSP 桥接一致，避免「先删 ZWSP、再删 chip、偶发多一次边界退格」 */
const ZWSP = "\u200b"

function removeMentionChipAndZwspBridge(chip: HTMLElement, sel: Selection): void {
  if (isSkillChip(chip)) {
    removeSkillChipNode(chip)
    return
  }
  const parent = chip.parentNode
  if (!parent) return
  const idx = Array.prototype.indexOf.call(parent.childNodes, chip)
  const before = idx > 0 ? parent.childNodes[idx - 1] : null
  const bridge = chip.nextSibling
  if (bridge?.nodeType === Node.TEXT_NODE) {
    const t = bridge as Text
    if (t.data === ZWSP) bridge.remove()
    else if (t.data.startsWith(ZWSP)) t.deleteData(0, 1)
  }
  chip.remove()
  const nr = document.createRange()
  if (before?.nodeType === Node.TEXT_NODE) {
    nr.setStart(before as Text, (before as Text).length)
  } else {
    nr.setStart(parent, idx)
  }
  nr.collapse(true)
  sel.removeAllRanges()
  sel.addRange(nr)
}

/**
 * 折叠选区下退格「左侧」即将被删的是 chip 或 chip 后桥接 ZWSP（Chrome 常把光标放在根上 offset，前一子节点是仅 ZWSP 的文本）
 */
function findMentionChipForCollapsedBackspace(el: HTMLDivElement, range: Range): HTMLElement | null {
  const { startContainer, startOffset } = range

  if (startContainer.nodeType === Node.TEXT_NODE) {
    const tn = startContainer as Text
    const prevChip = tn.previousElementSibling
    if (startOffset === 0 && isComposerChip(prevChip)) {
      return prevChip
    }
    if (
      isComposerChip(prevChip) &&
      tn.length > 0 &&
      tn.data === ZWSP &&
      startOffset === tn.length
    ) {
      return prevChip
    }
    return null
  }

  if (startContainer === el && startOffset > 0) {
    const left = el.childNodes[startOffset - 1] as Element
    if (isComposerChip(left)) {
      return left
    }
    if (left?.nodeType === Node.TEXT_NODE) {
      const t = left as unknown as Text
      const chip = t.previousElementSibling
      if (isComposerChip(chip) && t.length > 0 && t.data === ZWSP) {
        return chip
      }
    }
  }

  return null
}

function tryRemoveAdjacentMentionChip(el: HTMLDivElement, e: KeyboardEvent): boolean {
  if (e.key !== "Backspace" && e.key !== "Delete") return false
  tagMentionChipsInSubtree(el)
  const sel = window.getSelection()
  if (!sel || sel.rangeCount === 0 || !sel.isCollapsed) return false
  const range = sel.getRangeAt(0)
  const { startContainer, startOffset, endContainer, endOffset } = range

  if (e.key === "Backspace") {
    const chip = findMentionChipForCollapsedBackspace(el, range)
    if (chip) {
      e.preventDefault()
      removeMentionChipAndZwspBridge(chip, sel)
      return true
    }
  }

  if (e.key === "Delete") {
    if (endContainer.nodeType === Node.TEXT_NODE) {
      const tn = endContainer as Text
      if (endOffset === tn.length) {
        const nextEl = tn.nextElementSibling
        if (isComposerChip(nextEl)) {
          e.preventDefault()
          removeMentionChipAndZwspBridge(nextEl, sel)
          return true
        }
      }
    }
    if (startContainer === el && startOffset < el.childNodes.length) {
      const next = el.childNodes[startOffset] as Element
      if (isComposerChip(next)) {
        e.preventDefault()
        removeMentionChipAndZwspBridge(next, sel)
        return true
      }
    }
  }

  return false
}

const inputApi: PromptInputApi = {
  getText,
  replaceRange,
  replaceRangeWithHtml,
  dismissInlineTrigger,
  dismissInlinePalette,
  insertAtCaret,
  getCaretOffset,
  setCaretOffset,
  focus,
}

// ===== 前缀检测：词元 + 命令面板 + 精确触发 =====

const sortedTriggers = computed(() =>
  [...(props.inlineTriggers ?? [])].sort((a, b) => b.prefix.length - a.prefix.length),
)

/** 光标所在「当前词」：从左侧最近空白到光标，不含空白 */
function extractCommandToken(fullText: string, caret: number): { tokenStart: number; token: string } | null {
  if (caret <= 0) return null
  let i = caret - 1
  while (i >= 0) {
    const ch = fullText[i]
    if (ch === " " || ch === "\n" || ch === "\t") break
    i--
  }
  const tokenStart = i + 1
  const token = fullText.slice(tokenStart, caret)
  return { tokenStart, token }
}

function tokenHasCommandBoundary(fullText: string, tokenStart: number): boolean {
  if (tokenStart <= 0) return true
  const c = fullText[tokenStart - 1]
  return c === " " || c === "\n" || c === "\t"
}

function dedupeTriggersByPrefix(list: InlineTriggerSpec[]): InlineTriggerSpec[] {
  const seen = new Set<string>()
  const out: InlineTriggerSpec[] = []
  for (const t of list) {
    if (seen.has(t.prefix)) continue
    seen.add(t.prefix)
    out.push(t)
  }
  return out.sort((a, b) => {
    const ao = a.paletteOrder ?? Number.POSITIVE_INFINITY
    const bo = b.paletteOrder ?? Number.POSITIVE_INFINITY
    if (ao !== bo) return ao - bo
    return a.prefix.localeCompare(b.prefix)
  })
}

function triggersForInlineScan(): InlineTriggerSpec[] {
  return sortedTriggers.value
}

function resolveInlineUi(): void {
  activeTriggerCtx.value = null
  activePaletteCtx.value = null
  paletteActiveIndex.value = 0

  const triggers = triggersForInlineScan()
  if (!triggers.length) return

  const fullText = getText()
  const caret = getCaretOffset()
  const tok = extractCommandToken(fullText, caret)
  if (!tok || tok.token.length === 0) return

  const { tokenStart, token } = tok
  if (!tokenHasCommandBoundary(fullText, tokenStart)) return

  const queryStyle = triggers.filter((t) => token.startsWith(t.prefix) && token.length >= t.prefix.length)
  if (queryStyle.length > 0) {
    const tBest = queryStyle.reduce((a, c) => (a.prefix.length >= c.prefix.length ? a : c))
    const ctx: InlineTriggerContext = {
      triggerId: tBest.id,
      prefix: tBest.prefix,
      query: token.slice(tBest.prefix.length),
      fullText,
      triggerRange: { start: tokenStart, end: caret },
      caretOffset: caret,
      inputApi,
    }
    const result = tBest.onTrigger(ctx)
    if (result === false) return
    if (typeof result === "string") {
      replaceRange(ctx.triggerRange.start, ctx.triggerRange.end, result)
      return
    }
    if (
      result
      && typeof result === "object"
      && "submitPrompt" in result
      && typeof (result as { submitPrompt: unknown }).submitPrompt === "string"
    ) {
      const payload = result as InlineTriggerSubmitResult
      const text = String(payload.submitPrompt).trim()
      if (text && props.onInlineSubmitPrompt) {
        clearInlineUi()
        if (root.value) root.value.textContent = ""
        props.onInlineSubmitPrompt(payload)
      }
      return
    }
    activeTriggerCtx.value = ctx
    return
  }

  const prefixStyle = triggers.filter((t) => t.prefix.startsWith(token))
  if (prefixStyle.length === 0) return

  const candidates = dedupeTriggersByPrefix(prefixStyle)
  activePaletteCtx.value = {
    tokenStart,
    tokenEnd: caret,
    token,
    candidates,
  }
  paletteActiveIndex.value = 0
}

function pickPaletteCandidate(index: number): void {
  const pal = activePaletteCtx.value
  if (!pal) return
  const spec = pal.candidates[index]
  if (!spec) return
  replaceRange(pal.tokenStart, pal.tokenEnd, spec.prefix)
  activePaletteCtx.value = null
  paletteActiveIndex.value = 0
  void nextTick(() => {
    resolveInlineUi()
  })
}

function onPaste(e: ClipboardEvent) {
  const text = e.clipboardData?.getData("text/plain")
  if (text == null) return
  e.preventDefault()
  insertAtCaret(text)
}

function setCaretFromDropPoint(clientX: number, clientY: number): boolean {
  const el = root.value
  if (!el) return false
  el.focus()
  const doc = el.ownerDocument
  const pos =
    typeof doc.caretRangeFromPoint === "function"
      ? doc.caretRangeFromPoint(clientX, clientY)
      : typeof (doc as Document & { caretPositionFromPoint?: (x: number, y: number) => { offsetNode: Node; offset: number } | null }).caretPositionFromPoint === "function"
        ? (() => {
            const pos = (doc as Document & { caretPositionFromPoint: (x: number, y: number) => { offsetNode: Node; offset: number } | null }).caretPositionFromPoint(clientX, clientY)
            if (!pos) return null
            const range = doc.createRange()
            range.setStart(pos.offsetNode, pos.offset)
            range.collapse(true)
            return range
          })()
        : null
  if (!pos || !el.contains(pos.startContainer)) return false
  const sel = window.getSelection()
  if (!sel) return false
  sel.removeAllRanges()
  sel.addRange(pos)
  return true
}

function onDragOver(e: DragEvent) {
  if (!e.dataTransfer?.types.includes(WORKSPACE_NODE_DRAG_MIME)) return
  e.preventDefault()
  e.dataTransfer.dropEffect = "copy"
}

function onDrop(e: DragEvent) {
  const raw = e.dataTransfer?.getData(WORKSPACE_NODE_DRAG_MIME)
  if (!raw || !root.value) return
  e.preventDefault()
  const payload = parseWorkspaceDragPayload(raw)
  if (!payload) return
  setCaretFromDropPoint(e.clientX, e.clientY)
  insertWorkspaceFileChipAtCaret(root.value, inputApi, payload.path, payload.name, payload.type)
  resolveInlineUi()
  props.onComposerChange?.()
}

function onInput() {
  resolveInlineUi()
  props.onComposerChange?.()
}

const triggerActive = computed(() => activeTriggerCtx.value !== null)
const paletteActive = computed(() => activePaletteCtx.value !== null)
const inlineUiActive = computed(() => triggerActive.value || paletteActive.value)

/** Teleport 浮层根节点标记：点击外部关闭时排除输入框与此容器内的点击 */
const CHATMSG_INLINE_UI_ATTR = "data-chatmsg-inline-ui"

function targetInsidePromptInput(target: EventTarget | null): boolean {
  if (!target || !root.value) return false
  return target instanceof Node && root.value.contains(target)
}

function targetInsideChatmsgInlineUi(target: EventTarget | null): boolean {
  if (!(target instanceof Element)) return false
  return Boolean(target.closest(`[${CHATMSG_INLINE_UI_ATTR}]`))
}

function onDocumentPointerDownCapture(e: PointerEvent): void {
  if (!inlineUiActive.value) return
  const t = e.target
  if (targetInsidePromptInput(t)) return
  if (targetInsideChatmsgInlineUi(t)) return
  clearInlineUi()
}

watch(inlineUiActive, (on) => {
  if (on) {
    document.addEventListener("pointerdown", onDocumentPointerDownCapture, true)
  } else {
    document.removeEventListener("pointerdown", onDocumentPointerDownCapture, true)
  }
})

onUnmounted(() => {
  document.removeEventListener("pointerdown", onDocumentPointerDownCapture, true)
})

function onPaletteHover(i: number) {
  paletteActiveIndex.value = i
}

function onKeydown(e: KeyboardEvent) {
  if (root.value && (e.key === "Backspace" || e.key === "Delete")) {
    if (tryRemoveAdjacentMentionChip(root.value, e)) {
      void nextTick(() => onInput())
      return
    }
  }

  if (paletteActive.value) {
    const pal = activePaletteCtx.value
    const n = pal?.candidates.length ?? 0
    if (e.key === "ArrowDown") {
      e.preventDefault()
      if (n > 0) paletteActiveIndex.value = (paletteActiveIndex.value + 1) % n
      return
    }
    if (e.key === "ArrowUp") {
      e.preventDefault()
      if (n > 0) paletteActiveIndex.value = (paletteActiveIndex.value - 1 + n) % n
      return
    }
    if (e.key === "Enter" || e.key === "Tab") {
      if (e.key === "Enter" && blockEnterSubmitForIme(e)) return
      e.preventDefault()
      if (n > 0) pickPaletteCandidate(paletteActiveIndex.value)
      return
    }
    if (e.key === "Escape") {
      dismissInlinePalette()
      e.preventDefault()
      return
    }
  }

  if (triggerActive.value) {
    if (e.key === "Enter" || e.key === "Tab") {
      if (e.key === "Enter" && blockEnterSubmitForIme(e)) return
      e.preventDefault()
      e.stopPropagation()
      return
    }
    if (e.key === "Escape") {
      clearInlineUi()
      e.preventDefault()
      e.stopPropagation()
      return
    }
  }

  if (e.key === "Enter" && !e.shiftKey) {
    if (blockEnterSubmitForIme(e)) return
    if (inlineUiActive.value) {
      e.preventDefault()
      return
    }
    e.preventDefault()
    props.onSubmit?.()
    return
  }
  if (e.key === "Escape" && props.sending && props.onAbort) {
    e.preventDefault()
    props.onAbort()
  }
}
</script>

<template>
  <div class="prompt-input-wrapper">
  <div
    ref="root"
    :class="[
      'prompt-input pointer-events-auto min-h-[4rem] w-full px-3 py-2 text-sm outline-none transition-shadow',
      props.composerEmbedded
        ? 'rounded-none border-0 bg-transparent'
        : 'rounded-md border border-border-weak-base bg-background-base',
      props.class,
    ]"
    :data-placeholder="props.placeholder"
    contenteditable="true"
    data-component="prompt-input-stub"
    @keydown="onKeydown"
    @paste="onPaste"
    @dragover="onDragOver"
    @drop="onDrop"
    @compositionstart="onCompositionStart"
    @compositionend="onCompositionEnd"
    @input="onInput"
    @click="onClick"
  />
    <InlineCommandPalette
        v-if="activePaletteCtx"
        :input-el="root"
        :context="activePaletteCtx"
        :active-index="paletteActiveIndex"
        @pick="pickPaletteCandidate"
        @hover="onPaletteHover"
    />
    <component
        v-if="inlinePopupSlot"
        :is="inlinePopupSlot"
        :active="triggerActive"
        :trigger-id="activeTriggerCtx?.triggerId ?? null"
        :input-el="root"
        :input-api="inputApi"
        :trigger-context="activeTriggerCtx"
        :palette-context="activePaletteCtx"
        :palette-active-index="paletteActiveIndex"
        :members="members"
    />
  </div>
</template>

<style scoped>
.prompt-input-wrapper {
  position: relative;
}
.prompt-input:empty:before {
  content: attr(data-placeholder);
  color: var(--text-weak, #999);
  pointer-events: none;
}

.prompt-input :deep(.prompt-skill-chip-inline) {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: min(100%, 16rem);
  margin: 0 2px 2px 0;
  padding: 2px 6px 2px 8px;
  border-radius: 999px;
  background: color-mix(in srgb, #7c3aed 10%, var(--surface-strong, #fff));
  color: color-mix(in srgb, #5b21b6 88%, var(--text-base));
  font-size: 13px;
  font-weight: 500;
  line-height: 1.3;
  vertical-align: baseline;
  user-select: none;
}

.prompt-input :deep(.prompt-skill-chip-inline__glyph) {
  font-size: 11px;
  opacity: 0.75;
}

.prompt-input :deep(.prompt-skill-chip-inline__name) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.prompt-input :deep(.prompt-skill-chip-inline__remove) {
  cursor: pointer;
  opacity: 0.65;
  padding: 0 2px;
  line-height: 1;
}

.prompt-input :deep(.prompt-group-member-chip) {
  display: inline;
  margin: 0 2px;
  padding: 1px 6px;
  border-radius: 4px;
  background: color-mix(in srgb, var(--w3-color-primary, #2f6bff) 12%, transparent);
  color: var(--w3-color-primary, #2f6bff);
  font-weight: 500;
  user-select: none;
  cursor: pointer;
  transition: background 0.15s, box-shadow 0.15s;
}

.prompt-input :deep(.prompt-group-member-chip[data-chatmsg-group-member-focus="true"]) {
  background: color-mix(in srgb, var(--w3-color-primary, #2f6bff) 22%, transparent);
  box-shadow: 0 0 0 1px color-mix(in srgb, var(--w3-color-primary, #2f6bff) 45%, transparent);
}

.prompt-input :deep(.prompt-workspace-file-chip) {
  display: inline;
  margin: 0 2px;
  padding: 1px 6px;
  border-radius: 4px;
  background: color-mix(in srgb, var(--lx-accent, #1f8f63) 14%, transparent);
  color: var(--lx-accent, #1f8f63);
  font-weight: 500;
  user-select: none;
}

.prompt-input :deep(.prompt-skill-chip-inline__remove:hover) {
  opacity: 1;
}
</style>
