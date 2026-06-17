<script setup lang="ts">
import { ref, computed, watch, onMounted, onUnmounted, nextTick } from "vue"
import type { Component } from "vue"
import DeleteSession from "../session/DeleteSession.vue"
import { formatSessionTitle } from "../prompt/skillMessageDisplay"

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
  onSaveAsQuery?: () => void
  onShareSession?: () => void
  dialogShow: (fn: () => Component) => void
  extraMenuItems?: { label: string; handler: () => void }[]
  /** 放在 session-thread-paper 内：与列同宽，不再套一层居中 max-width，也不重复水平 padding */
  embedInThreadPaper?: boolean
}>()

const deleteOpen = ref(false)

function openDeleteDialog() {
  deleteOpen.value = true
}

function closeDeleteDialog() {
  deleteOpen.value = false
}

// ── 菜单管理 ──
const triggerRef = ref<HTMLElement | null>(null)
const menuRef = ref<HTMLElement | null>(null)

function closeMenu() {
  if (props.menuOpen) {
    props.onMenuOpenChange(false)
  }
}

function onDocumentClick(event: MouseEvent) {
  if (!props.menuOpen) return
  const target = event.target as Node
  if (menuRef.value?.contains(target) || triggerRef.value?.contains(target)) return
  closeMenu()
}

function onDocumentKeydown(event: KeyboardEvent) {
  if (!props.menuOpen) return
  if (event.key === "Escape") {
    closeMenu()
    return
  }
  if (event.key === "ArrowDown" || event.key === "ArrowUp") {
    event.preventDefault()
    const items = menuRef.value?.querySelectorAll<HTMLElement>('[role="menuitem"]:not([aria-disabled="true"])')
    if (!items || items.length === 0) return
    const current = document.activeElement
    const idx = Array.from(items).indexOf(current as HTMLElement)
    const next = event.key === "ArrowDown" ? (idx + 1) % items.length : (idx - 1 + items.length) % items.length
    items[next]?.focus()
  }
}

function focusFirstMenuItem() {
  nextTick(() => {
    menuRef.value?.querySelector<HTMLElement>('[role="menuitem"]:not([aria-disabled="true"])')?.focus()
  })
}

watch(() => props.menuOpen, (open) => {
  if (open) {
    focusFirstMenuItem()
  } else {
    triggerRef.value?.focus()
  }
})

onMounted(() => {
  document.addEventListener("click", onDocumentClick, true)
  document.addEventListener("keydown", onDocumentKeydown)
})

onUnmounted(() => {
  document.removeEventListener("click", onDocumentClick, true)
  document.removeEventListener("keydown", onDocumentKeydown)
})

const displayTitle = computed(() => formatSessionTitle(props.title ?? ""))

const menuStyle = computed(() => {
  if (!triggerRef.value) return { top: "0px", right: "0px" }
  const rect = triggerRef.value.getBoundingClientRect()
  return {
    top: `${rect.bottom + 4}px`,
    right: `${window.innerWidth - rect.right}px`,
    minWidth: `${Math.max(rect.width, 160)}px`,
  }
})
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
              {{ displayTitle }}
            </h1>
          </template>
        </div>
        <div v-if="sessionID" class="shrink-0 flex items-center gap-2">
          <button
            ref="triggerRef"
            type="button"
            class="rounded border px-2 py-1 text-xs hover:bg-gray-100 dark:hover:bg-neutral-800"
            :aria-label="language.t('common.moreOptions')"
            aria-haspopup="true"
            :aria-expanded="menuOpen"
            @click="onMenuOpenChange(!menuOpen)"
          >
            ⋮
          </button>
          <Teleport to="body">
            <Transition name="menu-fade">
              <div
                v-if="menuOpen"
                ref="menuRef"
                role="menu"
                :style="menuStyle"
                class="fixed z-50 flex flex-col rounded border bg-white p-1 shadow-lg dark:bg-neutral-900 dark:border-neutral-700 max-h-80 overflow-y-auto"
              >
                <button v-if="onSaveAsQuery" role="menuitem" type="button" class="text-left px-3 py-1.5 text-sm rounded hover:bg-gray-100 dark:hover:bg-neutral-800" @click="onSaveAsQuery(); closeMenu()">
                  新增查询
                </button>
                <button v-if="onShareSession" role="menuitem" type="button" class="text-left px-3 py-1.5 text-sm rounded hover:bg-gray-100 dark:hover:bg-neutral-800" @click="onShareSession(); closeMenu()">
                  会话分享
                </button>
                <button role="menuitem" type="button" class="text-left px-3 py-1.5 text-sm rounded hover:bg-gray-100 dark:hover:bg-neutral-800" @click="onRename(); closeMenu()">
                  {{ language.t("common.rename") }}
                </button>
                <button
                  v-for="item in extraMenuItems"
                  :key="item.label"
                  role="menuitem"
                  type="button"
                  class="text-left px-3 py-1.5 text-sm rounded hover:bg-gray-100 dark:hover:bg-neutral-800"
                  @click="item.handler(); closeMenu()"
                >
                  {{ item.label }}
                </button>
                <hr class="my-1" />
                <button role="menuitem" type="button" class="text-left px-3 py-1.5 text-sm rounded text-red-600 hover:bg-red-50 dark:hover:bg-red-950" @click="openDeleteDialog(); closeMenu()">
                  {{ language.t("common.delete") }}
                </button>
              </div>
            </Transition>
          </Teleport>
        </div>
      </div>
    </div>
  </div>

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
  background: linear-gradient(to right, transparent, var(--border-weaker-base, rgba(0, 0, 0, 0.06)) 25%, var(--border-weaker-base, rgba(0, 0, 0, 0.06)) 75%, transparent);
  pointer-events: none;
}

/* 菜单过渡动画 */
.menu-fade-enter-active,
.menu-fade-leave-active {
  transition: opacity 0.15s ease, transform 0.15s ease;
}

.menu-fade-enter-from,
.menu-fade-leave-to {
  opacity: 0;
  transform: scale(0.95) translateY(-4px);
}
</style>
