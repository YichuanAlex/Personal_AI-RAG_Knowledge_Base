<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount, nextTick } from "vue"
import type { Component } from "vue"
import DeleteSession from "../session/DeleteSession.vue"

const props = defineProps<{
  sessionID: string | undefined
  parentID: string | undefined
  title: string | undefined
  editing: boolean
  draft: string
  saving: boolean
  menuOpen: boolean
  pendingRename: boolean
  centered: boolean
  language: { t: (k: string, p?: Record<string, string | number>) => string }
  onNavigateBack: () => void
  onTitleDblClick: () => void
  onTitleInput: (value: string) => void
  onTitleKeyDown: (event: KeyboardEvent) => void
  onTitleBlur: () => void
  setTitleRef: (el: HTMLInputElement | undefined) => void
  onMenuOpenChange: (open: boolean) => void
  onCloseAutoFocus: (event: Event) => void
  onRename: () => void
  onArchive: (id: string) => void
  onDelete: (id: string) => Promise<void>
  onInjectPrompt?: () => void
  onShareSession?: () => void
  dialogShow: (fn: () => Component) => void
  extraMenuItems?: { label: string; handler: () => void }[]
  /** 放在 session-thread-paper 内：与列同宽，不再套一层居中 max-width，也不重复水平 padding */
  embedInThreadPaper?: boolean
}>()

const deleteOpen = ref(false)
const menuTriggerRef = ref<HTMLElement | null>(null)
const menuDropdownStyle = ref<Record<string, string>>({})

const MENU_CLASS = "session-title-dropdown-menu"
const TRIGGER_CLASS = "session-title-more-btn"

function calcMenuStyle(): Record<string, string> {
  const trigger = menuTriggerRef.value
  if (!trigger) return { visibility: "hidden" }
  const rect = trigger.getBoundingClientRect()
  return {
    position: "fixed",
    top: `${rect.bottom + 6}px`,
    right: `${Math.max(8, globalThis.innerWidth - rect.right)}px`,
    minWidth: `${Math.max(rect.width, 168)}px`,
    zIndex: "9999",
  }
}

async function refreshMenuPosition() {
  await nextTick()
  menuDropdownStyle.value = calcMenuStyle()
}

function toggleMenu() {
  const next = !props.menuOpen
  if (next) {
    void refreshMenuPosition()
  }
  props.onMenuOpenChange(next)
}

function closeMenu() {
  props.onMenuOpenChange(false)
}

function onDocumentClick(event: MouseEvent) {
  if (!props.menuOpen) return
  const target = event.target as HTMLElement | null
  if (!target) return
  if (target.closest(`.${MENU_CLASS}`)) return
  if (target.closest(`.${TRIGGER_CLASS}`)) return
  closeMenu()
}

function onWindowResize() {
  if (props.menuOpen) {
    menuDropdownStyle.value = calcMenuStyle()
  }
}

watch(
  () => props.menuOpen,
  (open) => {
    if (open) void refreshMenuPosition()
  },
)

onMounted(() => {
  document.addEventListener("click", onDocumentClick)
  globalThis.addEventListener("resize", onWindowResize)
  globalThis.addEventListener("scroll", onWindowResize, true)
})

onBeforeUnmount(() => {
  document.removeEventListener("click", onDocumentClick)
  globalThis.removeEventListener("resize", onWindowResize)
  globalThis.removeEventListener("scroll", onWindowResize, true)
})

function openDeleteDialog() {
  closeMenu()
  deleteOpen.value = true
}

function closeDeleteDialog() {
  deleteOpen.value = false
}
</script>

<template>
  <div v-if="title || parentID" class="sticky top-0 z-30 w-full shrink-0">
    <div
      :class="[
        embedInThreadPaper ? 'w-full' : 'px-4 md:px-6',
        !embedInThreadPaper &&
          centered &&
          'md:min-w-[880px] md:max-w-[880px] md:mx-auto 3xl:min-w-[1280px] 3xl:max-w-[1280px] 4xl:min-w-[1680px] 4xl:max-w-[1680px] 5xl:min-w-[1980px] 5xl:max-w-[1980px]',
      ]"
    >
      <div
        :class="[
          'h-10 w-full flex items-center justify-between gap-2',
          embedInThreadPaper
            ? 'border-b border-[var(--border-weaker-base,rgba(0,0,0,0.06))] bg-transparent'
            : 'bg-background-stronger',
        ]"
      >
        <div class="flex items-center gap-1 min-w-0 flex-1">
          <button
            v-if="parentID"
            type="button"
            class="rounded p-1"
            :aria-label="language.t('common.goBack')"
            @click="onNavigateBack"
          >
            ←
          </button>
          <template v-if="title || editing">
            <input
              v-if="editing"
              :ref="(el) => setTitleRef(el as HTMLInputElement)"
              :value="draft"
              :disabled="saving"
              class="text-16-medium text-text-strong grow min-w-0 border rounded px-1"
              @input="onTitleInput(($event.target as HTMLInputElement).value)"
              @keydown="
                (e: KeyboardEvent) => {
                  e.stopPropagation()
                  onTitleKeyDown(e)
                }
              "
              @blur="onTitleBlur"
            />
            <h1
              v-else
              class="text-16-medium text-text-strong truncate min-w-0 cursor-default"
              @dblclick="onTitleDblClick"
            >
              {{ title }}
            </h1>
          </template>
        </div>
        <div v-if="sessionID" class="shrink-0 flex items-center">
          <button
            ref="menuTriggerRef"
            type="button"
            :class="TRIGGER_CLASS"
            :aria-expanded="menuOpen"
            aria-haspopup="menu"
            @click.stop="toggleMenu()"
          >
            {{ language.t("common.moreOptions") }}
            <span class="session-title-more-arrow" aria-hidden="true">▼</span>
          </button>
        </div>
      </div>
    </div>
  </div>

  <Teleport to="body">
    <div
      v-if="menuOpen"
      :class="MENU_CLASS"
      :style="menuDropdownStyle"
      role="menu"
      @click.stop
    >
      <button
        v-if="onInjectPrompt"
        type="button"
        class="session-title-dropdown-item"
        role="menuitem"
        @click="
          () => {
            onInjectPrompt?.()
            closeMenu()
          }
        "
      >
        注入提示词
      </button>
      <button
        v-if="onShareSession"
        type="button"
        class="session-title-dropdown-item"
        role="menuitem"
        @click="
          () => {
            onShareSession?.()
            closeMenu()
          }
        "
      >
        会话分享
      </button>
      <button type="button" class="session-title-dropdown-item" role="menuitem" @click="onRename()">
        {{ language.t("common.rename") }}
      </button>
      <button
        v-for="item in extraMenuItems"
        :key="item.label"
        type="button"
        class="session-title-dropdown-item"
        role="menuitem"
        @click="
          () => {
            item.handler()
            closeMenu()
          }
        "
      >
        {{ item.label }}
      </button>
      <div class="session-title-dropdown-divider" role="separator" />
      <button
        type="button"
        class="session-title-dropdown-item session-title-dropdown-item--danger"
        role="menuitem"
        @click="openDeleteDialog()"
      >
        {{ language.t("common.delete") }}
      </button>
    </div>
  </Teleport>

  <div
    v-if="deleteOpen && sessionID"
    class="fixed inset-0 z-50 flex items-center justify-center bg-black/40"
    @click.self="closeDeleteDialog"
  >
    <div class="bg-white dark:bg-neutral-900 rounded-lg p-4 max-w-md w-full" @click.stop>
      <DeleteSession
        v-if="sessionID"
        :sessionID="sessionID"
        :onDelete="onDelete"
        @close="closeDeleteDialog"
      />
    </div>
  </div>
</template>

<style scoped>
h1 {
  letter-spacing: -0.3px;
  position: relative;
}

h1::after {
  content: "";
  position: absolute;
  left: 0;
  bottom: -2px;
  width: 100%;
  height: 1.5px;
  background: var(--border-interactive-base, #7c9cf5);
  border-radius: 1px;
  transform: scaleX(0);
  transform-origin: left center;
  transition: transform 0.25s cubic-bezier(0.4, 0, 0.2, 1);
}

h1:hover::after {
  transform: scaleX(1);
}

/* 纸内标题分割线：左右渐隐 */
[class*="border-b"] {
  border-bottom: none !important;
  position: relative;
}

[class*="border-b"]::after {
  content: "";
  position: absolute;
  bottom: 0;
  left: 8%;
  right: 8%;
  height: 1px;
  background: linear-gradient(
    to right,
    transparent,
    var(--border-weaker-base, rgba(0, 0, 0, 0.06)) 25%,
    var(--border-weaker-base, rgba(0, 0, 0, 0.06)) 75%,
    transparent
  );
  pointer-events: none;
}

.session-title-more-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  border: 1px solid var(--border-weak-base, rgba(0, 0, 0, 0.1));
  border-radius: 8px;
  background: var(--surface-raised-stronger, #fff);
  color: var(--text-base, #0f172a);
  font-size: 12px;
  font-weight: 500;
  line-height: 1;
  padding: 6px 10px;
  cursor: pointer;
  transition: background 0.15s, border-color 0.15s;
}

.session-title-more-btn:hover,
.session-title-more-btn[aria-expanded="true"] {
  background: var(--background-weaker-base, rgba(0, 0, 0, 0.04));
  border-color: var(--border-base, rgba(0, 0, 0, 0.14));
}

.session-title-more-arrow {
  font-size: 10px;
  color: var(--text-weaker, #64748b);
  line-height: 1;
}

:global(.session-title-dropdown-menu) {
  background: var(--surface-raised-stronger, #fff);
  border: 1px solid var(--border-weak-base, #e5e5e5);
  border-radius: 10px;
  box-shadow: 0 8px 24px rgba(15, 23, 42, 0.12);
  padding: 4px;
  overflow: hidden;
}

:global(.session-title-dropdown-item) {
  display: block;
  width: 100%;
  padding: 8px 12px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--text-base, #0f172a);
  font-size: 14px;
  line-height: 1.4;
  text-align: left;
  cursor: pointer;
  transition: background 0.1s;
}

:global(.session-title-dropdown-item:hover) {
  background: color-mix(in srgb, var(--w3-font-color-normal, var(--text-base, #0f172a)) 4%, transparent);
}

:global(.session-title-dropdown-item--danger) {
  color: var(--text-danger-base, #dc2626);
}

:global(.session-title-dropdown-item--danger:hover) {
  background: color-mix(in srgb, var(--text-danger-base, #dc2626) 8%, transparent);
}

:global(.session-title-dropdown-divider) {
  height: 1px;
  margin: 4px 8px;
  background: var(--border-weak-base, #e5e5e5);
}
</style>
