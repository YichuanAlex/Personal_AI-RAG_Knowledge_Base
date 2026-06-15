<template>
  <div v-if="visible" class="settings-panel">
    <div class="settings-panel__header">
      <span class="settings-panel__title">设置</span>
      <button class="settings-panel__close" @click="$emit('close')">×</button>
    </div>

    <div class="settings-panel__body">
      <!-- 后端模式 -->
      <div class="settings-panel__section">
        <label class="settings-panel__label">后端模式</label>
        <div class="settings-panel__radio-group">
          <button
            class="settings-panel__radio-btn"
            :class="{ 'settings-panel__radio-btn--active': currentMode === 'local' }"
            :disabled="switching"
            @click="switchMode('local')"
          >
            本地
          </button>
          <button
            class="settings-panel__radio-btn"
            :class="{ 'settings-panel__radio-btn--active': currentMode === 'remote' }"
            :disabled="switching"
            @click="switchMode('remote')"
          >
            远程
          </button>
        </div>
      </div>

      <!-- 远程后端地址 -->
      <div v-if="currentMode === 'remote'" class="settings-panel__section">
        <label class="settings-panel__label">远程后端地址</label>
        <input
          class="settings-panel__input"
          type="text"
          v-model="remoteUrl"
          placeholder="http://remote-host:port"
          @change="saveRemoteUrl"
        />
      </div>

      <!-- 当前状态 -->
      <div class="settings-panel__section">
        <label class="settings-panel__label">当前状态</label>
        <div class="settings-panel__status">
          <span
            class="settings-panel__status-dot"
            :class="backendHealthy ? 'settings-panel__status-dot--healthy' : 'settings-panel__status-dot--offline'"
          ></span>
          <span class="settings-panel__status-text">{{ statusText }}</span>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted, watch } from 'vue';

// ── Props & Events ──────────────────────────────────────────────────────

const props = defineProps<{ visible: boolean }>();
const emit = defineEmits<{ close: [] }>();

// ── When settings opens/closes, toggle BrowserView visibility ──────────
// BrowserView renders on top of the shell UI, so we must hide it
// for overlay panels to be visible.

watch(() => props.visible, (newVal) => {
  if (newVal) {
    window.api.send('settings:show');
  } else {
    window.api.send('settings:hide');
  }
  if (newVal) fetchStatus();
});// ── Reactive state ──────────────────────────────────────────────────────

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

async function switchMode(mode: 'local' | 'remote') {
  if (mode === currentMode.value) return;
  switching.value = true;
  try {
    const newUrl = await window.api.invoke('backend:switchMode', mode);
    currentMode.value = mode;
    // Refresh status after mode switch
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
