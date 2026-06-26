<script setup lang="ts">
import type { SessionListStatusIcon } from '@/stores/sessionRuntime'

defineProps<{
  kind: SessionListStatusIcon
}>()
</script>

<template>
  <span
    class="session-status"
    :title="kind === 'busy' ? '进行中' : '已完成'"
  >
    <span v-if="kind === 'busy'" class="session-status-writing" aria-hidden="true">
      <i /><i /><i />
    </span>
    <span v-else class="session-status-dot" aria-hidden="true" />
  </span>
</template>

<style scoped>
.session-status {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  width: 16px;
  height: 16px;
}

.session-status-writing {
  display: inline-flex;
  flex-direction: column;
  justify-content: center;
  gap: 2px;
  width: 14px;
  height: 12px;
}

.session-status-writing i {
  display: block;
  height: 2px;
  border-radius: 1px;
  background: var(--lx-accent-strong, #2d6a4f);
  animation: status-write 1.1s ease-in-out infinite;
}

.session-status-writing i:nth-child(1) {
  width: 11px;
  animation-delay: 0s;
}

.session-status-writing i:nth-child(2) {
  width: 8px;
  animation-delay: 0.18s;
}

.session-status-writing i:nth-child(3) {
  width: 10px;
  animation-delay: 0.36s;
}

@keyframes status-write {
  0%,
  100% {
    opacity: 0.28;
    transform: scaleX(0.55);
    transform-origin: left center;
  }
  45% {
    opacity: 1;
    transform: scaleX(1);
  }
}

.session-status-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #34c759;
  box-shadow: 0 0 0 1px rgba(52, 199, 89, 0.25);
}
</style>
