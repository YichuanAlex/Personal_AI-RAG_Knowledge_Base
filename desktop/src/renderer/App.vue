<template>
  <div class="app-shell">
    <TitleBar />
    <div class="app-shell__content">
      <!-- Startup overlay: covers content area until backend is healthy -->
      <transition name="overlay-fade">
        <div class="startup-overlay" v-if="showOverlay" :class="overlayStateClass">
          <div class="startup-overlay__inner">
            <!-- Spinning ring for ongoing states (starting / connecting) -->
            <div class="startup-overlay__ring" v-if="isOngoing"></div>
            <!-- Error mark for error state -->
            <div class="startup-overlay__error-mark" v-else-if="backendState === 'error'"></div>
            <!-- Pause mark for stopped state -->
            <div class="startup-overlay__pause-mark" v-else></div>
            <!-- Status text -->
            <p class="startup-overlay__text">
              {{ overlayText }}
              <span class="startup-overlay__dots" v-if="isOngoing"><span>.</span><span>.</span><span>.</span></span>
            </p>
          </div>
        </div>
      </transition>
    </div>
    <StatusBar />
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted } from 'vue';
import TitleBar from './components/TitleBar.vue';
import StatusBar from './components/StatusBar.vue';
import type { BackendStatus } from '../main/ipc/channels';

// ── Backend state ──────────────────────────────────────────────────────────

const backendState = ref<string>('starting');
const backendHealthy = ref(false);

const showOverlay = computed(() => {
  // Hide overlay only when backend is running AND healthy
  return !(backendState.value === 'running' && backendHealthy.value);
});

const overlayText = computed(() => {
  switch (backendState.value) {
    case 'starting': return '正在启动服务';
    case 'error':    return '启动失败，请重试';
    case 'stopped':  return '后端已停止';
    default:         return '正在连接';
  }
});

// Ongoing states show spinner + animated dots (starting, running-not-healthy, connecting)
const isOngoing = computed(() => {
  const s = backendState.value;
  return s === 'starting' || s === 'running' || !['error', 'stopped'].includes(s);
});

// State class on overlay for text color overrides
const overlayStateClass = computed(() => {
  switch (backendState.value) {
    case 'error':   return 'startup-overlay--error';
    case 'stopped': return 'startup-overlay--stopped';
    default:        return '';
  }
});

// ── Backend status polling ──────────────────────────────────────────────────

let pollTimer: ReturnType<typeof setInterval> | null = null;

async function pollBackendStatus() {
  try {
    const status: BackendStatus = await window.api.invoke('backend:getStatus');
    backendState.value = status.state;
    backendHealthy.value = status.healthy;
  } catch {
    // Keep current state on error
  }
}

// ── Push event subscription ──────────────────────────────────────────────────

const unsubscribers: (() => void)[] = [];

function subscribePushEvents() {
  unsubscribers.push(
    window.api.on('backend:status', (payload: BackendStatus) => {
      backendState.value = payload.state;
      backendHealthy.value = payload.healthy;
    }),
  );
}

// ── Lifecycle ────────────────────────────────────────────────────────────────

onMounted(() => {
  pollBackendStatus();
  subscribePushEvents();

  pollTimer = setInterval(pollBackendStatus, 3000);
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
  background: #1e1e1e;
  color: #e0e0e0;
}

.app-shell {
  display: flex;
  flex-direction: column;
  height: 100vh;
}

.app-shell__content {
  flex: 1;
  overflow: hidden;
  position: relative;
  background: #1e1e1e;
}

/* ── Startup overlay ──────────────────────────────────────────────────────── */

.startup-overlay {
  position: absolute;
  inset: 0;
  z-index: 999;
  background: #1e1e1e;
  display: flex;
  align-items: center;
  justify-content: center;
}

.startup-overlay__inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 24px;
}

/* ── Spinning ring ────────────────────────────────────────────────────────── */

.startup-overlay__ring {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 3px solid rgba(255, 255, 255, 0.06);
  border-top-color: #ff9800;
  animation: overlay-spin 1.2s linear infinite;
}

@keyframes overlay-spin {
  to { transform: rotate(360deg); }
}

/* ── Error mark (circle with cross) ───────────────────────────────────────── */

.startup-overlay__error-mark {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 2px solid rgba(244, 67, 54, 0.6);
  position: relative;
}

.startup-overlay__error-mark::before,
.startup-overlay__error-mark::after {
  content: '';
  position: absolute;
  top: 50%;
  left: 50%;
  width: 18px;
  height: 2px;
  background: #f44336;
  border-radius: 1px;
}

.startup-overlay__error-mark::before {
  transform: translate(-50%, -50%) rotate(45deg);
}

.startup-overlay__error-mark::after {
  transform: translate(-50%, -50%) rotate(-45deg);
}

/* ── Pause mark (circle with bars) ────────────────────────────────────────── */

.startup-overlay__pause-mark {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 2px solid rgba(255, 255, 255, 0.12);
  position: relative;
}

.startup-overlay__pause-mark::before,
.startup-overlay__pause-mark::after {
  content: '';
  position: absolute;
  top: 50%;
  width: 4px;
  height: 14px;
  background: rgba(255, 255, 255, 0.3);
  border-radius: 1px;
}

.startup-overlay__pause-mark::before {
  left: calc(50% - 7px);
  transform: translateY(-50%);
}

.startup-overlay__pause-mark::after {
  left: calc(50% + 3px);
  transform: translateY(-50%);
}

/* ── Status text ───────────────────────────────────────────────────────────── */

.startup-overlay__text {
  font-size: 14px;
  color: rgba(255, 255, 255, 0.55);
  margin: 0;
  letter-spacing: 0.3px;
  line-height: 1;
}

.startup-overlay--error .startup-overlay__text {
  color: rgba(244, 67, 54, 0.7);
}

.startup-overlay--stopped .startup-overlay__text {
  color: rgba(255, 255, 255, 0.3);
}

/* ── Animated trailing dots ────────────────────────────────────────────────── */

.startup-overlay__dots span {
  animation: dot-blink 1.4s ease-in-out infinite;
  opacity: 0;
}

.startup-overlay__dots span:nth-child(1) { animation-delay: 0s; }
.startup-overlay__dots span:nth-child(2) { animation-delay: 0.2s; }
.startup-overlay__dots span:nth-child(3) { animation-delay: 0.4s; }

@keyframes dot-blink {
  0%, 100% { opacity: 0; }
  30%, 70%  { opacity: 1; }
}

/* ── Overlay fade transition ───────────────────────────────────────────────── */

.overlay-fade-leave-active {
  transition: opacity 0.5s ease;
}

.overlay-fade-leave-to {
  opacity: 0;
}

/* ── Reduced motion ────────────────────────────────────────────────────────── */

@media (prefers-reduced-motion: reduce) {
  .startup-overlay__ring {
    animation: none;
    /* Show partial ring as static indicator instead of spinning */
    border-top-color: #ff9800;
    border-right-color: rgba(255, 152, 0, 0.3);
    border-bottom-color: rgba(255, 152, 0, 0.08);
  }

  .startup-overlay__dots span {
    animation: none;
    opacity: 0.4;
  }

  .overlay-fade-leave-active {
    transition: none;
  }
}
</style>
