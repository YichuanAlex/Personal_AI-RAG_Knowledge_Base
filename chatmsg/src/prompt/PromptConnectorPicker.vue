<script setup lang="ts">
defineProps<{
  label: string
  placeholderHint: string
}>()
</script>

<template>
  <div class="prompt-connector-picker">
    <button
      type="button"
      class="session-meta-btn session-meta-btn--dropdown session-meta-btn--connector"
      disabled
      :title="placeholderHint"
    >
      <span class="session-connector-label">{{ label }}</span>
      <span class="session-meta-arrow">▼</span>
    </button>
  </div>
</template>

<style scoped>
.prompt-connector-picker {
  flex-shrink: 0;
}

.session-meta-btn--connector {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 160px;
  opacity: 0.55;
  cursor: default;
}

.session-connector-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.session-meta-btn {
  border: 0;
  background: transparent;
  color: var(--text-weak);
  font-size: 14px;
  font-weight: 500;
  line-height: 1;
  padding: 4px 8px;
  border-radius: 6px;
}

.session-meta-arrow {
  font-size: 10px;
  color: var(--text-weaker);
  margin-left: 2px;
}
</style>
