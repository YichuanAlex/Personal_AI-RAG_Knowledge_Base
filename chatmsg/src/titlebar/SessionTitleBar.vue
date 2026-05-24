<script setup lang="ts">
import { ref } from "vue"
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
        <div v-if="sessionID" class="shrink-0 flex items-center gap-2">
          <button
            type="button"
            class="rounded border px-2 py-1 text-xs"
            @click="onMenuOpenChange(!menuOpen)"
          >
            {{ language.t("common.moreOptions") }}
          </button>
          <div
            v-if="menuOpen"
            class="absolute right-4 mt-8 z-40 flex flex-col rounded border bg-white p-2 shadow dark:bg-neutral-900"
          >
            <button v-if="onSaveAsQuery" type="button" class="text-left px-2 py-1 text-sm" @click="onSaveAsQuery()">
              新增查询
            </button>
            <button
              v-if="onShareSession"
              type="button"
              class="text-left px-2 py-1 text-sm"
              @click="
                () => {
                  onShareSession?.()
                  onMenuOpenChange(false)
                }
              "
            >
              会话分享
            </button>
            <button type="button" class="text-left px-2 py-1 text-sm" @click="onRename()">
              {{ language.t("common.rename") }}
            </button>
            <!-- 扩展菜单项 -->
            <button
              v-for="item in extraMenuItems"
              :key="item.label"
              type="button"
              class="text-left px-2 py-1 text-sm"
              @click="item.handler(); onMenuOpenChange(false)"
            >
              {{ item.label }}
            </button>
            <hr class="my-1" />
            <button
              type="button"
              class="text-left px-2 py-1 text-sm text-red-600"
              @click="openDeleteDialog()"
            >
              {{ language.t("common.delete") }}
            </button>
            <button type="button" class="text-left px-2 py-1 text-xs text-neutral-500" @click="onMenuOpenChange(false)">
              关闭菜单
            </button>
          </div>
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
</style>
