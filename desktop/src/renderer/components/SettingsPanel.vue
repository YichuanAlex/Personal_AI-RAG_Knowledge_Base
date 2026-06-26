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
            disabled
            title="暂未开放"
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

      <!-- 数字空间目录 -->
      <div class="settings-page__section">
        <label class="settings-page__label">数字空间目录</label>
        <div class="settings-page__dgspace-path">
          <span class="settings-page__dgspace-path-text">{{ displayDgspacePath }}</span>
        </div>
        <div class="settings-page__dgspace-actions">
          <button class="settings-page__btn" @click="selectDgspacePath">选择目录</button>
          <button
            class="settings-page__btn"
            v-if="dgspacePath !== ''"
            @click="resetDgspacePath"
          >
            恢复默认
          </button>
        </div>
        <div class="settings-page__dgspace-notice" v-if="pendingRestart">
          {{ currentMode === 'local' ? '更改路径后需重启后端生效' : '路径已保存，远程后端需单独配置' }}
        </div>
        <button
          class="settings-page__btn settings-page__btn--apply"
          v-if="pendingRestart && currentMode === 'local'"
          :disabled="restarting"
          @click="applyAndRestart"
        >
          {{ restarting ? '正在重启...' : '应用并重启' }}
        </button>
      </div>

      <!-- AgentCC 目录（智能体/分身授权列表） -->
      <div class="settings-page__section">
        <label class="settings-page__label">AgentCC 地址</label>
        <input
          class="settings-page__input"
          type="text"
          v-model="agentccUrl"
          placeholder="http://127.0.0.1:8087"
          @change="saveAgentccConfig"
        />
        <label class="settings-page__label" style="margin-top: 10px">用户 ID（X-Agentrt-User-Id）</label>
        <input
          class="settings-page__input"
          type="text"
          v-model="agentccUserId"
          placeholder="数据库 user_id"
          @change="saveAgentccConfig"
        />
        <label class="settings-page__label" style="margin-top: 10px">租户 SOID（X-Hospital-Soid）</label>
        <input
          class="settings-page__input"
          type="text"
          v-model="agentccHospitalSoid"
          placeholder="hospital_soid"
          @change="saveAgentccConfig"
        />
        <div class="settings-page__dgspace-notice" v-if="agentccConfigSaved">
          已保存，对话页已自动重载
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted } from 'vue';
import type { BackendStatus } from '../../main/ipc/channels';

// ── Reactive state ──────────────────────────────────────────────────────

const currentMode = ref<'local' | 'remote'>('local');
const remoteUrl = ref('');
const backendHealthy = ref(false);
const backendState = ref<'stopped' | 'starting' | 'running' | 'error'>('stopped');
const switching = ref(false);

const dgspacePath = ref('');
const defaultDgspacePath = ref('');
const pendingRestart = ref(false);
const restarting = ref(false);
const agentccUrl = ref('http://127.0.0.1:8087');
const agentccUserId = ref('');
const agentccHospitalSoid = ref('');
const agentccConfigSaved = ref(false);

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

const displayDgspacePath = computed(() => {
  if (dgspacePath.value === '') {
    // Simplify the default path for display (replace home dir with ~)
    const home = processHomeDir();
    const p = defaultDgspacePath.value || `${home}/Library/Application Support/agentrt-desktop/dgspace`;
    return `默认: ${simplifyPath(p)}`;
  }
  return simplifyPath(dgspacePath.value);
});

/** Replace the user's home directory prefix with ~ for display */
function simplifyPath(p: string): string {
  const home = processHomeDir();
  if (p.startsWith(home)) {
    return '~' + p.slice(home.length);
  }
  // For very long paths, truncate the middle
  if (p.length > 50) {
    return '...' + p.slice(p.length - 47);
  }
  return p;
}

/** Extract home directory from a userData-style path (macOS pattern) */
function processHomeDir(): string {
  // Try to derive from the default dgspace path
  if (defaultDgspacePath.value) {
    // Pattern: /Users/xxx/Library/Application Support/agentrt-desktop/dgspace
    const match = defaultDgspacePath.value.match(/^\/Users\/[^/]+/);
    if (match) return match[0];
  }
  return '/Users';
}

// ── Methods ─────────────────────────────────────────────────────────────

function closeSettings() {
  window.api.send('settings:hide');
}

async function switchMode(mode: 'local' | 'remote') {
  if (mode === currentMode.value) return;
  switching.value = true;
  try {
    await window.api.invoke('backend:switchMode', mode);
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

async function selectDgspacePath() {
  try {
    const selected = await window.api.invoke('config:selectDgspacePath');
    if (selected !== null) {
      await window.api.invoke('config:setDgspacePath', selected);
      dgspacePath.value = selected;
      pendingRestart.value = true;
    }
  } catch (err: any) {
    alert('选择目录失败: ' + (err?.message || String(err)));
  }
}

async function resetDgspacePath() {
  try {
    await window.api.invoke('config:setDgspacePath', '');
    dgspacePath.value = '';
    pendingRestart.value = true;
  } catch (err: any) {
    alert('重置失败: ' + (err?.message || String(err)));
  }
}

async function applyAndRestart() {
  restarting.value = true;
  try {
    await window.api.invoke('backend:restartForConfig');
  } catch (err: any) {
    alert('重启后端失败: ' + (err?.message || String(err)));
  }
  // Restart state is cleared via push event when backend becomes healthy
}

async function fetchStatus() {
  try {
    const status: BackendStatus = await window.api.invoke('backend:getStatus');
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

async function saveAgentccConfig() {
  try {
    await window.api.invoke('config:setAgentccUrl', agentccUrl.value.trim());
    await window.api.invoke('config:setAgentccUserId', agentccUserId.value.trim());
    await window.api.invoke('config:setAgentccHospitalSoid', agentccHospitalSoid.value.trim());
    agentccConfigSaved.value = true;
    try {
      await window.api.invoke('window:reloadChatmsg');
    } catch {
      // chatmsg 尚未加载时忽略
    }
    setTimeout(() => { agentccConfigSaved.value = false; }, 3000);
  } catch (err: any) {
    alert('保存 AgentCC 配置失败: ' + (err?.message || String(err)));
  }
}

async function fetchAgentccConfig() {
  try {
    agentccUrl.value = await window.api.invoke('config:getAgentccUrl');
    agentccUserId.value = await window.api.invoke('config:getAgentccUserId');
    agentccHospitalSoid.value = await window.api.invoke('config:getAgentccHospitalSoid');
  } catch {
    // Keep current values
  }
}

async function fetchDgspacePath() {
  try {
    const path = await window.api.invoke('config:getDgspacePath');
    dgspacePath.value = path;
  } catch {
    // Keep current value on error
  }

  try {
    const defaultPath = await window.api.invoke('config:getDefaultDgspacePath');
    defaultDgspacePath.value = defaultPath;
  } catch {
    // Keep current value on error
  }
}

// ── Push event subscription ──────────────────────────────────────────────

const unsubscribers: (() => void)[] = [];

function subscribePushEvents() {
  unsubscribers.push(
    window.api.on('backend:status', (payload: BackendStatus) => {
      currentMode.value = payload.mode;
      backendHealthy.value = payload.healthy;
      backendState.value = payload.state;

      // Auto-clear restart state when backend becomes healthy
      if (payload.healthy && payload.state === 'running') {
        restarting.value = false;
        pendingRestart.value = false;
      }
    }),
  );
}

// ── Lifecycle ───────────────────────────────────────────────────────────

let pollTimer: ReturnType<typeof setInterval> | null = null;

onMounted(() => {
  fetchStatus();
  fetchDgspacePath();
  fetchAgentccConfig();
  subscribePushEvents();
  pollTimer = setInterval(fetchStatus, 5000);
});

onUnmounted(() => {
  if (pollTimer !== null) {
    clearInterval(pollTimer);
    pollTimer = null;
  }
  for (const unsub of unsubscribers) {
    unsub();
  }
  unsubscribers.length = 0;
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

/* ── Dgspace directory ──────────────────────────────────────────────── */

.settings-page__dgspace-path {
  padding: 8px;
  background: #333;
  border: 1px solid #555;
  border-radius: 4px;
  margin-bottom: 8px;
}

.settings-page__dgspace-path-text {
  font-size: 11px;
  color: #aaa;
  word-break: break-all;
  line-height: 1.4;
}

.settings-page__dgspace-actions {
  display: flex;
  gap: 8px;
}

.settings-page__btn {
  padding: 6px 12px;
  background: #444;
  border: 1px solid #555;
  color: #ccc;
  cursor: pointer;
  border-radius: 4px;
  font-size: 12px;
  transition: background 0.15s;
}

.settings-page__btn:hover { background: #555; }

.settings-page__btn--apply {
  background: #ff9800;
  color: white;
  border-color: #ff9800;
  margin-top: 8px;
  width: 100%;
}

.settings-page__btn--apply:hover { background: #e68900; }

.settings-page__btn--apply:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.settings-page__dgspace-notice {
  font-size: 11px;
  color: #ff9800;
  margin-top: 8px;
}
</style>
