<template>
  <div
    ref="anchorRef"
    data-slot="basic-tool-hover-tip-anchor"
    class="basic-tool-hover-tip-anchor"
    @mouseenter="onMouseEnter"
    @mouseleave="scheduleHide"
    @focusin="onFocusIn"
    @focusout="onFocusOut"
  >
    <slot />
    <Teleport to="body">
      <Transition name="basic-tool-hover-tip">
        <div
          v-if="visible && hasContent"
          data-slot="basic-tool-hover-tip"
          role="tooltip"
          :style="tipStyle"
          @mouseenter="cancelHide"
          @mouseleave="scheduleHide"
        >
          <div data-slot="basic-tool-hover-tip-caret" aria-hidden="true" />
          <div data-slot="basic-tool-hover-tip-inner">
            <div v-if="label" data-slot="basic-tool-hover-tip-header">
              <span data-slot="basic-tool-hover-tip-dot" aria-hidden="true" />
              <span data-slot="basic-tool-hover-tip-label">{{ label }}</span>
            </div>
            <p v-if="title" data-slot="basic-tool-hover-tip-title">{{ title }}</p>
            <p
              v-for="(line, i) in lines"
              :key="i"
              data-slot="basic-tool-hover-tip-line"
            >
              {{ line }}
            </p>
            <p v-if="hint" data-slot="basic-tool-hover-tip-hint">{{ hint }}</p>
          </div>
        </div>
      </Transition>
    </Teleport>
  </div>
</template>

<script setup lang="ts">
import { computed, onUnmounted, ref, shallowRef } from "vue"

const SHOW_DELAY_MS = 2000
const HIDE_DELAY_MS = 120

const props = withDefaults(
  defineProps<{
    label?: string
    title?: string
    lines?: string[]
    hint?: string
    disabled?: boolean
    showDelayMs?: number
  }>(),
  {
    lines: () => [],
    disabled: false,
    showDelayMs: SHOW_DELAY_MS,
  },
)

const anchorRef = ref<HTMLElement | null>(null)
const visible = ref(false)
const tipStyle = shallowRef<Record<string, string>>({})
let showTimer: ReturnType<typeof setTimeout> | null = null
let hideTimer: ReturnType<typeof setTimeout> | null = null

const hasContent = computed(
  () =>
    Boolean(props.title?.trim()) ||
    props.lines.some((l) => l.trim().length > 0) ||
    Boolean(props.hint?.trim()),
)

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
  const gap = 10
  const pad = 12
  const maxWidth = Math.min(380, window.innerWidth - pad * 2)
  const minWidth = Math.min(220, maxWidth)
  const width = Math.min(Math.max(rect.width, minWidth), maxWidth)
  let left = rect.left
  if (left + width > window.innerWidth - pad) {
    left = window.innerWidth - pad - width
  }
  left = Math.max(pad, left)

  const caretX = Math.min(Math.max(rect.left + rect.width / 2 - left, 16), width - 16)

  tipStyle.value = {
    position: "fixed",
    left: `${left}px`,
    top: `${rect.top - gap}px`,
    width: `${width}px`,
    transform: "translateY(-100%)",
    zIndex: "10000",
    "--basic-tool-hover-tip-caret-x": `${caretX}px`,
  }
}

function revealTip() {
  if (props.disabled || !hasContent.value) return
  clearShowTimer()
  clearHideTimer()
  updatePosition()
  visible.value = true
}

function scheduleShow() {
  if (props.disabled || !hasContent.value) return
  clearHideTimer()
  clearShowTimer()
  showTimer = setTimeout(() => {
    showTimer = null
    revealTip()
  }, props.showDelayMs)
}

function onMouseEnter() {
  scheduleShow()
}

function onFocusIn() {
  revealTip()
}

function cancelHide() {
  clearHideTimer()
  if (!props.disabled && hasContent.value) visible.value = true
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

<style scoped>
.basic-tool-hover-tip-anchor {
  display: flex;
  flex: 1 1 0;
  min-width: 0;
  width: 100%;
  align-items: stretch;
}
</style>

<style>
.basic-tool-hover-tip-enter-active {
  transition:
    opacity 0.22s cubic-bezier(0.16, 1, 0.3, 1),
    transform 0.22s cubic-bezier(0.16, 1, 0.3, 1);
}

.basic-tool-hover-tip-leave-active {
  transition:
    opacity 0.14s ease,
    transform 0.14s ease;
}

.basic-tool-hover-tip-enter-from,
.basic-tool-hover-tip-leave-to {
  opacity: 0;
}

.basic-tool-hover-tip-enter-from {
  transform: translateY(calc(-100% + 6px)) !important;
}

.basic-tool-hover-tip-leave-to {
  transform: translateY(calc(-100% + 4px)) !important;
}

.basic-tool-hover-tip-enter-to,
.basic-tool-hover-tip-leave-from {
  transform: translateY(-100%) !important;
}

[data-slot="basic-tool-hover-tip"] {
  --tip-accent: #2563eb;
  --tip-border: color-mix(in srgb, var(--tip-accent) 18%, var(--border-weaker-base, #e4e4e7));
  --tip-surface: color-mix(in srgb, var(--surface-strong, #ffffff) 92%, #eff6ff);
  --tip-title: var(--text-base, #18181b);
  --tip-line: var(--text-weak, #52525b);
  --tip-hint: color-mix(in srgb, var(--tip-accent) 72%, #64748b);
  --tip-label: color-mix(in srgb, var(--tip-accent) 85%, #1e3a8a);
  --tip-shadow:
    0 2px 4px -1px rgba(15, 23, 42, 0.06),
    0 10px 24px -6px rgba(37, 99, 235, 0.12);

  position: fixed;
  box-sizing: border-box;
  max-width: min(380px, calc(100vw - 24px));
  padding: 0;
  border-radius: 10px;
  border: 1px solid var(--tip-border);
  background: var(--tip-surface);
  backdrop-filter: blur(10px) saturate(1.15);
  -webkit-backdrop-filter: blur(10px) saturate(1.15);
  box-shadow: var(--tip-shadow);
  overflow: visible;
  pointer-events: auto;
}

[data-slot="basic-tool-hover-tip-inner"] {
  position: relative;
  padding: 10px 12px;
  border-radius: inherit;
}

[data-slot="basic-tool-hover-tip-header"] {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
}

[data-slot="basic-tool-hover-tip-dot"] {
  flex-shrink: 0;
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--tip-accent);
  box-shadow: 0 0 0 3px color-mix(in srgb, var(--tip-accent) 16%, transparent);
}

[data-slot="basic-tool-hover-tip-label"] {
  font-family: var(--font-family-sans, system-ui, sans-serif);
  font-size: var(--font-size-base);
  font-weight: 600;
  line-height: 1.2;
  letter-spacing: 0.02em;
  color: var(--tip-label);
}

[data-slot="basic-tool-hover-tip-title"] {
  margin: 0 0 6px;
  font-family: var(--font-family-sans, system-ui, sans-serif);
  font-size: var(--font-size-base);
  font-weight: 600;
  line-height: 1.35;
  color: var(--tip-title);
  word-break: break-word;
}

[data-slot="basic-tool-hover-tip-line"] {
  margin: 0;
  font-family: ui-monospace, "Cascadia Code", "SF Mono", Consolas, monospace;
  font-size: var(--font-size-base);
  line-height: 1.45;
  color: var(--tip-line);
  white-space: pre-wrap;
  word-break: break-all;
}

[data-slot="basic-tool-hover-tip-line"] + [data-slot="basic-tool-hover-tip-line"] {
  margin-top: 4px;
}

[data-slot="basic-tool-hover-tip-hint"] {
  margin: 8px 0 0;
  padding-top: 8px;
  border-top: 1px solid color-mix(in srgb, var(--tip-border) 80%, transparent);
  font-family: var(--font-family-sans, system-ui, sans-serif);
  font-size: var(--font-size-base);
  line-height: 1.35;
  color: var(--tip-hint);
}

[data-slot="basic-tool-hover-tip-caret"] {
  position: absolute;
  left: var(--basic-tool-hover-tip-caret-x, 20px);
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
  [data-slot="basic-tool-hover-tip"] {
    --tip-accent: #60a5fa;
    --tip-border: color-mix(in srgb, var(--tip-accent) 22%, #3f3f46);
    --tip-surface: color-mix(in srgb, #27272a 90%, #172554);
    --tip-title: #f4f4f5;
    --tip-line: #d4d4d8;
    --tip-hint: #93c5fd;
    --tip-label: #bfdbfe;
    --tip-shadow:
      0 4px 6px -2px rgba(0, 0, 0, 0.28),
      0 14px 28px -8px rgba(0, 0, 0, 0.45);
  }
}

@media (prefers-reduced-motion: reduce) {
  .basic-tool-hover-tip-enter-active,
  .basic-tool-hover-tip-leave-active {
    transition: none;
  }
}
</style>
