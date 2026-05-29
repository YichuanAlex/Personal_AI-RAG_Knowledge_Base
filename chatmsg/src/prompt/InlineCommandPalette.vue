<script setup lang="ts">
import { computed, nextTick, ref, watch } from "vue"
import type { InlinePaletteContext, InlineTriggerSpec } from "./inline-trigger.types"

const props = defineProps<{
  inputEl: HTMLDivElement | null
  context: InlinePaletteContext
  activeIndex: number
}>()

const emit = defineEmits<{
  pick: [index: number]
  hover: [index: number]
}>()

const panelStyle = computed(() => {
  const el = props.inputEl
  if (!el) return { display: "none" }
  const r = el.getBoundingClientRect()
  const vw = typeof window !== "undefined" ? window.innerWidth : 1024
  const vh = typeof window !== "undefined" ? window.innerHeight : 768
  const maxW = Math.min(520, vw - 24)
  const gap = 8
  const edge = 12
  const spaceAbove = Math.max(0, r.top - gap - edge)
  const spaceBelow = Math.max(0, vh - r.bottom - gap - edge)
  const placeAbove = spaceAbove >= spaceBelow
  const room = placeAbove ? spaceAbove : spaceBelow
  const maxH = Math.min(vh * 0.52, 420, room > 0 ? room : vh * 0.52)
  const base: Record<string, string> = {
    display: "flex",
    flexDirection: "column",
    position: "fixed",
    left: `${Math.min(Math.max(12, r.left), vw - maxW - 12)}px`,
    width: `${maxW}px`,
    maxHeight: `${maxH}px`,
    minHeight: "0",
    zIndex: "9400",
    overflow: "hidden",
  }
  if (placeAbove) {
    return { ...base, bottom: `${vh - r.top + gap}px`, top: "auto" }
  }
  return { ...base, top: `${r.bottom + gap}px`, bottom: "auto" }
})

function rowLabel(t: InlineTriggerSpec): string {
  return t.label ?? t.prefix
}

function onRowClick(i: number) {
  emit("pick", i)
}

const scrollRef = ref<HTMLElement | null>(null)

function scrollActiveIntoView() {
  const el = scrollRef.value?.querySelector<HTMLElement>('[data-cmd-row-active="1"]')
  el?.scrollIntoView({ block: "nearest", behavior: "smooth" })
}

watch(
  () => props.activeIndex,
  () => {
    void nextTick(() => scrollActiveIntoView())
  },
)
</script>

<template>
  <Teleport to="body">
    <Transition name="inline-cmd-palette-fade">
      <div
        class="inline-cmd-palette"
        data-chatmsg-inline-ui
        :style="panelStyle"
        role="listbox"
        aria-label="快捷命令"
        @mousedown.prevent
      >
        <header class="inline-cmd-palette__hd">
          <div class="inline-cmd-palette__hd-main">
            <span class="inline-cmd-palette__title">快捷命令</span>
            <span class="inline-cmd-palette__sub" title="匹配当前输入前缀的命令">{{ context.token }}</span>
          </div>
          <span class="inline-cmd-palette__hints">
            <kbd class="inline-cmd-palette__kbd">↑↓</kbd> 导航
            <kbd class="inline-cmd-palette__kbd">↵</kbd> 确认
            <kbd class="inline-cmd-palette__kbd">Esc</kbd> 关闭
          </span>
        </header>

        <div ref="scrollRef" class="inline-cmd-palette__scroll">
          <button
            v-for="(t, i) in context.candidates"
            :key="`${t.id}:${t.prefix}`"
            type="button"
            class="inline-cmd-palette__row"
            :class="{ 'inline-cmd-palette__row--active': i === activeIndex }"
            :data-cmd-row-active="i === activeIndex ? '1' : undefined"
            role="option"
            :aria-selected="i === activeIndex"
            @mousedown.prevent
            @click="onRowClick(i)"
            @mouseenter="emit('hover', i)"
          >
            <span class="inline-cmd-palette__prefix-chip" :title="t.prefix">{{ t.prefix }}</span>
            <span class="inline-cmd-palette__main">
              <span class="inline-cmd-palette__name">{{ rowLabel(t) }}</span>
              <span v-if="t.description" class="inline-cmd-palette__desc">{{ t.description }}</span>
            </span>
          </button>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
/* 与宿主患者弹窗（mdt-patient-mention）同一套：白底、8px 圆角、轻边与单列列表 */
.inline-cmd-palette {
  font-family: inherit;
  color: var(--w3-font-color-normal, var(--text-base, #1c1917));
  background: #fff;
  border: 1px solid
    color-mix(in srgb, var(--w3-font-color-normal, var(--text-base, #0f172a)) 8%, transparent);
  border-radius: 8px;
  box-shadow: 0 1px 3px rgba(15, 23, 42, 0.06);
}

.inline-cmd-palette__hd {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 8px 12px;
  border-bottom: 1px solid
    color-mix(in srgb, var(--w3-font-color-normal, var(--text-base, #0f172a)) 6%, transparent);
  background: #fff;
}

.inline-cmd-palette__hd-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.inline-cmd-palette__title {
  font-size: 14px;
  font-weight: 600;
  color: var(--w3-font-color-normal, var(--text-base, #1c1917));
  letter-spacing: 0;
}

.inline-cmd-palette__sub {
  font-size: 11px;
  font-weight: 400;
  color: var(--w3-font-color-second, var(--text-weak, #64748b));
  font-family: ui-monospace, ui-sans-serif, system-ui, sans-serif;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: min(42vw, 18rem);
}

.inline-cmd-palette__hints {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  font-size: 11px;
  color: var(--w3-font-color-second, var(--text-weak, #64748b));
  font-family: ui-sans-serif, system-ui, sans-serif;
}

.inline-cmd-palette__kbd {
  display: inline-block;
  padding: 0 4px;
  border-radius: 3px;
  border: 1px solid
    color-mix(in srgb, var(--w3-font-color-normal, var(--text-base, #0f172a)) 10%, transparent);
  background: color-mix(in srgb, var(--w3-bg-color-page, var(--background-base, #f8fafc)) 100%, transparent);
  font-size: 10px;
  font-family: ui-monospace, monospace;
}

.inline-cmd-palette__scroll {
  flex: 1 1 auto;
  min-height: 0;
  overflow-y: auto;
  padding: 4px 0 8px;
}

.inline-cmd-palette__row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: calc(100% - 8px);
  margin: 1px 4px;
  padding: 8px 10px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.12s ease;
  font: inherit;
  color: inherit;
}

.inline-cmd-palette__row:not(.inline-cmd-palette__row--active):hover {
  background: color-mix(in srgb, var(--w3-font-color-normal, var(--text-base, #0f172a)) 4%, transparent);
}

.inline-cmd-palette__row--active {
  background: color-mix(
    in srgb,
    var(--w3-color-primary, var(--COLOR-NORMAL, var(--syntax-type, #0f7669))) 8%,
    transparent
  );
}

.inline-cmd-palette__prefix-chip {
  flex-shrink: 0;
  max-width: 7rem;
  padding: 4px 8px;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 600;
  font-family: ui-monospace, monospace;
  line-height: 1.3;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  color: var(--w3-color-primary, var(--COLOR-NORMAL, var(--syntax-type, #0f7669)));
  background: color-mix(
    in srgb,
    var(--w3-color-primary, var(--COLOR-NORMAL, var(--syntax-type, #0f7669))) 8%,
    #ffffff
  );
  border: 1px solid
    color-mix(in srgb, var(--w3-color-primary, var(--COLOR-NORMAL, var(--syntax-type, #0f7669))) 18%, #ffffff);
}

.inline-cmd-palette__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.inline-cmd-palette__name {
  font-size: 14px;
  font-weight: 600;
  color: var(--w3-font-color-normal, var(--text-base, #1c1917));
}

.inline-cmd-palette__desc {
  font-size: 12px;
  color: var(--w3-font-color-second, var(--text-weak, #78716c));
  font-family: ui-sans-serif, system-ui, sans-serif;
  line-height: 1.35;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.inline-cmd-palette-fade-enter-active,
.inline-cmd-palette-fade-leave-active {
  transition: opacity 0.14s ease;
}

.inline-cmd-palette-fade-enter-from,
.inline-cmd-palette-fade-leave-to {
  opacity: 0;
}

@media (prefers-reduced-motion: reduce) {
  .inline-cmd-palette-fade-enter-active,
  .inline-cmd-palette-fade-leave-active {
    transition: none;
  }
}
</style>
