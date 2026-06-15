<script setup lang="ts">
import { ref, reactive, watch } from "vue"
import { readRestAuthDefaultsFromEnv, type RestAuthDefaults } from "../session/AgentrtHttp"
import type { RestAuthResult } from "../session/SessionApi"

const props = defineProps<{
  visible: boolean
  initialAuth?: RestAuthDefaults
}>()

const emit = defineEmits<{
  close: []
  login: [auth: RestAuthDefaults]
}>()

const defaults = readRestAuthDefaultsFromEnv()
const form = reactive<RestAuthDefaults>({ ...defaults })
const submitting = ref(false)
const loginResult = ref<RestAuthResult | null>(null)
const showAdvanced = ref(false)
const showPassword = ref(false)

function resetForm() {
  const seed = props.initialAuth ?? readRestAuthDefaultsFromEnv()
  Object.assign(form, seed)
  showAdvanced.value = Boolean(seed.loginUrl)
}

watch(
  () => [props.visible, props.initialAuth] as const,
  ([visible]) => {
    if (visible) {
      loginResult.value = null
      submitting.value = false
      resetForm()
    }
  },
  { immediate: true, deep: true },
)

function onLogin() {
  submitting.value = true
  loginResult.value = null
  emit("login", { ...form })
}

function onClose() {
  loginResult.value = null
  emit("close")
}

/** 外部调用，传入登录结果 */
function setResult(r: RestAuthResult) {
  loginResult.value = r
  submitting.value = false
}

defineExpose({ setResult })
</script>

<template>
  <Teleport to="body">
    <div v-if="visible" class="login-overlay" @click.self="onClose">
      <div class="login-dialog">
        <div class="login-dialog__header">
          <h2 class="login-dialog__title">登录信息</h2>
          <button type="button" class="login-dialog__close" @click="onClose">&times;</button>
        </div>

        <div class="login-dialog__body">
          <!-- 登录凭据（明文输入） -->
          <div class="login-section">
            <div class="login-section__label">登录凭据</div>
            <label class="login-field">
              <span class="login-field__name">用户名</span>
              <input v-model="form.username" type="text" class="login-field__input" placeholder="请输入用户名" />
            </label>
            <label class="login-field">
              <span class="login-field__name">密码</span>
              <div class="login-field__input-wrap">
                <input v-model="form.password" :type="showPassword ? 'text' : 'password'" class="login-field__input" placeholder="请输入密码" />
                <button type="button" class="login-password-toggle" :title="showPassword ? '隐藏密码' : '显示密码'" @click="showPassword = !showPassword">
                  <!-- 眼睛打开图标 -->
                  <svg v-if="showPassword" width="16" height="16" viewBox="0 0 16 16" fill="currentColor"><path d="M8 3C4.5 3 1.7 5.5 0.5 8c1.2 2.5 4 5 7.5 5s6.3-2.5 7.5-5c-1.2-2.5-4-5-7.5-5zm0 8a3 3 0 1 1 0-6 3 3 0 0 1 0 6zm0-4.5a1.5 1.5 0 1 0 0 3 1.5 1.5 0 0 0 0-3z"/></svg>
                  <!-- 眼睛关闭图标 -->
                  <svg v-else width="16" height="16" viewBox="0 0 16 16" fill="currentColor"><path d="M1.2 1.2l13.6 13.6M4 4.3C2.7 5.4 1.7 6.7 1.1 8c1.2 2.5 4 5 7.5 5 1.2 0 2.3-.2 3.3-.7l-1.4-1.4A3 3 0 0 1 5 7.6L3.6 6.2C2.8 7 2.2 7.9 1.8 8.5M8 5a3 3 0 0 1 2.8 2l1.4 1.4c.7-.8 1.2-1.7 1.6-2.4C12.8 4.5 10 2 7.5 2 6.3 2 5.3 2.2 4.3 2.7M8 11a3 3 0 0 1-2.8-2L4 7.8" stroke="currentColor" stroke-width="1.2" fill="none" stroke-linecap="round"/></svg>
                </button>
              </div>
            </label>
          </div>

          <!-- 高级设置（折叠） -->
          <div class="login-section login-section--advanced">
            <button type="button" class="login-advanced-toggle" @click="showAdvanced = !showAdvanced">
              {{ showAdvanced ? '隐藏高级设置' : '显示高级设置' }}
            </button>
            <div v-if="showAdvanced">
              <label class="login-field">
                <span class="login-field__name">登录地址</span>
                <input v-model="form.loginUrl" type="text" class="login-field__input" placeholder="http://172.17.1.102" />
              </label>
              <label class="login-field">
                <span class="login-field__name">超时(ms)</span>
                <input v-model="form.loginTimeoutMs" type="text" class="login-field__input" />
              </label>
              <div class="login-section__label" style="margin-top: 8px;">业务上下文</div>
              <label class="login-field">
                <span class="login-field__name">机构 ID</span>
                <input v-model="form.currentOrgId" type="text" class="login-field__input" />
              </label>
              <label class="login-field">
                <span class="login-field__name">机构名称</span>
                <input v-model="form.orgName" type="text" class="login-field__input" />
              </label>
              <label class="login-field">
                <span class="login-field__name">院区 SOID</span>
                <input v-model="form.hospitalSoid" type="text" class="login-field__input" />
              </label>
              <label class="login-field">
                <span class="login-field__name">院区 ID</span>
                <input v-model="form.hospitalAreaId" type="text" class="login-field__input" />
              </label>
            </div>
          </div>
        </div>

        <!-- 结果提示 -->
        <div v-if="loginResult" class="login-dialog__result" :class="{ ok: loginResult.ok, fail: !loginResult.ok }">
          <template v-if="loginResult.ok">
            <span class="login-result__success">登录成功</span>
            <span v-if="loginResult.userCode" class="login-result__detail">用户: {{ loginResult.userCode }}</span>
          </template>
          <template v-else>
            {{ loginResult.message ?? '登录失败' }}
          </template>
        </div>

        <div class="login-dialog__actions">
          <button type="button" class="login-dialog-btn login-dialog-btn--cancel" @click="onClose">
            取消
          </button>
          <button
            type="button"
            class="login-dialog-btn login-dialog-btn--primary"
            :disabled="submitting || !form.username || !form.password"
            @click="onLogin"
          >
            {{ submitting ? '登录中...' : '登录' }}
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
