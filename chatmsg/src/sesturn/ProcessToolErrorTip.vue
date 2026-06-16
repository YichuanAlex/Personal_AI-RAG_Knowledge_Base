<template>
  <div
    ref="anchorRef"
    data-slot="process-tool-error-anchor"
    @mouseenter="onMouseEnter"
    @mouseleave="scheduleHide"
    @focusin="onFocusIn"
    @focusout="onFocusOut"
  >
    <slot />
    <Teleport to="body">
      <div
        v-if="visible && text"
        :id="tipId"
        data-slot="process-tool-error-tip"
        role="tooltip"
        :style="tipStyle"
        @mouseenter="cancelHide"
        @mouseleave="scheduleHide"
      >{{ text }}</div>
    </Teleport>
  </div>
</template>

<script setup lang="ts">
import { onUnmounted, ref, shallowRef } from "vue"

/** 鼠标悬停多久后才展示错误详情，避免扫过过程区时误弹 */
const SHOW_DELAY_MS = 1200
const HIDE_DELAY_MS = 150

const props = defineProps<{
  text?: string
  tipId?: string
}>()

const anchorRef = ref<HTMLElement | null>(null)
const visible = ref(false)
const tipStyle = shallowRef<Record<string, string>>({})
let showTimer: ReturnType<typeof setTimeout> | null = null
let hideTimer: ReturnType<typeof setTimeout> | null = null

function clearShowTimer() {
  if (showTimer) {
    clearTimeout(showTimer)
    showTimer = null
  }
}

function clearHideTimer() {
  if (hideTimer) {
    clearTimeout(hideTimer)
    hideTimer = null
  }
}

function updatePosition() {
  const el = anchorRef.value
  if (!el) return
  const rect = el.getBoundingClientRect()
  const gap = 6
  const pad = 12
  const width = Math.min(rect.width, window.innerWidth - pad * 2)
  let left = Math.min(rect.left, window.innerWidth - pad - width)
  left = Math.max(pad, left)

  tipStyle.value = {
    position: "fixed",
    left: `${left}px`,
    top: `${rect.top - gap}px`,
    width: `${width}px`,
    transform: "translateY(-100%)",
    zIndex: "10000",
  }
}

function revealTip() {
  if (!props.text) return
  clearShowTimer()
  clearHideTimer()
  updatePosition()
  visible.value = true
}

function scheduleShow(delayMs: number) {
  if (!props.text) return
  clearHideTimer()
  clearShowTimer()
  showTimer = setTimeout(() => {
    showTimer = null
    revealTip()
  }, delayMs)
}

function onMouseEnter() {
  scheduleShow(SHOW_DELAY_MS)
}

function onFocusIn() {
  revealTip()
}

function cancelHide() {
  clearHideTimer()
  if (props.text) visible.value = true
}

function scheduleHide() {
  clearShowTimer()
  clearHideTimer()
  hideTimer = setTimeout(() => {
    visible.value = false
    hideTimer = null
  }, HIDE_DELAY_MS)
}

function onFocusOut(event: FocusEvent) {
  const next = event.relatedTarget as Node | null
  if (anchorRef.value?.contains(next)) return
  scheduleHide()
}

onUnmounted(() => {
  clearShowTimer()
  clearHideTimer()
})
</script>
