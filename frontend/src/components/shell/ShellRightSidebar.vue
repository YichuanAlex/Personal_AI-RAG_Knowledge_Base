<script setup lang="ts">
import { computed, ref, onBeforeUnmount } from 'vue'
import { useRightWorkspaceStore } from '@/stores/rightWorkspace'
import { C } from '@/theme/colors'
import WorkspaceBrowser from '@/components/workspace/WorkspaceBrowser.vue'
import FileViewerPanel from '@/components/workspace/FileViewerPanel.vue'

const rightWorkspace = useRightWorkspaceStore()

const rootStyle = computed(() => ({
  width: rightWorkspace.width + 'px',
  borderColor: C.border,
  background: C.mainBg,
}))

const multiple = computed(() => rightWorkspace.order.length > 1)

/** 面板高度：单面板 100%；双面板按 topRatio 分配 */
function panelStyle(isTop: boolean): Record<string, string> {
  if (!multiple.value) return { flex: '1 1 0%', minHeight: '0' }
  const ratio = isTop ? rightWorkspace.topRatio : 1 - rightWorkspace.topRatio
  return { flex: `${ratio} 1 0`, minHeight: '0', height: `${ratio * 100}%` }
}

// ── 拖拽调整宽度（左侧手柄） ──
let draggingW = false
let startX = 0
let startWidth = 0

function onResizeWidthStart(e: MouseEvent) {
  draggingW = true
  startX = e.clientX
  startWidth = rightWorkspace.width
  document.body.style.cursor = 'col-resize'
  document.body.style.userSelect = 'none'
  window.addEventListener('mousemove', onResizeWidthMove)
  window.addEventListener('mouseup', onResizeWidthEnd)
}
function onResizeWidthMove(e: MouseEvent) {
  if (!draggingW) return
  const delta = startX - e.clientX
  rightWorkspace.setWidth(startWidth + delta)
}
function onResizeWidthEnd() {
  draggingW = false
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  window.removeEventListener('mousemove', onResizeWidthMove)
  window.removeEventListener('mouseup', onResizeWidthEnd)
}

// ── 拖拽调整上下高度（中间手柄） ──
const stackRef = ref<HTMLElement | null>(null)
let draggingH = false
let startY = 0
let startRatio = 0

function onResizeHeightStart(e: MouseEvent) {
  if (!multiple.value) return
  draggingH = true
  startY = e.clientY
  startRatio = rightWorkspace.topRatio
  document.body.style.cursor = 'row-resize'
  document.body.style.userSelect = 'none'
  window.addEventListener('mousemove', onResizeHeightMove)
  window.addEventListener('mouseup', onResizeHeightEnd)
}
function onResizeHeightMove(e: MouseEvent) {
  if (!draggingH || !stackRef.value) return
  const rect = stackRef.value.getBoundingClientRect()
  if (rect.height <= 0) return
  const delta = (e.clientY - startY) / rect.height
  rightWorkspace.setTopRatio(startRatio + delta)
}
function onResizeHeightEnd() {
  draggingH = false
  document.body.style.cursor = ''
  document.body.style.userSelect = ''
  window.removeEventListener('mousemove', onResizeHeightMove)
  window.removeEventListener('mouseup', onResizeHeightEnd)
}

onBeforeUnmount(() => {
  window.removeEventListener('mousemove', onResizeWidthMove)
  window.removeEventListener('mouseup', onResizeWidthEnd)
  window.removeEventListener('mousemove', onResizeHeightMove)
  window.removeEventListener('mouseup', onResizeHeightEnd)
})
</script>

<template>
  <div class="shell-right-sidebar" :style="rootStyle">
    <!-- 左侧拖拽手柄（宽度） -->
    <div class="rs-resize-handle" @mousedown.stop.prevent="onResizeWidthStart" />

    <div ref="stackRef" class="rs-stack">
      <template v-for="(type, idx) in rightWorkspace.order" :key="type">
        <div
          v-if="idx > 0"
          class="rs-divider"
          @mousedown.stop.prevent="onResizeHeightStart"
        />
        <div class="rs-panel" :style="panelStyle(idx === 0)">
          <WorkspaceBrowser v-if="type === 'browser'" />
          <FileViewerPanel
            v-else-if="type === 'viewer' && rightWorkspace.viewerFile"
            :file="rightWorkspace.viewerFile"
          />
        </div>
      </template>
    </div>
  </div>
</template>

<style scoped>
.shell-right-sidebar {
  position: relative;
  display: flex;
  flex-direction: row;
  height: 100%;
  flex-shrink: 0;
  border-left-width: 1px;
  border-left-style: solid;
  padding: var(--lx-col-header-pt) 12px 12px 16px;
  box-sizing: border-box;
  overflow: hidden;
}
.rs-resize-handle {
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 5px;
  cursor: col-resize;
  z-index: 2;
}
.rs-resize-handle:hover {
  background: rgba(24, 33, 22, 0.08);
}
.rs-stack {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  min-width: 0;
  gap: 0;
}
.rs-divider {
  height: 6px;
  width: 100%;
  flex-shrink: 0;
  cursor: row-resize;
  position: relative;
}
.rs-divider::before {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  top: 50%;
  height: 1px;
  transform: translateY(-50%);
  background: var(--lx-border, rgba(24, 33, 22, 0.08));
}
.rs-divider:hover::before {
  background: rgba(24, 33, 22, 0.18);
  height: 2px;
}
.rs-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
}
</style>
