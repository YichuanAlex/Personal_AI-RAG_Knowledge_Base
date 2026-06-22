<script setup lang="ts">
import { ref } from 'vue'
import { Zap, Bot, FolderOpen, Eye, EyeOff, Check } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import { C } from '@/theme/colors'

const authStore = useAuthStore()

const username = ref('')
const password = ref('')
const showPass = ref(false)
const remember = ref(false)
const loading = ref(false)
const focused = ref<'user' | 'pass' | null>(null)
const visible = ref(false)

// Trigger entrance animation after mount
setTimeout(() => { visible.value = true }, 50)

function handleSubmit(e: Event) {
  e.preventDefault()
  loading.value = true
  setTimeout(() => {
    loading.value = false
    authStore.login(username.value)
  }, 900)
}

function inputStyle(field: 'user' | 'pass') {
  return {
    background: C.panelAlt,
    border: `1px solid ${focused.value === field ? C.accent : C.border}`,
    color: C.text,
    fontFamily: "'Noto Sans SC',sans-serif",
  }
}

const brandFeatures = [
  { icon: Bot, title: '多智能体协同' },
  { icon: Zap, title: '丰富的技能生态' },
  { icon: FolderOpen, title: '自动化工作流' },
]
</script>

<template>
  <div class="login-root">
    <Transition name="login-card">
      <div v-if="visible" class="login-card">
        <!-- Brand panel (left) -->
        <div class="brand-panel">
          <div class="brand-header">
            <div class="brand-icon-box">
              <Zap :size="15" />
            </div>
            <div class="brand-title-group">
              <p class="brand-app-name">灵犀智能体平台</p>
              <p class="brand-app-english">LingXi Client</p>
            </div>
          </div>
          <div class="brand-body">
            <h2 class="brand-heading">构建你的专属智能工作空间</h2>
            <div class="brand-features">
              <div v-for="(feat, i) in brandFeatures" :key="i" class="brand-feature-row">
                <div class="brand-feature-icon-box">
                  <component :is="feat.icon" :size="11" />
                </div>
                <span class="brand-feature-label">{{ feat.title }}</span>
              </div>
            </div>
          </div>
        </div>

        <!-- Form area (right) -->
        <div class="form-area">
          <div class="form-heading-block">
            <h1 class="form-heading">欢迎登录</h1>
            <p class="form-subheading">连接专属智能体，开启高效工作流</p>
          </div>

          <form class="login-form" @submit="handleSubmit">
            <!-- Username -->
            <div class="field-group">
              <label class="field-label">用户名 / 手机号</label>
              <input
                v-model="username"
                type="text"
                class="field-input"
                placeholder="请输入用户名或手机号"
                :style="inputStyle('user')"
                @focus="focused = 'user'"
                @blur="focused = null"
              />
            </div>

            <!-- Password -->
            <div class="field-group">
              <div class="password-label-row">
                <label class="field-label">密码</label>
                <button type="button" class="forgot-link">忘记密码？</button>
              </div>
              <div class="password-input-wrapper">
                <input
                  v-model="password"
                  :type="showPass ? 'text' : 'password'"
                  class="field-input field-input-password"
                  placeholder="请输入密码"
                  :style="inputStyle('pass')"
                  @focus="focused = 'pass'"
                  @blur="focused = null"
                />
                <button type="button" class="toggle-pass-btn" @click="showPass = !showPass">
                  <Eye v-if="showPass" :size="14" />
                  <EyeOff v-else :size="14" />
                </button>
              </div>
            </div>

            <!-- Remember me -->
            <label class="remember-row">
              <button
                type="button"
                class="remember-checkbox"
                :style="{
                  background: remember ? C.accent : 'transparent',
                  borderColor: remember ? C.accent : C.borderStrong,
                }"
                @click="remember = !remember"
              >
                <Check v-if="remember" :size="10" color="#fff" :stroke-width="3" />
              </button>
              <span class="remember-label">记住我的登录状态</span>
            </label>

            <!-- Submit -->
            <button
              type="submit"
              class="submit-btn"
              :disabled="loading"
              :style="{ opacity: loading ? 0.7 : 1 }"
            >
              {{ loading ? '登录中…' : '登录' }}
            </button>
          </form>

          <!-- Footer -->
          <div class="login-footer">
            <span>服务正常</span>
            <span>v2.5.0</span>
          </div>
        </div>
      </div>
    </Transition>
  </div>
</template>

<style scoped>
.login-root {
  display: flex;
  min-height: 100vh;
  width: 100%;
  align-items: center;
  justify-content: center;
  background: radial-gradient(circle at top left, #F6F8F2 0%, #E8ECE5 58%, #D7DDD4 100%);
}

.login-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  width: 640px;
  border-radius: 20px;
  border: 1px solid v-bind('C.border');
  background: v-bind('C.panel');
  box-shadow: v-bind('C.shadow');
}

/* ── Brand panel ── */
.brand-panel {
  position: relative;
  display: flex;
  flex-shrink: 0;
  width: 272px;
  flex-direction: column;
  overflow: hidden;
  padding: 28px;
  background: v-bind('C.panelAlt');
  border-right: 1px solid v-bind('C.border');
}

.brand-header {
  position: relative;
  z-index: 10;
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-icon-box {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: v-bind('C.accent');
  color: #fff;
}

.brand-title-group {
  display: flex;
  flex-direction: column;
}

.brand-app-name {
  font-size: 12px;
  font-weight: 600;
  line-height: 1.35;
  color: v-bind('C.text');
  font-family: 'Plus Jakarta Sans', 'Noto Sans SC', sans-serif;
}

.brand-app-english {
  font-size: 9px;
  text-transform: uppercase;
  letter-spacing: 0.1em;
  color: v-bind('C.textMute');
  font-family: 'JetBrains Mono', monospace;
}

.brand-body {
  position: relative;
  z-index: 10;
  display: flex;
  flex-direction: column;
  flex: 1;
  justify-content: center;
  gap: 20px;
  padding-top: 16px;
  padding-bottom: 16px;
}

.brand-heading {
  font-size: 20px;
  font-weight: 600;
  line-height: 1.3;
  color: v-bind('C.text');
  font-family: 'Plus Jakarta Sans', 'Noto Sans SC', sans-serif;
  margin-bottom: 10px;
}

.brand-features {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.brand-feature-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-feature-icon-box {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 6px;
  background: v-bind('C.accentSoft');
  color: v-bind('C.accentStrong');
}

.brand-feature-label {
  font-size: 12px;
  font-weight: 500;
  color: v-bind('C.textDim');
}

/* ── Form area ── */
.form-area {
  position: relative;
  display: flex;
  flex: 1;
  flex-direction: column;
  overflow: hidden;
  padding: 32px;
  min-height: 440px;
}

.form-heading-block {
  margin-bottom: 24px;
}

.form-heading {
  font-size: 20px;
  font-weight: 600;
  color: v-bind('C.text');
  font-family: 'Plus Jakarta Sans', 'Noto Sans SC', sans-serif;
  margin-bottom: 4px;
}

.form-subheading {
  font-size: 12px;
  color: v-bind('C.textMute');
}

.login-form {
  display: flex;
  width: 100%;
  flex-direction: column;
  gap: 14px;
}

.field-group {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field-label {
  font-size: 11px;
  color: v-bind('C.textMute');
  font-family: 'JetBrains Mono', monospace;
  letter-spacing: 0.07em;
}

.password-label-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.forgot-link {
  font-size: 12px;
  color: v-bind('C.textMute');
  background: none;
  border: none;
  cursor: pointer;
  transition: opacity 0.2s;
}
.forgot-link:hover {
  opacity: 0.8;
}

.field-input {
  width: 100%;
  border-radius: 8px;
  padding: 10px 14px;
  font-size: 14px;
  outline: none;
  transition: border-color 0.2s;
}

.password-input-wrapper {
  position: relative;
}

.field-input-password {
  padding-right: 40px;
}

.toggle-pass-btn {
  position: absolute;
  right: 12px;
  top: 50%;
  transform: translateY(-50%);
  background: none;
  border: none;
  color: v-bind('C.textMute');
  cursor: pointer;
  transition: opacity 0.2s;
  display: flex;
  align-items: center;
  justify-content: center;
}
.toggle-pass-btn:hover {
  opacity: 0.8;
}

.remember-row {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
}

.remember-checkbox {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 14px;
  height: 14px;
  border-radius: 3px;
  border: 1px solid;
  transition: all 0.2s;
  background: transparent;
  cursor: pointer;
  padding: 0;
}

.remember-label {
  font-size: 12px;
  color: v-bind('C.textMute');
}

.submit-btn {
  margin-top: 8px;
  display: flex;
  width: 100%;
  align-items: center;
  justify-content: center;
  gap: 6px;
  border-radius: 8px;
  padding: 10px 0;
  font-size: 14px;
  font-weight: 600;
  background: v-bind('C.text');
  color: #fff;
  border: none;
  cursor: pointer;
  transition: opacity 0.2s;
  font-family: 'Plus Jakarta Sans', 'Noto Sans SC', sans-serif;
}
.submit-btn:hover:not(:disabled) {
  opacity: 0.9;
}
.submit-btn:disabled {
  cursor: not-allowed;
}

.login-footer {
  margin-top: auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-top: 1px solid v-bind('C.border');
  padding-top: 16px;
  padding-bottom: 16px;
  font-size: 10px;
  color: v-bind('C.textFaint');
  font-family: 'JetBrains Mono', monospace;
}

/* ── Entrance animation ── */
.login-card-enter-from {
  opacity: 0;
  transform: scale(0.96) translateY(14px);
}
.login-card-enter-active {
  transition: opacity 0.45s cubic-bezier(0.16, 1, 0.3, 1),
              transform 0.45s cubic-bezier(0.16, 1, 0.3, 1);
}
.login-card-enter-to {
  opacity: 1;
  transform: scale(1) translateY(0);
}
</style>
