<script setup lang="ts">
import { reactive, ref, watch } from "vue"
import type { DbConnectResult, DatasourceAuth } from "../session/DbSessionApi"
import { datasourceAuthToForm } from "../session/DbSessionApi"

const props = defineProps<{
  visible: boolean
  datasourceName?: string
  initialAuth?: DatasourceAuth
}>()

const emit = defineEmits<{
  close: []
  connect: [auth: DatasourceAuth]
}>()

const form = reactive<DatasourceAuth>({
  jdbcUrl: "",
  username: "",
  password: "",
  driverClassName: "",
  connectionTimeoutMs: "5000",
})
const submitting = ref(false)
const connectResult = ref<DbConnectResult | null>(null)
const showPassword = ref(false)

function resetForm() {
  const seed = props.initialAuth ? datasourceAuthToForm(props.initialAuth) : form
  Object.assign(form, seed)
}

watch(
  () => [props.visible, props.initialAuth, props.datasourceName] as const,
  ([visible]) => {
    if (visible) {
      connectResult.value = null
      submitting.value = false
      resetForm()
    }
  },
  { immediate: true, deep: true },
)

function onConnect() {
  submitting.value = true
  connectResult.value = null
  emit("connect", { ...form })
}

function onClose() {
  connectResult.value = null
  emit("close")
}

function setResult(r: DbConnectResult) {
  connectResult.value = r
  submitting.value = false
}

defineExpose({ setResult })
</script>

<template>
  <Teleport to="body">
    <div v-if="visible" class="login-overlay" @click.self="onClose">
      <div class="login-dialog">
        <div class="login-dialog__header">
          <h2 class="login-dialog__title">
            数据源连接{{ datasourceName ? ` — ${datasourceName}` : "" }}
          </h2>
          <button type="button" class="login-dialog__close" @click="onClose">&times;</button>
        </div>

        <div class="login-dialog__body">
          <div class="login-section">
            <label class="login-field">
              <span class="login-field__name">JDBC URL</span>
              <input v-model="form.jdbcUrl" type="text" class="login-field__input" placeholder="jdbc:oracle:thin:@//host:1521/db" />
            </label>
            <label class="login-field">
              <span class="login-field__name">用户名</span>
              <input v-model="form.username" type="text" class="login-field__input" placeholder="请输入用户名" />
            </label>
            <label class="login-field">
              <span class="login-field__name">密码</span>
              <div class="login-field__input-wrap">
                <input
                  v-model="form.password"
                  :type="showPassword ? 'text' : 'password'"
                  class="login-field__input"
                  placeholder="请输入密码"
                />
                <button
                  type="button"
                  class="login-password-toggle"
                  :title="showPassword ? '隐藏密码' : '显示密码'"
                  @click="showPassword = !showPassword"
                >
                  <svg v-if="showPassword" width="16" height="16" viewBox="0 0 16 16" fill="currentColor">
                    <path d="M8 3C4.5 3 1.7 5.5 0.5 8c1.2 2.5 4 5 7.5 5s6.3-2.5 7.5-5c-1.2-2.5-4-5-7.5-5zm0 8a3 3 0 1 1 0-6 3 3 0 0 1 0 6zm0-4.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z" />
                  </svg>
                  <svg v-else width="16" height="16" viewBox="0 0 16 16" fill="currentColor">
                    <path d="M1.2 1.2l13.6 13.6M4 4.3C2.7 5.4 1.7 6.7 1.1 8c1.2 2.5 4 5 7.5 5 1.2 0 2.3-.2 3.3-.7l-1.4-1.4A3 3 0 0 1 5 7.6L3.6 6.2C2.8 7 2.2 7.9 1.8 8.5M8 5a3 3 0 0 1 2.8 2l1.4 1.4c.7-.8 1.2-1.7 1.6-2.4C12.8 4.5 10 2 7.5 2 6.3 2 5.3 2.2 4.3 2.7M8 11a3 3 0 0 1-2.8-2L4 7.8" stroke="currentColor" stroke-width="1.2" fill="none" stroke-linecap="round" />
                  </svg>
                </button>
              </div>
            </label>
            <label class="login-field">
              <span class="login-field__name">驱动类名</span>
              <input v-model="form.driverClassName" type="text" class="login-field__input" placeholder="oracle.jdbc.OracleDriver" />
            </label>
            <label class="login-field">
              <span class="login-field__name">连接超时(ms)</span>
              <input v-model="form.connectionTimeoutMs" type="text" class="login-field__input" />
            </label>
          </div>
        </div>

        <div v-if="connectResult" class="login-dialog__result" :class="{ ok: connectResult.ok, fail: !connectResult.ok }">
          <template v-if="connectResult.ok">
            <span class="login-result__success">连接成功</span>
            <span v-if="connectResult.username" class="login-result__detail">用户: {{ connectResult.username }}</span>
          </template>
          <template v-else>
            {{ connectResult.message ?? "连接失败" }}
          </template>
        </div>

        <div class="login-dialog__actions">
          <button type="button" class="login-dialog-btn login-dialog-btn--cancel" @click="onClose">
            取消
          </button>
          <button
            type="button"
            class="login-dialog-btn login-dialog-btn--primary"
            :disabled="submitting || !form.jdbcUrl || !form.username || !form.password"
            @click="onConnect"
          >
            {{ submitting ? "连接中..." : "连接" }}
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
