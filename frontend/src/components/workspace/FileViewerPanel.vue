<script setup lang="ts">
import { ref, watch, computed, defineAsyncComponent } from 'vue'
import { X, FolderOpen, Copy, Maximize2 } from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import { useWorkspaceStore } from '@/stores/workspace'
import { useRightWorkspaceStore, type ViewerFile } from '@/stores/rightWorkspace'
import { useSessionViewDirectory } from '@/composables/useActiveSessionId'
import { C } from '@/theme/colors'

// file-viewer v2：CSS 静态导入，组件按需加载；通过 options.theme='light' 控制主题
import '@file-viewer/vue3/dist/file-viewer3.css'

const FileViewer = defineAsyncComponent(async () => {
  const m = await import('@file-viewer/vue3-full')
  return (m as any).FileViewer
})

const viewerOptions = {
  theme: 'light' as const,
  toolbar: false,
}

const workspaceStore = useWorkspaceStore()
const rightWorkspace = useRightWorkspaceStore()
const viewDirectory = useSessionViewDirectory()

const props = defineProps<{ file: ViewerFile }>()

const loading = ref(false)
const errorMsg = ref('')
const fileObj = ref<File | null>(null)
// 文本类文件的原始文本（用于复制）；二进制为 null
const fileText = ref<string | null>(null)

const fileName = computed(() => props.file?.name || '文件')
const canCopy = computed(() => !!fileText.value)
const canExpand = computed(() => !!fileObj.value && !loading.value && !errorMsg.value)
const expandOpen = ref(false)

function openExpand() {
  if (!canExpand.value) return
  expandOpen.value = true
}

function closeExpand() {
  expandOpen.value = false
}

watch(expandOpen, (open, _, onCleanup) => {
  if (!open) return
  const onKey = (e: KeyboardEvent) => {
    if (e.key === 'Escape') closeExpand()
  }
  window.addEventListener('keydown', onKey)
  onCleanup(() => window.removeEventListener('keydown', onKey))
})

watch(() => props.file?.path, () => {
  closeExpand()
})

async function fetchFileContent(): Promise<void> {
  if (!props.file?.path) {
    fileObj.value = null
    fileText.value = null
    return
  }
  loading.value = true
  errorMsg.value = ''
  fileObj.value = null
  fileText.value = null
  try {
    const dir =
      props.file?.directory
      || viewDirectory.value
      || workspaceStore.activeWorkspace
      || workspaceStore.defaultWorkspace
    const res = await fetch('/api/workspace/file-content', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ directory: dir, subPath: props.file.path }),
    })
    if (!res.ok) throw new Error(`file-content failed: ${res.status}`)
    const json = await res.json()
    if (!json.success) throw new Error(json.message || '读取文件失败')
    const data = json.data || {}
    const content: string = data.content ?? ''
    const encoding: string = data.encoding ?? 'text'
    const mimeType: string = data.mimeType || 'application/octet-stream'
    const name: string = data.name || props.file.name

    if (encoding === 'base64') {
      const binary = atob(content)
      const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0))
      fileObj.value = new File([bytes], name, { type: mimeType })
      fileText.value = null
    } else {
      fileObj.value = new File([content], name, { type: mimeType })
      fileText.value = content
    }
  } catch (e: any) {
    errorMsg.value = e?.message || '读取文件失败'
    ElMessage.error(errorMsg.value)
  } finally {
    loading.value = false
  }
}

async function copyFileText() {
  if (!fileText.value) return
  try {
    await navigator.clipboard.writeText(fileText.value)
    ElMessage.success('已复制文件文本')
  } catch {
    ElMessage.error('复制失败')
  }
}

// 文件切换时重新拉取
watch(() => props.file?.path, fetchFileContent, { immediate: true })
</script>

<template>
  <div class="file-viewer-panel">
    <!-- Header -->
    <div class="fvp-header">
      <span class="fvp-title" :style="{ color: C.text }">文件浏览</span>
      <button
        type="button"
        class="fvp-icon-btn"
        title="关闭"
        @click="rightWorkspace.closeViewer()"
      >
        <X :size="14" :style="{ color: C.textFaint }" />
      </button>
    </div>

    <!-- 文件名 + 操作工具条 -->
    <div class="fvp-toolbar" :style="{ background: C.panelAlt, borderColor: C.border }">
      <span class="fvp-file-name" :style="{ color: C.textDim }" :title="fileName">{{ fileName }}</span>
      <div class="fvp-toolbar-actions">
        <button
          type="button"
          class="fvp-icon-btn"
          title="大屏预览"
          :disabled="!canExpand"
          @click="openExpand"
        >
          <Maximize2 :size="14" :style="{ color: canExpand ? C.textMute : C.textFaint }" />
        </button>
        <button
          type="button"
          class="fvp-icon-btn"
          title="打开工作空间浏览"
          @click="rightWorkspace.openBrowser()"
        >
          <FolderOpen :size="14" :style="{ color: C.textMute }" />
        </button>
        <button
          type="button"
          class="fvp-icon-btn"
          title="复制文件文本"
          :disabled="!canCopy"
          @click="copyFileText"
        >
          <Copy :size="14" :style="{ color: canCopy ? C.textMute : C.textFaint }" />
        </button>
      </div>
    </div>

    <!-- Body -->
    <div class="fvp-body">
      <div v-if="loading" class="fvp-status" :style="{ color: C.textFaint }">加载中…</div>
      <div v-else-if="errorMsg" class="fvp-status" :style="{ color: C.danger }">
        {{ errorMsg }}
      </div>
      <div v-else-if="fileObj" class="fvp-viewer">
        <Suspense>
          <component :is="FileViewer" :file="fileObj" :options="viewerOptions" />
          <template #fallback>
            <div class="fvp-status" :style="{ color: C.textFaint }">渲染器加载中…</div>
          </template>
        </Suspense>
      </div>
      <div v-else class="fvp-status" :style="{ color: C.textFaint }">该文件类型暂不支持预览</div>
    </div>

    <Teleport to="body">
      <div
        v-if="expandOpen && fileObj"
        class="fvp-expand-overlay"
        @click.self="closeExpand"
      >
        <div
          class="fvp-expand-dialog"
          role="dialog"
          aria-modal="true"
          aria-labelledby="fvp-expand-title"
          :style="{ background: C.panel, borderColor: C.border, boxShadow: C.shadow }"
        >
          <div class="fvp-expand-header" :style="{ borderColor: C.border, background: C.panelAlt }">
            <span id="fvp-expand-title" class="fvp-expand-title" :style="{ color: C.text }" :title="fileName">
              {{ fileName }}
            </span>
            <div class="fvp-expand-header-actions">
              <button
                type="button"
                class="fvp-icon-btn"
                title="复制文件文本"
                :disabled="!canCopy"
                @click="copyFileText"
              >
                <Copy :size="16" :style="{ color: canCopy ? C.textMute : C.textFaint }" />
              </button>
              <button type="button" class="fvp-icon-btn" title="关闭" @click="closeExpand">
                <X :size="16" :style="{ color: C.textMute }" />
              </button>
            </div>
          </div>
          <div class="fvp-expand-body">
            <Suspense>
              <component :is="FileViewer" :file="fileObj" :options="viewerOptions" />
              <template #fallback>
                <div class="fvp-status" :style="{ color: C.textFaint }">渲染器加载中…</div>
              </template>
            </Suspense>
          </div>
        </div>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.file-viewer-panel {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}
.fvp-header {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 0 4px var(--lx-col-header-pb);
  min-height: calc(var(--lx-col-header-row-h) + var(--lx-col-header-pb));
  box-sizing: border-box;
  flex-shrink: 0;
  min-width: 0;
}
.fvp-title {
  font-size: var(--lx-col-header-title-size);
  font-weight: var(--lx-col-header-title-weight);
  line-height: var(--lx-col-header-title-lh);
  font-family: var(--lx-font-body);
  flex: 1;
  min-width: 0;
}
.fvp-toolbar {
  display: flex;
  align-items: center;
  gap: 4px;
  height: 32px;
  padding: 0 6px;
  margin-top: var(--lx-col-subrow-gap);
  margin-bottom: 8px;
  border-radius: 6px;
  border: 1px solid transparent;
  flex-shrink: 0;
}
.fvp-file-name {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  font-family: var(--lx-font-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fvp-toolbar-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}
.fvp-icon-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border: none;
  border-radius: 4px;
  background: none;
  cursor: pointer;
  flex-shrink: 0;
  transition: background 0.15s;
}
.fvp-icon-btn:hover:not(:disabled) {
  background: rgba(24, 33, 22, 0.06);
}
.fvp-icon-btn:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
.fvp-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
}
.fvp-status {
  padding: 16px 12px;
  font-size: 13px;
  font-family: var(--lx-font-body);
}
.fvp-viewer {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

/* 隐藏代码渲染器内部的类型/行数工具条（options 未暴露开关），仅藏这一个元素 */
.fvp-viewer :deep(.code-toolbar) {
  display: none;
}
/* 代码区背景与中间 chat 一致（C.mainBg = #FCFCFA） */
.fvp-viewer :deep(.code-viewer),
.fvp-viewer :deep(.code-area) {
  background: #FCFCFA;
}

.fvp-expand-overlay {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(24, 33, 22, 0.28);
}
.fvp-expand-dialog {
  display: flex;
  flex-direction: column;
  width: min(96vw, 1200px);
  height: min(90vh, 900px);
  border-radius: 12px;
  border: 1px solid transparent;
  overflow: hidden;
}
.fvp-expand-header {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  border-bottom: 1px solid transparent;
  flex-shrink: 0;
}
.fvp-expand-title {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  font-weight: 600;
  font-family: var(--lx-font-body);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fvp-expand-header-actions {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}
.fvp-expand-body {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
}
.fvp-expand-body :deep(.code-toolbar) {
  display: none;
}
.fvp-expand-body :deep(.code-viewer),
.fvp-expand-body :deep(.code-area) {
  background: #FCFCFA;
}
</style>
