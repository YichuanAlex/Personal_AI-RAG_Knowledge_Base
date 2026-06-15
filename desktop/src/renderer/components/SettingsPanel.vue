<template>
  <div class="settings-page">
    <div class="settings-page__header">
      <span class="settings-page__title">设置</span>
      <button class="settings-page__close" @click="closeSettings">×</button>
    </div>

    <div class="settings-page__body">
      <!-- 后端模式 -->
      <div class="settings-page__section">
        <label class="settings-page__label">后端模式</label>
        <div class="settings-page__radio-group">
          <button
            class="settings-page__radio-btn"
            :class="{ 'settings-page__radio-btn--active': currentMode === 'local' }"
            :disabled="switching"
            @click="switchMode('local')"
          >
            本地
          </button>
          <button
            class="settings-page__radio-btn"
            :class="{ 'settings-page__radio-btn--active': currentMode === 'remote' }"
            :disabled="switching"
            @click="switchMode('remote')"
          >
            远程
          </button>
        </div>
      </div>

      <!-- 远程后端地址 -->
      <div v-if="currentMode === 'remote'" class="settings-page__section">
        <label class="settings-page__label">远程后端地址</label>
        <input
          class="settings-page__input"
          type="text"
          v-model="remoteUrl"
          placeholder="http://remote-host:port"
          @change="saveRemoteUrl"
        />
      </div>

      <!-- 当前状态 -->
      <div class="settings-page__section">
        <label class="settings-page__label">当前状态</label>
        <div class="settings-page__status">
          <span
            class="settings-page__status-dot"
            :class="backendHealthy ? 'settings-page__status-dot--healthy' : 'settings-page__status-dot--offline'"
          ></span>
          <span class="settings-page__status-text">{{ statusText }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted } from 'vue';

// ── Reactive state ──────────────────────────────────────────────────────

const currentMode = ref<'local' | 'remote'>('local');
const remoteUrl = ref('');
const backendHealthy = ref(false);
const backendState = ref<'stopped' | 'starting' | 'running' | 'error'>('stopped');
const switching = ref(false);

// ── Computed ────────────────────────────────────────────────────────────

const statusText = computed(() => {
  if (backendHealthy.value) return '运行中';
  switch (backendState.value) {
    case 'starting': return '启动中';
    case 'stopped': return '已停止';
    case 'error': return '错误';
    default: return '离线';
  }
});

// ── Methods ─────────────────────────────────────────────────────────────

function closeSettings() {
  window.api.send('settings:hide');
}

async function switchMode(mode: 'local' | 'remote') {
  if (mode === currentMode.value) return;
  switching.value = true;
  try {
    const newUrl = await window.api.invoke('backend:switchMode', mode);
    currentMode.value = mode;
    await fetchStatus();
  } catch (err: any) {
    alert('切换模式失败: ' + (err?.message || String(err)));
  } finally {
    switching.value = false;
  }
}

async function saveRemoteUrl() {
  const url = remoteUrl.value.trim();
  if (!url) return;
  try {
    await window.api.invoke('config:setRemoteUrl', url);
  } catch (err: any) {
    alert('保存远程地址失败: ' + (err?.message || String(err)));
  }
}

async function fetchStatus() {
  try {
    const status = await window.api.invoke('backend:getStatus');
    currentMode.value = status.mode;
    backendHealthy.value = status.healthy;
    backendState.value = status.state;
  } catch {
    backendHealthy.value = false;
  }

  try {
    const url = await window.api.invoke('config:getRemoteUrl');
    remoteUrl.value = url;
  } catch {
    // Keep current value on error
  }
}

// ── Lifecycle ───────────────────────────────────────────────────────────

let pollTimer: ReturnType<typeof setInterval> | null = null;

onMounted(() => {
  fetchStatus();
  pollTimer = setInterval(fetchStatus, 5000);
});

onUnmounted(() => {
  if (pollTimer !== null) {
    clearInterval(pollTimer);
    pollTimer = null;
  }
});
</script>

<style>
body {
  margin: 0;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
  background: #2b2b2b;
  color: #e0e0e0;
}

.settings-page {
  display: flex;
  flex-direction: column;
  height: 100vh;
}

.settings-page__header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12px 16px;
  border-bottom: 1px solid #444;
  /* Make header draggable for this frameless window */
  -webkit-app-region: drag;
}

.settings-page__close {
  background: transparent;
  border: none;
  color: #999;
  font-size: 20px;
  cursor: pointer;
  -webkit-app-region: no-drag;
}

.settings-page__body {
  padding: 16px;
  overflow-y: auto;
}

.settings-page__section { margin-bottom: 16px; }
.settings-page__label {
  display: block;
  margin-bottom: 6px;
  color: #999;
  font-size: 12px;
}

.settings-page__radio-group { display: flex; gap: 8px; }
.settings-page__radio-btn {
  flex: 1;
  padding: 8px;
  background: #444;
  border: 1px solid #666;
  color: #ccc;
  cursor: pointer;
  border-radius: 4px;
}
.settings-page__radio-btn--active {
  background: #4caf50;
  color: white;
  border-color: #4caf50;
}
.settings-page__radio-btn:disabled { opacity: 0.5; cursor: not-allowed; }

.settings-page__input {
  width: 100%;
  padding: 8px;
  background: #333;
  border: 1px solid #666;
  color: #e0e0e0;
  border-radius: 4px;
  box-sizing: border-box;
}

.settings-page__status { display: flex; align-items: center; gap: 6px; }
.settings-page__status-dot {
  width: 8px; height: 8px; border-radius: 50%; display: inline-block;
}
.settings-page__status-dot--healthy { background: #4caf50; }
.settings-page__status-dot--offline { background: #f44336; }

.settings-page__title { font-weight: 600; }
</style>
