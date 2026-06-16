<template>
  <div class="titlebar" :class="{ 'titlebar--mac': isMac }">
    <div
      class="titlebar__drag"
      @dblclick="toggleMaximize"
    >
      <span class="titlebar__title">AgentRT</span>
      <span
        class="titlebar__badge"
        :class="badgeClass"
      >
        <span class="titlebar__badge-dot"></span>
        {{ badgeLabel }}
      </span>
    </div>

    <!-- Action buttons: refresh, devtools, settings -->
    <div class="titlebar__actions">
      <button class="titlebar__icon-btn" @click="reloadChatmsg" title="刷新页面">
        <!-- Refresh icon: circle with arrow -->
        <svg viewBox="0 0 16 16" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.5">
          <path d="M13.5 8a5.5 5.5 0 1 1-1.6-4"/>
          <polyline points="13 2.5 13.5 8 8.5 7.5" stroke-linejoin="round"/>
        </svg>
      </button>
      <button class="titlebar__icon-btn" @click="toggleDevTools" title="开发者工具">
        <!-- DevTools icon: terminal/console -->
        <svg viewBox="0 0 16 16" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.5">
          <polyline points="2 4 6 8 2 12"/>
          <line x1="8" y1="12" x2="14" y2="12"/>
        </svg>
      </button>
      <button class="titlebar__icon-btn" @click="openSettings" title="设置">
        <!-- Settings icon: gear -->
        <svg viewBox="0 0 16 16" width="16" height="16" fill="none" stroke="currentColor" stroke-width="1.4">
          <circle cx="8" cy="8" r="2"/>
          <path d="M8 1.5v2M8 12.5v2M1.5 8h2M12.5 8h2M3.05 3.05l1.4 1.4M11.55 11.55l1.4 1.4M3.05 12.95l1.4-1.4M11.55 4.45l1.4-1.4"/>
        </svg>
      </button>
    </div>

    <!-- Window control buttons: only shown on Windows/Linux -->
    <div v-if="!isMac" class="titlebar__controls">
      <button class="titlebar__btn" @click="minimize" title="Minimize">&#x2500;</button>
      <button class="titlebar__btn" @click="toggleMaximize" title="Maximize">
        {{ isMaximized ? '&#x21BA;' : '&#x25A1;' }}
      </button>
      <button class="titlebar__btn titlebar__btn--close" @click="close" title="Close">&#x2715;</button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted } from 'vue';
import type { BackendStatus } from '../../main/ipc/channels';

// ── Platform detection ─────────────────────────────────────────────────

const isMac = navigator.platform.toUpperCase().includes('MAC');

// ── Reactive state ─────────────────────────────────────────────────────

const isMaximized = ref(false);
const backendHealthy = ref(false);
const backendState = ref<string>('starting');
const backendMode = ref<'local' | 'remote'>('local');

// ── Badge label ────────────────────────────────────────────────────────

const badgeLabel = computed(() => {
  if (backendState.value === 'starting') return '启动中';
  if (backendState.value === 'error') return '异常';
  if (backendState.value === 'stopped') return '离线';
  if (!backendHealthy.value) return '离线';
  return backendMode.value === 'local' ? '本地' : '远程';
});

const badgeClass = computed(() => {
  if (backendState.value === 'starting') return 'titlebar__badge--starting';
  if (backendState.value === 'error') return 'titlebar__badge--offline';
  if (backendState.value === 'stopped') return 'titlebar__badge--offline';
  if (!backendHealthy.value) return 'titlebar__badge--offline';
  return 'titlebar__badge--healthy';
});

// ── Window control methods ─────────────────────────────────────────────

function minimize() {
  window.api.invoke('window:minimize');
}

async function toggleMaximize() {
  const maximized = await window.api.invoke('window:isMaximized');
  if (maximized) {
    window.api.invoke('window:unmaximize');
  } else {
    window.api.invoke('window:maximize');
  }
}

function close() {
  window.api.invoke('window:close');
}

function openSettings() {
  window.api.send('settings:show');
}

function reloadChatmsg() {
  window.api.invoke('window:reloadChatmsg');
}

function toggleDevTools() {
  window.api.invoke('window:toggleDevTools');
}

// ── Backend status polling ─────────────────────────────────────────────

let pollTimer: ReturnType<typeof setInterval> | null = null;

async function pollBackendStatus() {
  try {
    const status: BackendStatus = await window.api.invoke('backend:getStatus');
    backendHealthy.value = status.healthy;
    backendState.value = status.state;
  } catch {
    backendHealthy.value = false;
  }

  try {
    const mode = await window.api.invoke('backend:getMode');
    backendMode.value = mode;
  } catch {
    // Keep current mode on error
  }
}

async function checkMaximized() {
  try {
    isMaximized.value = await window.api.invoke('window:isMaximized');
  } catch {
    isMaximized.value = false;
  }
}

// ── Push event subscription ──────────────────────────────────────────────

const unsubscribers: (() => void)[] = [];

function subscribePushEvents() {
  unsubscribers.push(
    window.api.on('backend:status', (payload: BackendStatus) => {
      backendHealthy.value = payload.healthy;
      backendState.value = payload.state;
      backendMode.value = payload.mode;
    }),
  );
}

onMounted(() => {
  pollBackendStatus();
  checkMaximized();
  subscribePushEvents();

  pollTimer = setInterval(() => {
    pollBackendStatus();
    checkMaximized();
  }, 5000);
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
