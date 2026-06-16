<script setup lang="ts">
import { onUnmounted, ref, shallowRef } from "vue"

defineProps<{
  title: string
  description?: string
  hint?: string
}>()

const anchorRef = ref<HTMLElement | null>(null)
const visible = ref(false)
const tipStyle = shallowRef<Record<string, string>>({})
let hideTimer: ReturnType<typeof setTimeout> | null = null

const HIDE_DELAY_MS = 120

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
  const gap = 10
  const pad = 12
  const maxWidth = 240
  let left = rect.left + rect.width / 2
  const half = maxWidth / 2
  left = Math.min(window.innerWidth - pad - half, Math.max(pad + half, left))

  tipStyle.value = {
    position: "fixed",
    left: `${left}px`,
    top: `${rect.top - gap}px`,
    transform: "translate(-50%, -100%)",
    zIndex: "10000",
  }
}

function show() {
  clearHideTimer()
  updatePosition()
  visible.value = true
}

function scheduleHide() {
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
  clearHideTimer()
})
</script>

<template>
  <div
    ref="anchorRef"
    class="prompt-footer-hover-tip"
    @mouseenter="show"
    @mouseleave="scheduleHide"
    @focusin="show"
    @focusout="onFocusOut"
  >
    <slot />
    <Teleport to="body">
      <Transition name="prompt-footer-hover-tip-fade">
        <div
          v-if="visible"
          data-slot="prompt-footer-hover-tip"
          class="prompt-footer-hover-tip__bubble"
          role="tooltip"
          :style="tipStyle"
        >
          <p class="prompt-footer-hover-tip__title">{{ title }}</p>
          <p v-if="description" class="prompt-footer-hover-tip__desc">{{ description }}</p>
          <p v-if="hint" class="prompt-footer-hover-tip__hint">{{ hint }}</p>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<style scoped>
.prompt-footer-hover-tip {
  display: inline-flex;
  align-items: center;
  flex-shrink: 0;
}

.prompt-footer-hover-tip__bubble {
  position: relative;
  width: max-content;
  max-width: min(240px, calc(100vw - 24px));
  padding: 10px 12px;
  border-radius: 10px;
  border: 1px solid color-mix(in srgb, var(--border-weak-base, #e5e7eb) 72%, transparent);
  background: var(--surface-float-base, #1f2937);
  color: var(--text-invert-strong, #f9fafb);
  box-shadow:
    0 4px 6px -2px color-mix(in srgb, #000 12%, transparent),
    0 12px 28px -6px color-mix(in srgb, #000 22%, transparent);
  pointer-events: none;
  text-align: left;
}

.prompt-footer-hover-tip__bubble::after {
  content: "";
  position: absolute;
  left: 50%;
  bottom: -5px;
  width: 10px;
  height: 10px;
  transform: translateX(-50%) rotate(45deg);
  background: inherit;
  border-right: 1px solid color-mix(in srgb, var(--border-weak-base, #e5e7eb) 72%, transparent);
  border-bottom: 1px solid color-mix(in srgb, var(--border-weak-base, #e5e7eb) 72%, transparent);
}

.prompt-footer-hover-tip__title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  line-height: 1.35;
  letter-spacing: 0.01em;
}

.prompt-footer-hover-tip__desc {
  margin: 4px 0 0;
  font-size: 12px;
  font-weight: 400;
  line-height: 1.5;
  color: color-mix(in srgb, var(--text-invert-strong, #f9fafb) 78%, transparent);
}

.prompt-footer-hover-tip__hint {
  margin: 8px 0 0;
  padding-top: 7px;
  border-top: 1px solid color-mix(in srgb, var(--text-invert-strong, #fff) 14%, transparent);
  font-size: 11px;
  font-weight: 500;
  line-height: 1.3;
  color: color-mix(in srgb, var(--w3-color-primary, #93c5fd) 88%, var(--text-invert-strong, #f9fafb) 12%);
}

.prompt-footer-hover-tip-fade-enter-active,
.prompt-footer-hover-tip-fade-leave-active {
  transition: opacity 0.16s ease;
}

.prompt-footer-hover-tip-fade-enter-from,
.prompt-footer-hover-tip-fade-leave-to {
  opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
  .prompt-footer-hover-tip-fade-enter-active,
  .prompt-footer-hover-tip-fade-leave-active {
    transition: none;
  }
}
</style>
