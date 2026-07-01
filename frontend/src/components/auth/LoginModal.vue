<script setup lang="ts">
import { ref, watch } from 'vue'
import { X } from 'lucide-vue-next'
import { useUserStore } from '@/stores/user'
import { C } from '@/theme/colors'

const props = defineProps<{ show: boolean }>()
const emit = defineEmits<{ close: [] }>()

const userStore = useUserStore()
const username = ref('')
const password = ref('')
const submitting = ref(false)
const errorMessage = ref('')

watch(
  () => props.show,
  (visible) => {
    if (visible) {
      username.value = ''
      password.value = ''
      errorMessage.value = ''
      submitting.value = false
    }
  },
)

function handleClose() {
  if (submitting.value) return
  emit('close')
}

async function onSubmit() {
  errorMessage.value = ''
  const user = username.value.trim()
  if (!user || !password.value) {
    errorMessage.value = '请输入工号和密码'
    return
  }
  submitting.value = true
  try {
    await userStore.applyLogin(user, password.value)
    emit('close')
    window.location.reload()
  } catch (e) {
    errorMessage.value = e instanceof Error ? e.message : '登录失败'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <Teleport to="body">
    <Transition name="modal">
      <div
        v-if="show"
        class="login-overlay"
        @mousedown.self="handleClose"
      >
        <div
          class="login-card"
          :style="{ borderColor: C.border, background: C.panel, boxShadow: C.shadow }"
          @click.stop
        >
          <div class="login-header" :style="{ borderColor: C.border }">
            <div>
              <h3 class="login-title" :style="{ color: C.text }">登录灵犀</h3>
              <p class="login-subtitle" :style="{ color: C.textMute }">使用 PMIS 工号与密码登录</p>
            </div>
            <button
              type="button"
              class="close-btn"
              :style="{ color: C.textMute }"
              :disabled="submitting"
              @click="handleClose"
            >
              <X :size="18" />
            </button>
          </div>

          <form class="login-form" @submit.prevent="onSubmit">
            <label class="field-label" :style="{ color: C.textDim }">工号</label>
            <input
              v-model="username"
              class="field-input"
              type="text"
              autocomplete="username"
              placeholder="请输入工号"
              :disabled="submitting"
            />

            <label class="field-label" :style="{ color: C.textDim }">密码</label>
            <input
              v-model="password"
              class="field-input"
              type="password"
              autocomplete="current-password"
              placeholder="PMIS 密码"
              :disabled="submitting"
            />

            <p v-if="errorMessage" class="error-text" :style="{ color: C.red }">{{ errorMessage }}</p>

            <button
              type="submit"
              class="submit-btn"
              :style="{ background: C.accent, color: C.onDark }"
              :disabled="submitting"
            >
              {{ submitting ? '登录中…' : '登录' }}
            </button>
          </form>

          <button
            type="button"
            class="guest-link"
            :style="{ color: C.textMute }"
            :disabled="submitting"
            @click="handleClose"
          >
            以访客身份继续
          </button>
        </div>
      </div>
    </Transition>
  </Teleport>
</template>

<style scoped>
.login-overlay {
  position: fixed;
  inset: 0;
  z-index: 50;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: rgba(0, 0, 0, 0.2);
  backdrop-filter: blur(4px);
}

.login-card {
  width: 100%;
  max-width: 400px;
  border: 1px solid;
  border-radius: 16px;
  padding: 0 28px 24px;
}

.login-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  padding: 24px 0 16px;
  border-bottom: 1px solid;
  margin-bottom: 20px;
}

.login-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
}

.login-subtitle {
  margin: 6px 0 0;
  font-size: 13px;
}

.close-btn {
  border: none;
  background: transparent;
  border-radius: 8px;
  padding: 6px;
  cursor: pointer;
}

.close-btn:hover:not(:disabled) {
  background: rgba(24, 33, 22, 0.06);
}

.close-btn:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.field-label {
  font-size: 13px;
  margin-top: 8px;
}

.field-input {
  width: 100%;
  box-sizing: border-box;
  border: 1px solid rgba(24, 33, 22, 0.12);
  border-radius: 10px;
  padding: 10px 12px;
  font-size: 14px;
  background: #fff;
}

.field-input:focus {
  outline: 2px solid rgba(31, 143, 99, 0.25);
  border-color: rgba(31, 143, 99, 0.45);
}

.error-text {
  margin: 8px 0 0;
  font-size: 13px;
}

.submit-btn {
  margin-top: 16px;
  border: none;
  border-radius: 10px;
  padding: 11px 16px;
  font-size: 14px;
  font-weight: 600;
  cursor: pointer;
}

.submit-btn:disabled {
  opacity: 0.7;
  cursor: not-allowed;
}

.guest-link {
  margin-top: 16px;
  border: none;
  background: transparent;
  font-size: 13px;
  cursor: pointer;
  padding: 0;
}

.modal-enter-active,
.modal-leave-active {
  transition: opacity 0.18s ease;
}

.modal-enter-active .login-card,
.modal-leave-active .login-card {
  transition: transform 0.18s ease, opacity 0.18s ease;
}

.modal-enter-from,
.modal-leave-to {
  opacity: 0;
}

.modal-enter-from .login-card,
.modal-leave-to .login-card {
  transform: translateY(8px) scale(0.98);
  opacity: 0;
}
</style>
