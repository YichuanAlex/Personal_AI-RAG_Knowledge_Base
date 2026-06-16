<template>
  <div class="statusbar">
    <!-- Left: backend status -->
    <div class="statusbar__left">
      <span
        class="statusbar__dot"
        :class="dotClass"
      ></span>
      <span class="statusbar__text">{{ statusLabel }}</span>
    </div>

    <!-- Center: update hint (conditional) -->
    <div class="statusbar__center" v-if="updateAvailable">
      <span class="statusbar__update-hint">&#x1F504; 新版本 v{{ updateVersion }} 可用</span>

      <button
        v-if="!downloading && !downloaded"
        class="statusbar__btn statusbar__btn--download"
        @click="downloadUpdate"
      >
        下载
      </button>

      <span v-if="downloading" class="statusbar__progress">
        {{ downloadPercent }}%
      </span>

      <button
        v-if="downloaded"
        class="statusbar__btn statusbar__btn--install"
        @click="installUpdate"
      >
        安装
      </button>
    </div>

    <!-- Right: version -->
    <div class="statusbar__right">
      <span>v{{ appVersion }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted } from 'vue';
import type { BackendStatus } from '../../main/ipc/channels';

// ── Reactive state ──────────────────────────────────────────────────────────

const backendHealthy = ref(false);
const backendState = ref<string>('starting');
const backendMode = ref<'local' | 'remote'>('local');
const updateAvailable = ref(false);
const updateVersion = ref('');
const downloading = ref(false);
const downloadPercent = ref(0);
const downloaded = ref(false);
const appVersion = ref('0.1.0');

// ── Computed labels ─────────────────────────────────────────────────────────

const statusLabel = computed(() => {
  if (backendState.value === 'starting') return '启动中';
  if (backendState.value === 'error') return '异常';
  if (backendState.value === 'stopped') return '已停止';
  if (!backendHealthy.value) return '后端离线';
  return backendMode.value === 'local' ? '本地后端' : '远程后端';
});

const dotClass = computed(() => {
  if (backendState.value === 'starting') return 'statusbar__dot--starting';
  if (backendState.value === 'error') return 'statusbar__dot--offline';
  if (backendState.value === 'stopped') return 'statusbar__dot--offline';
  if (!backendHealthy.value) return 'statusbar__dot--offline';
  return 'statusbar__dot--healthy';
});

// ── Backend status polling ──────────────────────────────────────────────────

let pollTimer: ReturnType<typeof setInterval> | null = null;

async function pollBackendStatus() {
  try {
    const status: BackendStatus = await window.api.invoke('backend:getStatus');
    backendHealthy.value = status.healthy;
    backendMode.value = status.mode;
    backendState.value = status.state;
  } catch {
    backendHealthy.value = false;
  }
}

// ── Update methods ──────────────────────────────────────────────────────────

function downloadUpdate() {
  downloading.value = true;
  downloadPercent.value = 0;
  window.api.invoke('update:download');
}

function installUpdate() {
  window.api.invoke('update:install');
}

// ── Push event subscriptions ────────────────────────────────────────────────

const unsubscribers: (() => void)[] = [];

function subscribePushEvents() {
  unsubscribers.push(
    window.api.on('update:available', (payload) => {
      updateAvailable.value = true;
      updateVersion.value = payload.version;
    }),
  );

  unsubscribers.push(
    window.api.on('update:progress', (payload) => {
      downloading.value = true;
      downloadPercent.value = Math.round(payload.percent);
    }),
  );

  unsubscribers.push(
    window.api.on('update:downloaded', () => {
      downloading.value = false;
      downloaded.value = true;
    }),
  );

  unsubscribers.push(
    window.api.on('update:error', () => {
      downloading.value = false;
    }),
  );

  unsubscribers.push(
    window.api.on('backend:status', (payload) => {
      backendHealthy.value = payload.healthy;
      backendMode.value = payload.mode;
      backendState.value = payload.state;
    }),
  );
}

// ── Lifecycle ────────────────────────────────────────────────────────────────

onMounted(() => {
  pollBackendStatus();
  subscribePushEvents();

  pollTimer = setInterval(() => {
    pollBackendStatus();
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
