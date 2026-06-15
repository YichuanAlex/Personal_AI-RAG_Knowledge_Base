<script setup lang="ts">
import { computed, reactive, ref, watch } from "vue"

export type McpAuthEnv = Record<string, string>

const props = defineProps<{
  visible: boolean
  serverId: string
  serverName: string
  formType: string
  initialAuth?: McpAuthEnv
}>()

const emit = defineEmits<{
  close: []
  save: [env: McpAuthEnv]
}>()

const form = reactive<McpAuthEnv>({})
const submitting = ref(false)
const error = ref("")

const title = computed(() => `${props.serverName} 配置`)

function resetForm() {
  Object.keys(form).forEach((k) => delete form[k])
  Object.assign(form, props.initialAuth ?? {})
  error.value = ""
}

watch(
  () => [props.visible, props.initialAuth, props.formType] as const,
  ([visible]) => {
    if (visible) {
      submitting.value = false
      resetForm()
    }
  },
  { immediate: true, deep: true },
)

function onSave() {
  submitting.value = true
  error.value = ""
  emit("save", { ...form })
}

function onClose() {
  error.value = ""
  emit("close")
}

function setError(message: string) {
  error.value = message
  submitting.value = false
}

defineExpose({ setError })
</script>

<template>
  <Teleport to="body">
    <div v-if="visible" class="login-overlay" @click.self="onClose">
      <div class="login-dialog">
        <div class="login-dialog__header">
          <h2 class="login-dialog__title">{{ title }}</h2>
          <button type="button" class="login-dialog__close" @click="onClose">&times;</button>
        </div>

        <div class="login-dialog__body">
          <template v-if="formType === 'tdx'">
            <label class="login-field">
              <span class="login-field__name">TDX_API_KEY</span>
              <input v-model="form.TDX_API_KEY" type="text" class="login-field__input" />
            </label>
            <label class="login-field">
              <span class="login-field__name">WENDA_TDX_AUTH</span>
              <input v-model="form.WENDA_TDX_AUTH" type="text" class="login-field__input" />
            </label>
          </template>

          <template v-else-if="formType === 'img'">
            <label class="login-field">
              <span class="login-field__name">IMG_MCP_API_KEY</span>
              <input v-model="form.IMG_MCP_API_KEY" type="text" class="login-field__input" />
            </label>
            <label class="login-field">
              <span class="login-field__name">IMG_MCP_BASE_URL</span>
              <input v-model="form.IMG_MCP_BASE_URL" type="text" class="login-field__input" />
            </label>
            <label class="login-field">
              <span class="login-field__name">IMG_MCP_MODEL</span>
              <input v-model="form.IMG_MCP_MODEL" type="text" class="login-field__input" />
            </label>
          </template>

          <template v-else-if="formType === 'tfs'">
            <label class="login-field">
              <span class="login-field__name">TFS_URL</span>
              <input v-model="form.TFS_URL" type="text" class="login-field__input" />
            </label>
            <label class="login-field">
              <span class="login-field__name">TFS_PAT</span>
              <input v-model="form.TFS_PAT" type="password" class="login-field__input" />
            </label>
            <label class="login-field">
              <span class="login-field__name">TFS_COLLECTION</span>
              <input v-model="form.TFS_COLLECTION" type="text" class="login-field__input" />
            </label>
          </template>

          <p v-if="error" class="login-error">{{ error }}</p>
        </div>

        <div class="login-dialog__actions">
          <button type="button" class="login-dialog-btn login-dialog-btn--cancel" @click="onClose">取消</button>
          <button
            type="button"
            class="login-dialog-btn login-dialog-btn--primary"
            :disabled="submitting"
            @click="onSave"
          >
            {{ submitting ? "保存中..." : "保存并启用" }}
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>