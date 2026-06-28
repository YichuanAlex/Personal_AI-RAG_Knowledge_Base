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
      <Transition name="process-tool-error-tip">
        <div
          v-if="visible && text"
          :id="tipId"
          data-slot="process-tool-error-tip"
          role="tooltip"
          :style="tipStyle"
          @mouseenter="cancelHide"
          @mouseleave="scheduleHide"
        >
          <div data-slot="process-tool-error-tip-caret" aria-hidden="true" />
          <div data-slot="process-tool-error-tip-inner">
            <div data-slot="process-tool-error-tip-header">
              <span data-slot="process-tool-error-tip-dot" aria-hidden="true" />
              <span data-slot="process-tool-error-tip-label">{{ label }}</span>
            </div>
            <div data-slot="process-tool-error-tip-body">{{ text }}</div>
          </div>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<script setup lang="ts">
import { computed, onUnmounted, ref, shallowRef } from "vue"
import { useLanguage } from "../runtime/i18n/LanguageContext"

/** 鼠标悬停多久后才展示错误详情，避免扫过过程区时误弹 */
const SHOW_DELAY_MS = 1200
const HIDE_DELAY_MS = 150

const props = defineProps<{
  text?: string
  tipId?: string
  /** 悬停多久后展示；默认 1.2s，避免扫过过程区时误弹 */
  showDelayMs?: number
}>()

const lang = useLanguage()
const label = computed(() => lang.t("ui.error.detailTitle"))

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
  const gap = 8
  const pad = 12
  const maxWidth = Math.min(440, window.innerWidth - pad * 2)
  const minWidth = Math.min(240, maxWidth)
  const width = Math.min(Math.max(rect.width, minWidth), maxWidth)
  let left = rect.left
  if (left + width > window.innerWidth - pad) {
    left = window.innerWidth - pad - width
  }
  left = Math.max(pad, left)

  const caretX = Math.min(Math.max(rect.left + rect.width / 2 - left, 14), width - 14)

  tipStyle.value = {
    position: "fixed",
    left: `${left}px`,
    top: `${rect.top - gap}px`,
    width: `${width}px`,
    transform: "translateY(-100%)",
    zIndex: "10000",
    "--process-tool-error-tip-caret-x": `${caretX}px`,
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
  scheduleShow(props.showDelayMs ?? SHOW_DELAY_MS)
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

<style>
.process-tool-error-tip-enter-active {
  transition:
    opacity 0.24s cubic-bezier(0.16, 1, 0.3, 1),
    transform 0.24s cubic-bezier(0.16, 1, 0.3, 1);
}

.process-tool-error-tip-leave-active {
  transition:
    opacity 0.14s ease,
    transform 0.14s ease;
}

.process-tool-error-tip-enter-from,
.process-tool-error-tip-leave-to {
  opacity: 0;
}

.process-tool-error-tip-enter-from {
  transform: translateY(calc(-100% + 6px)) !important;
}

.process-tool-error-tip-leave-to {
  transform: translateY(calc(-100% + 4px)) !important;
}

.process-tool-error-tip-enter-to,
.process-tool-error-tip-leave-from {
  transform: translateY(-100%) !important;
}

[data-slot="process-tool-error-tip"] {
  --tip-accent: #dc2626;
  --tip-border: color-mix(in srgb, var(--tip-accent) 24%, #e4e4e7);
  --tip-surface: color-mix(in srgb, #ffffff 90%, #fef2f2);
  --tip-label: #9f1239;
  --tip-body: #3f3f46;
  --tip-shadow: 0 4px 6px -2px rgba(15, 23, 42, 0.06), 0 14px 28px -8px rgba(127, 29, 29, 0.14);

  position: fixed;
  box-sizing: border-box;
  max-width: min(440px, calc(100vw - 24px));
  padding: 0;
  border-radius: 10px;
  border: 1px solid var(--tip-border);
  background: var(--tip-surface);
  backdrop-filter: blur(10px) saturate(1.2);
  -webkit-backdrop-filter: blur(10px) saturate(1.2);
  box-shadow: var(--tip-shadow);
  overflow: visible;
  pointer-events: auto;
}

[data-slot="process-tool-error-tip-inner"] {
  position: relative;
  padding: 10px 12px;
  border-radius: inherit;
}

[data-slot="process-tool-error-tip-header"] {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 5px;
}

[data-slot="process-tool-error-tip-dot"] {
  flex-shrink: 0;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--tip-accent);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--tip-accent) 16%, transparent);
}

[data-slot="process-tool-error-tip-label"] {
  font-family: var(--font-family-sans, system-ui, sans-serif);
  font-size: var(--font-size-base);
  font-weight: 500;
  line-height: 1.2;
  letter-spacing: 0.03em;
  color: var(--tip-label);
}

[data-slot="process-tool-error-tip-body"] {
  font-family: ui-monospace, "Cascadia Code", "SF Mono", Consolas, monospace;
  font-size: var(--font-size-base);
  font-weight: 400;
  line-height: 1.5;
  color: var(--tip-body);
  white-space: pre-wrap;
  word-break: break-all;
}

[data-slot="process-tool-error-tip-caret"] {
  position: absolute;
  left: var(--process-tool-error-tip-caret-x, 20px);
  bottom: -5px;
  width: 10px;
  height: 10px;
  transform: translateX(-50%) rotate(45deg);
  background: var(--tip-surface);
  border-right: 1px solid var(--tip-border);
  border-bottom: 1px solid var(--tip-border);
  pointer-events: none;
}

@media (prefers-color-scheme: dark) {
  [data-slot="process-tool-error-tip"] {
    --tip-accent: #f87171;
    --tip-border: color-mix(in srgb, var(--tip-accent) 28%, #3f3f46);
    --tip-surface: color-mix(in srgb, #27272a 88%, #450a0a);
    --tip-label: #fecaca;
    --tip-body: #e4e4e7;
    --tip-shadow: 0 4px 6px -2px rgba(0, 0, 0, 0.28), 0 16px 32px -10px rgba(0, 0, 0, 0.52);
  }
}

@media (prefers-reduced-motion: reduce) {
  .process-tool-error-tip-enter-active,
  .process-tool-error-tip-leave-active {
    transition: none;
  }
}
</style>
