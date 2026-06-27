<script setup lang="ts">
import { ref, watch } from 'vue'
import { X, FolderOpen, Check } from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import { C } from '@/theme/colors'
import { useWorkspaceStore } from '@/stores/workspace'

const props = defineProps<{ show: boolean }>()
const emit = defineEmits<{ close: [] }>()

const workspaceStore = useWorkspaceStore()

/** 桌面嵌入环境：Electron bridge (window.api) 存在时判定为 desktop */
const isDesktop = typeof window !== 'undefined' && !!window.api

const defaultWorkspace = ref('')

// 打开时同步当前默认工作空间到输入框
watch(
  () => props.show,
  (val) => {
    if (val) defaultWorkspace.value = workspaceStore.defaultWorkspace
  },
)

function handleClose() {
  emit('close')
}

async function chooseDirectory() {
  // 优先走 Electron bridge；其次 Chromium 原生目录选择器；都不可用时回退手动输入
  try {
    if (window.api?.invoke) {
      const path = await window.api.invoke('dialog:openDirectory')
      if (typeof path === 'string' && path.trim()) {
        defaultWorkspace.value = path.trim()
        return
      }
      if (path === undefined || path === null) return // 用户取消
    }
    // @ts-expect-error Chromium File System Access API（部分浏览器/桌面壳支持）
    if (typeof (window.showDirectoryPicker) === 'function') {
      // @ts-expect-error 同上
      const handle = await window.showDirectoryPicker()
      if (handle) {
        // showDirectoryPicker 只能拿到句柄，无法直接得绝对路径；提示用户手动确认
        ElMessage.warning('当前环境不支持直接获取路径，请在输入框中确认工作空间路径')
        return
      }
    }
    ElMessage.warning('当前环境未提供文件夹选择器，请手动输入路径')
  } catch (e: any) {
    ElMessage.error(e?.message || '选择文件夹失败')
  }
}

function handleSave() {
  const path = defaultWorkspace.value.trim()
  if (!path) {
    ElMessage.warning('请填写默认工作空间路径')
    return
  }
  workspaceStore.setDefaultWorkspace(path)
  // 保存后立即把当前活跃工作空间也切到新默认值
  workspaceStore.setActiveWorkspace(path)
  ElMessage.success('已保存并切换到新默认工作空间')
  emit('close')
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="show"
        class="fixed inset-0 z-40 flex items-center justify-center bg-black/20 backdrop-blur-sm"
        @mousedown.self="handleClose"
      >
        <div
          class="modal-card flex max-h-[85vh] w-[520px] flex-col overflow-hidden rounded-2xl border shadow-2xl"
          :style="{ borderColor: C.border, background: C.panel }"
          @click.stop
        >
          <!-- Header -->
          <div
            class="flex items-center justify-between border-b px-6 py-4"
            :style="{ borderColor: C.border }"
          >
            <h3 class="text-lg font-semibold" :style="{ color: C.text }">系统设置</h3>
            <button
              class="rounded-lg p-2 transition-all hover:bg-black/5"
              :style="{ color: C.textMute }"
              @click="handleClose"
            >
              <X :size="18" />
            </button>
          </div>

          <!-- Body -->
          <div class="flex flex-col gap-5 px-6 py-6">
            <!-- 默认工作空间 -->
            <div class="flex flex-col gap-2">
              <label class="text-[13px] font-medium" :style="{ color: C.text }">
                默认工作空间
              </label>
              <p class="text-[12px] leading-relaxed" :style="{ color: C.textMute }">
                新建任务时默认使用的工作空间目录。浏览器环境可直接填写路径；桌面环境可点击右侧按钮选择文件夹。
              </p>
              <div class="flex items-center gap-2">
                <input
                  v-model="defaultWorkspace"
                  type="text"
                  placeholder="例如：/Users/me/project/workspace"
                  class="min-w-0 flex-1 rounded-lg border px-3 py-2 text-[13px] outline-none transition-all"
                  :style="{
                    borderColor: C.borderStrong,
                    color: C.text,
                    background: C.panelAlt,
                  }"
                />
                <button
                  v-if="isDesktop"
                  class="inline-flex h-9 shrink-0 items-center gap-1.5 rounded-lg border px-3 text-[13px] font-medium transition-all hover:opacity-90"
                  :style="{ borderColor: C.borderStrong, color: C.textDim }"
                  @click="chooseDirectory"
                >
                  <FolderOpen :size="14" /> 选择
                </button>
              </div>
            </div>
          </div>

          <!-- Footer -->
          <div
            class="flex items-center justify-end gap-2 border-t px-6 py-4"
            :style="{ borderColor: C.border }"
          >
            <button
              class="rounded-lg border px-4 py-2 text-[13px] font-medium transition-all hover:bg-black/5"
              :style="{ borderColor: C.borderStrong, color: C.textDim }"
              @click="handleClose"
            >
              取消
            </button>
            <button
              class="inline-flex items-center gap-1.5 rounded-lg px-4 py-2 text-[13px] font-medium transition-all hover:opacity-90"
              :style="{ background: C.text, color: C.onDark }"
              @click="handleSave"
            >
              <Check :size="14" /> 保存
            </button>
          </div>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.modal-enter-active,
.modal-leave-active {
  transition: opacity 0.18s ease;
}
.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}
</style>
