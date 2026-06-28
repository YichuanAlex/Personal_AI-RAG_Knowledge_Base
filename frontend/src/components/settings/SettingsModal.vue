<script setup lang="ts">
import { ref, watch } from 'vue'
import { X, FolderOpen, Check, Plus, Trash2 } from 'lucide-vue-next'
import { ElMessage } from 'element-plus'
import { C } from '@/theme/colors'
import { useWorkspaceStore } from '@/stores/workspace'
import { useSettingsStore } from '@/stores/settings'

const props = defineProps<{ show: boolean }>()
const emit = defineEmits<{ close: [] }>()

const workspaceStore = useWorkspaceStore()
const settingsStore = useSettingsStore()

/** 桌面嵌入环境：Electron bridge (window.api) 存在时判定为 desktop */
const isDesktop = typeof window !== 'undefined' && !!window.api

const defaultWorkspace = ref('')
// 用户配置本地草稿（保存时再写回 store）
const email = ref('')
const tfsToken = ref('')

// 打开时同步当前值到输入框
watch(
  () => props.show,
  (val) => {
    if (val) {
      defaultWorkspace.value = workspaceStore.defaultWorkspace
      email.value = settingsStore.user.email
      tfsToken.value = settingsStore.user.tfsToken
    }
  },
)

function handleClose() {
  emit('close')
}

async function chooseDirectory() {
  try {
    if (window.api?.invoke) {
      const path = await window.api.invoke('dialog:openDirectory')
      if (typeof path === 'string' && path.trim()) {
        defaultWorkspace.value = path.trim()
        return
      }
      if (path === undefined || path === null) return
    }
    // @ts-expect-error Chromium File System Access API
    if (typeof (window.showDirectoryPicker) === 'function') {
      // @ts-expect-error 同上
      const handle = await window.showDirectoryPicker()
      if (handle) {
        ElMessage.warning('当前环境不支持直接获取路径，请在输入框中确认工作空间路径')
        return
      }
    }
    ElMessage.warning('当前环境未提供文件夹选择器，请手动输入路径')
  } catch (e: any) {
    ElMessage.error(e?.message || '选择文件夹失败')
  }
}

function addModel() {
  settingsStore.addModel()
}

function removeModel(id: string) {
  settingsStore.removeModel(id)
}

function handleSave() {
  const path = defaultWorkspace.value.trim()
  if (!path) {
    ElMessage.warning('请填写默认工作空间路径')
    return
  }
  // 默认工作空间
  workspaceStore.setDefaultWorkspace(path)
  workspaceStore.setActiveWorkspace(path)
  // 用户配置
  settingsStore.setUserProfile({ email: email.value.trim(), tfsToken: tfsToken.value.trim() })
  ElMessage.success('设置已保存')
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
          class="modal-card flex max-h-[85vh] w-[600px] flex-col overflow-hidden rounded-2xl border shadow-2xl"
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
          <div class="flex flex-col gap-6 overflow-y-auto px-6 py-6">
            <!-- 默认工作空间 -->
            <section class="flex flex-col gap-2">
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
            </section>

            <!-- 模型配置（多配） -->
            <section class="flex flex-col gap-2">
              <div class="flex items-center justify-between">
                <label class="text-[13px] font-medium" :style="{ color: C.text }">
                  模型配置
                </label>
                <button
                  class="inline-flex h-7 items-center gap-1 rounded-lg border px-2.5 text-[12px] font-medium transition-all hover:opacity-90"
                  :style="{ borderColor: C.borderStrong, color: C.textDim }"
                  @click="addModel"
                >
                  <Plus :size="13" /> 新增
                </button>
              </div>
              <p class="text-[12px] leading-relaxed" :style="{ color: C.textMute }">
                支持配置多组模型。每组包含 API Key、Base URL 和模型 ID。本期仅本地保存，后端对接后续开放。
              </p>

              <div v-if="settingsStore.models.length === 0" class="rounded-lg border border-dashed px-3 py-4 text-center text-[12px]"
                :style="{ borderColor: C.borderStrong, color: C.textFaint }"
              >
                暂无模型配置，点击右上角「新增」添加
              </div>

              <div
                v-for="m in settingsStore.models"
                :key="m.id"
                class="flex flex-col gap-2 rounded-xl border p-3"
                :style="{ borderColor: C.border, background: C.panelAlt }"
              >
                <div class="flex items-center gap-2">
                  <input
                    v-model="m.name"
                    type="text"
                    placeholder="配置名称（可选，如：默认模型）"
                    class="min-w-0 flex-1 rounded-lg border px-2.5 py-1.5 text-[12px] outline-none transition-all"
                    :style="{ borderColor: C.borderStrong, color: C.text, background: C.panel }"
                  />
                  <button
                    class="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-lg border transition-all hover:opacity-90"
                    :style="{ borderColor: C.borderStrong, color: C.textMute }"
                    title="删除该配置"
                    @click="removeModel(m.id)"
                  >
                    <Trash2 :size="13" />
                  </button>
                </div>
                <div class="grid grid-cols-1 gap-2">
                  <input
                    v-model="m.apiKey"
                    type="password"
                    placeholder="API Key"
                    class="w-full rounded-lg border px-2.5 py-1.5 text-[12px] outline-none transition-all"
                    :style="{ borderColor: C.borderStrong, color: C.text, background: C.panel }"
                  />
                  <input
                    v-model="m.baseUrl"
                    type="text"
                    placeholder="Base URL（如 https://api.example.com/v1）"
                    class="w-full rounded-lg border px-2.5 py-1.5 text-[12px] outline-none transition-all"
                    :style="{ borderColor: C.borderStrong, color: C.text, background: C.panel }"
                  />
                  <input
                    v-model="m.modelId"
                    type="text"
                    placeholder="模型 ID（如 glm-4.6）"
                    class="w-full rounded-lg border px-2.5 py-1.5 text-[12px] outline-none transition-all"
                    :style="{ borderColor: C.borderStrong, color: C.text, background: C.panel }"
                  />
                </div>
              </div>
            </section>

            <!-- 用户配置 -->
            <section class="flex flex-col gap-2">
              <label class="text-[13px] font-medium" :style="{ color: C.text }">
                用户配置
              </label>
              <p class="text-[12px] leading-relaxed" :style="{ color: C.textMute }">
                邮箱与 TFS 令牌。本期仅本地保存，后端对接后续开放。
              </p>
              <div class="flex flex-col gap-2">
                <input
                  v-model="email"
                  type="text"
                  placeholder="邮箱（如 you@example.com）"
                  class="w-full rounded-lg border px-3 py-2 text-[13px] outline-none transition-all"
                  :style="{ borderColor: C.borderStrong, color: C.text, background: C.panelAlt }"
                />
                <input
                  v-model="tfsToken"
                  type="password"
                  placeholder="TFS 令牌"
                  class="w-full rounded-lg border px-3 py-2 text-[13px] outline-none transition-all"
                  :style="{ borderColor: C.borderStrong, color: C.text, background: C.panelAlt }"
                />
              </div>
            </section>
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
