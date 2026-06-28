<template>
  <div v-if="previewFile" data-component="report-file-preview" class="report-file-preview">
    <div class="report-file-preview__body">
      <Suspense>
        <component :is="FileViewer" :file="previewFile" />
        <template #fallback>
          <div class="report-file-preview__loading">正在加载预览…</div>
        </template>
      </Suspense>
    </div>

    <Teleport to="body">
      <div
        v-if="fullscreenOpen"
        data-component="report-file-preview-overlay"
        class="report-file-preview-overlay"
        @click.self="closeFullscreen"
      >
        <div class="report-file-preview-overlay__panel">
          <div class="report-file-preview-overlay__header">
            <span class="report-file-preview-overlay__title">{{ fileName }}</span>
            <button
              type="button"
              class="report-file-preview-overlay__close"
              :aria-label="t('ui.messagePart.filePreview.close')"
              @click="closeFullscreen"
            >
              <Icon name="close" size="small" />
            </button>
          </div>
          <div class="report-file-preview-overlay__body">
            <Suspense>
              <component :is="FileViewer" :file="previewFile" />
              <template #fallback>
                <div class="report-file-preview__loading">正在加载预览…</div>
              </template>
            </Suspense>
          </div>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<script setup lang="ts">
import { computed, defineAsyncComponent, onUnmounted, ref, watch } from "vue"
import type { Component } from "vue"
import { PathUtil } from "../../../shared/agutils/PathUtil"
import Icon from "../../../widget/icon/Icon.vue"
import { useI18n } from "../../../widget/context"

import "@flyfish-group/file-viewer3/dist/file-viewer3.css"

const FileViewer = defineAsyncComponent(async () => {
  const m = await import("@flyfish-group/file-viewer3")
  return m.FileViewer as unknown as Component
})

const props = defineProps<{
  filePath?: string
  content?: string
}>()

const { t } = useI18n()
const fullscreenOpen = ref(false)

const fileName = computed(() => PathUtil.getFilename(props.filePath ?? "report.md"))

const previewFile = computed((): File | undefined => {
  const path = props.filePath ?? ""
  const content = props.content ?? ""
  if (!path || !content.trim()) return undefined
  const lower = fileName.value.toLowerCase()
  if (lower.endsWith(".md") || lower.endsWith(".markdown")) {
    return new File([content], fileName.value, { type: "text/markdown" })
  }
  if (lower.endsWith(".pdf")) {
    try {
      const binary = atob(content)
      const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0))
      return new File([bytes], fileName.value, { type: "application/pdf" })
    } catch {
      return undefined
    }
  }
  return undefined
})

function openFullscreen() {
  fullscreenOpen.value = true
}

function closeFullscreen() {
  fullscreenOpen.value = false
}

function exportFile() {
  const file = previewFile.value
  if (!file) return
  const url = URL.createObjectURL(file)
  const anchor = document.createElement("a")
  anchor.href = url
  anchor.download = file.name
  anchor.rel = "noopener"
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(url)
}

function onKeydown(event: KeyboardEvent) {
  if (event.key === "Escape") closeFullscreen()
}

watch(fullscreenOpen, (open) => {
  if (open) {
    document.body.style.overflow = "hidden"
    window.addEventListener("keydown", onKeydown)
  } else {
    document.body.style.overflow = ""
    window.removeEventListener("keydown", onKeydown)
  }
})

onUnmounted(() => {
  document.body.style.overflow = ""
  window.removeEventListener("keydown", onKeydown)
})

defineExpose({ openFullscreen, closeFullscreen, exportFile })
</script>

<style scoped>
.report-file-preview {
  overflow: hidden;
  background: #fff;
}
.report-file-preview__body {
  min-height: 12rem;
  max-height: min(70vh, 40rem);
  overflow: auto;
}
.report-file-preview__loading {
  padding: 1rem;
  font-size: var(--font-size-base);
  color: rgb(113 113 122);
}

.report-file-preview-overlay {
  position: fixed;
  inset: 0;
  z-index: 10000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 1.5rem;
  background: rgba(0, 0, 0, 0.72);
}

.report-file-preview-overlay__panel {
  display: flex;
  flex-direction: column;
  width: min(96vw, 72rem);
  height: min(92vh, 56rem);
  border: 1px solid rgb(228 228 231);
  border-radius: 10px;
  background: #fff;
  box-shadow: 0 16px 48px rgba(0, 0, 0, 0.28);
  overflow: hidden;
}

.report-file-preview-overlay__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 0.75rem;
  padding: 0.625rem 0.875rem;
  border-bottom: 1px solid rgb(244 244 245);
  background: rgb(250 250 250);
}

.report-file-preview-overlay__title {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--font-size-base);
  font-weight: 600;
  color: rgb(39 39 42);
}

.report-file-preview-overlay__close {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: rgb(82 82 91);
  cursor: pointer;
}

.report-file-preview-overlay__close:hover {
  background: rgb(244 244 245);
  color: rgb(39 39 42);
}

.report-file-preview-overlay__body {
  flex: 1;
  min-height: 0;
  overflow: auto;
}
</style>
