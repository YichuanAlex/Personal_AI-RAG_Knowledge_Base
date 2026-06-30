<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { ChevronDown, ChevronRight, FileCode2, FolderClosed, FolderOpen } from 'lucide-vue-next'
import {
  insertWorkspaceFileChip,
  caretRectToAnchorTopRight,
  getMentionTriggerRect,
  layoutMentionPopupAtCaretTopRight,
  type CaretAnchorPoint,
} from 'agentrt-chat'
import type { ChatmsgInlinePopupProps } from '@/types/chatmsgInlinePopup'
import { useWorkspaceStore } from '@/stores/workspace'
import {
  fetchWorkspaceFileTree,
  flattenVisibleNodes,
  filterWorkspaceNodes,
  type WorkspaceFileNode,
} from '@/composables/workspaceFileTree'
import { C } from '@/theme/colors'

const props = defineProps<ChatmsgInlinePopupProps>()

const workspaceStore = useWorkspaceStore()
const rootNodes = ref<WorkspaceFileNode[]>([])
const loading = ref(false)
const activeIndex = ref(0)
const popupScrollRef = ref<HTMLElement | null>(null)
const showScrollbar = ref(false)
let scrollHideTimer = 0

function workspaceDirectory(): string {
  return workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace
}

/** 将工作空间内相对路径拼成绝对路径（chip 与发送文本用绝对路径，AI 无歧义）。 */
function absolutePath(node: WorkspaceFileNode): string {
  const dir = workspaceDirectory()
  if (!dir) return node.path
  const base = dir.endsWith("/") ? dir.slice(0, -1) : dir
  return node.path ? `${base}/${node.path}` : base
}

async function loadRoot() {
  const dir = workspaceDirectory()
  if (!dir) {
    rootNodes.value = []
    return
  }
  loading.value = true
  try {
    rootNodes.value = await fetchWorkspaceFileTree(dir, '')
  } catch (e) {
    console.error('Failed to load workspace file tree for mention:', e)
    rootNodes.value = []
  } finally {
    loading.value = false
  }
}

async function toggleDir(node: WorkspaceFileNode) {
  if (node.type !== 'dir') return
  if (node.children !== undefined) {
    node.children = undefined
    return
  }
  node.loading = true
  try {
    node.children = await fetchWorkspaceFileTree(workspaceDirectory(), node.path)
  } catch (e) {
    console.error('Failed to load dir children:', e)
    node.children = []
  } finally {
    node.loading = false
  }
}

function dirIcon(node: WorkspaceFileNode) {
  return node.children !== undefined ? FolderOpen : FolderClosed
}

const visibleItems = computed(() => flattenVisibleNodes(rootNodes.value))

const filtered = computed(() => {
  const q = (props.triggerContext?.query ?? '').trim()
  if (!q) return visibleItems.value
  const matched = filterWorkspaceNodes(
    visibleItems.value.map((item) => item.node),
    q,
  )
  const set = new Set(matched.map((n) => n.path))
  return visibleItems.value.filter((item) => set.has(item.node.path))
})

watch(
  () => [props.active, props.triggerId] as const,
  ([active, triggerId]) => {
    if (active && triggerId === 'workspace-file-mention') {
      activeIndex.value = 0
      void loadRoot()
    }
  },
  { immediate: true },
)

watch(
  () => [props.active, filtered.value.length] as const,
  () => {
    activeIndex.value = 0
  },
)

function revealScrollbar() {
  showScrollbar.value = true
  clearTimeout(scrollHideTimer)
  scrollHideTimer = window.setTimeout(() => {
    showScrollbar.value = false
  }, 900)
}

function onPopupScroll() {
  revealScrollbar()
}

function pick(node: WorkspaceFileNode) {
  const ctx = props.triggerContext
  if (!ctx || ctx.triggerId !== 'workspace-file-mention') return
  if (!props.inputEl) return
  insertWorkspaceFileChip(
    props.inputEl,
    props.inputApi,
    ctx.triggerRange.start,
    ctx.triggerRange.end,
    absolutePath(node),
    node.name,
    node.type,
  )
  void nextTick(() => props.inputApi.dismissInlineTrigger())
}

function consumeKey(e: KeyboardEvent) {
  e.preventDefault()
  e.stopPropagation()
}

function onDocKeydown(e: KeyboardEvent) {
  if (!props.active || props.triggerId !== 'workspace-file-mention') return
  const n = filtered.value.length
  if (e.key === 'ArrowDown' && n > 0) {
    consumeKey(e)
    activeIndex.value = (activeIndex.value + 1) % n
    revealScrollbar()
  } else if (e.key === 'ArrowUp' && n > 0) {
    consumeKey(e)
    activeIndex.value = (activeIndex.value - 1 + n) % n
    revealScrollbar()
  } else if (e.key === 'Enter' || e.key === 'Tab') {
    consumeKey(e)
    const item = filtered.value[activeIndex.value] ?? filtered.value[0]
    if (item) pick(item.node)
  } else if (e.key === 'Escape') {
    consumeKey(e)
    props.inputApi.dismissInlineTrigger()
  }
}

watch(
  () => props.active && props.triggerId === 'workspace-file-mention',
  (on) => {
    if (on) document.addEventListener('keydown', onDocKeydown, true)
    else document.removeEventListener('keydown', onDocKeydown, true)
  },
)

const caretAnchor = ref<CaretAnchorPoint | null>(null)
let repositionRaf = 0
let scrollInputEl: HTMLDivElement | null = null

function updateCaretAnchor() {
  const el = props.inputEl
  const triggerStart = props.triggerContext?.triggerRange.start
  if (!el || !props.active || props.triggerId !== 'workspace-file-mention' || triggerStart == null) {
    caretAnchor.value = null
    return
  }
  const rect = getMentionTriggerRect(el, triggerStart)
  caretAnchor.value = rect ? caretRectToAnchorTopRight(rect) : null
}

function scheduleCaretAnchorUpdate() {
  cancelAnimationFrame(repositionRaf)
  repositionRaf = requestAnimationFrame(updateCaretAnchor)
}

watch(
  () =>
    [
      props.active,
      props.triggerId,
      props.triggerContext?.triggerRange.start,
      props.triggerContext?.query,
      props.inputEl,
    ] as const,
  () => {
    if (props.active && props.triggerId === 'workspace-file-mention') {
      scheduleCaretAnchorUpdate()
    }
  },
  { immediate: true },
)

watch(
  () => props.active && props.triggerId === 'workspace-file-mention',
  (on) => {
    if (on) {
      scrollInputEl = props.inputEl
      window.addEventListener('scroll', scheduleCaretAnchorUpdate, true)
      window.addEventListener('resize', scheduleCaretAnchorUpdate)
      document.addEventListener('selectionchange', scheduleCaretAnchorUpdate)
      scrollInputEl?.addEventListener('scroll', scheduleCaretAnchorUpdate)
      scrollInputEl?.addEventListener('input', scheduleCaretAnchorUpdate)
      void nextTick(updateCaretAnchor)
    } else {
      window.removeEventListener('scroll', scheduleCaretAnchorUpdate, true)
      window.removeEventListener('resize', scheduleCaretAnchorUpdate)
      document.removeEventListener('selectionchange', scheduleCaretAnchorUpdate)
      scrollInputEl?.removeEventListener('scroll', scheduleCaretAnchorUpdate)
      scrollInputEl?.removeEventListener('input', scheduleCaretAnchorUpdate)
      scrollInputEl = null
      caretAnchor.value = null
    }
  },
)

onBeforeUnmount(() => {
  document.removeEventListener('keydown', onDocKeydown, true)
  cancelAnimationFrame(repositionRaf)
  clearTimeout(scrollHideTimer)
  window.removeEventListener('scroll', scheduleCaretAnchorUpdate, true)
  window.removeEventListener('resize', scheduleCaretAnchorUpdate)
  document.removeEventListener('selectionchange', scheduleCaretAnchorUpdate)
  scrollInputEl?.removeEventListener('scroll', scheduleCaretAnchorUpdate)
  scrollInputEl?.removeEventListener('input', scheduleCaretAnchorUpdate)
})

const popupLayout = computed(() => {
  const anchor = caretAnchor.value
  if (!anchor) return { popup: { display: 'none' }, beak: {} }
  return layoutMentionPopupAtCaretTopRight(anchor)
})

const popupStyle = computed(() => popupLayout.value.popup)
const beakStyle = computed(() => popupLayout.value.beak)

watch(activeIndex, () => {
  void nextTick(() => {
    popupScrollRef.value
      ?.querySelector<HTMLElement>('.ws-mention-popup__item--active')
      ?.scrollIntoView({ block: 'nearest' })
  })
})
</script>

<template>
  <Teleport v-if="active && triggerId === 'workspace-file-mention' && inputEl" to="body">
    <div
      ref="popupScrollRef"
      class="ws-mention-popup"
      :class="{ 'ws-mention-popup--scrolling': showScrollbar }"
      data-chatmsg-inline-ui
      :style="popupStyle"
      @scroll="onPopupScroll"
      @wheel="revealScrollbar"
    >
      <div class="ws-mention-popup__beak" :style="beakStyle" />
      <div v-if="loading" class="ws-mention-popup__empty" :style="{ color: C.textFaint }">加载中…</div>
      <ul v-else-if="filtered.length" class="ws-mention-popup__list">
        <li
          v-for="(item, i) in filtered"
          :key="item.node.path"
          class="ws-mention-popup__item"
          :class="{ 'ws-mention-popup__item--active': i === activeIndex }"
          :style="{ paddingLeft: `${8 + item.depth * 12}px` }"
          @mousedown.prevent="pick(item.node)"
          @mouseenter="activeIndex = i"
        >
          <button
            v-if="item.node.type === 'dir'"
            type="button"
            class="ws-mention-popup__expand"
            @mousedown.stop.prevent="toggleDir(item.node)"
          >
            <ChevronDown v-if="item.node.children !== undefined" :size="10" :style="{ color: C.textFaint }" />
            <ChevronRight v-else :size="10" :style="{ color: C.textFaint }" />
          </button>
          <span v-else class="ws-mention-popup__expand ws-mention-popup__expand--spacer" />
          <component
            :is="item.node.type === 'dir' ? dirIcon(item.node) : FileCode2"
            :size="13"
            :style="{ color: C.textMute }"
          />
          <span class="ws-mention-popup__name" :style="{ color: C.textDim }">{{ item.node.name }}</span>
          <span v-if="item.node.loading" class="ws-mention-popup__hint" :style="{ color: C.textFaint }">…</span>
        </li>
      </ul>
      <div v-else class="ws-mention-popup__empty" :style="{ color: C.textFaint }">无匹配文件</div>
    </div>
  </Teleport>
</template>

<style scoped>
.ws-mention-popup {
  position: fixed;
  z-index: 4000;
  min-width: 220px;
  max-width: min(360px, calc(100vw - 24px));
  max-height: min(280px, calc(100vh - 24px));
  overflow-y: auto;
  border-radius: 10px;
  border: 1px solid var(--lx-border, rgba(24, 33, 22, 0.12));
  background: var(--lx-panel, #fff);
  box-shadow: 0 8px 28px rgba(24, 33, 22, 0.14);
  scrollbar-width: thin;
}
.ws-mention-popup:not(.ws-mention-popup--scrolling) {
  scrollbar-color: transparent transparent;
}
.ws-mention-popup__beak {
  position: absolute;
  bottom: -5px;
  width: 10px;
  height: 10px;
  background: inherit;
  border: inherit;
  transform: rotate(45deg);
  pointer-events: none;
}
.ws-mention-popup__list {
  list-style: none;
  margin: 0;
  padding: 4px;
}
.ws-mention-popup__item {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  padding: 6px 8px;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.12s;
}
.ws-mention-popup__item:hover,
.ws-mention-popup__item--active {
  background: rgba(24, 33, 22, 0.06);
}
.ws-mention-popup__expand {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  padding: 0;
  border: none;
  background: none;
  cursor: pointer;
  flex-shrink: 0;
}
.ws-mention-popup__expand--spacer {
  cursor: default;
}
.ws-mention-popup__name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  font-family: var(--lx-font-body);
}
.ws-mention-popup__hint {
  font-size: 10px;
  flex-shrink: 0;
}
.ws-mention-popup__empty {
  padding: 10px 12px;
  font-size: 12px;
  font-family: var(--lx-font-body);
}
</style>
