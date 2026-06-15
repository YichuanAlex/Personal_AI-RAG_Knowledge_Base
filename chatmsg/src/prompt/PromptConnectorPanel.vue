<script setup lang="ts">
import type { ConnectorItem } from "../session/ConnectorSessionApi"
import {
  connectorKindLabel,
  connectorStatusClass,
} from "../session/ConnectorSessionApi"

const props = defineProps<{
  items: ConnectorItem[]
  listEmptyText: string
  toggling?: boolean
}>()

const emit = defineEmits<{
  toggle: [item: ConnectorItem, enabled: boolean]
}>()

function badgeStyle(name: string): Record<string, string> {
  let hash = 0
  for (let i = 0; i < name.length; i++) {
    hash = (hash * 31 + name.charCodeAt(i)) >>> 0
  }
  const hue = hash % 360
  return {
    background: `hsl(${hue} 62% 90%)`,
    color: `hsl(${hue} 42% 34%)`,
  }
}

function initial(name: string): string {
  const trimmed = name.trim()
  if (!trimmed) return "?"
  return trimmed.charAt(0).toUpperCase()
}

function onToggle(item: ConnectorItem, e: Event) {
  const input = e.target as HTMLInputElement
  emit("toggle", item, input.checked)
}
</script>

<template>
  <div class="prompt-connector-panel" @click.stop>
    <div class="prompt-connector-panel__list" role="listbox">
      <div
        v-for="item in items"
        :key="`${item.kind}:${item.id}`"
        class="prompt-connector-panel__row"
        role="option"
      >
        <span class="prompt-connector-panel__badge" :style="badgeStyle(item.name)" aria-hidden="true">
          {{ initial(item.name) }}
        </span>
        <span class="prompt-connector-panel__row-body">
          <span class="prompt-connector-panel__row-title">
            <span class="prompt-connector-panel__row-name">{{ item.name }}</span>
            <span
              class="session-connector-dot"
              :class="connectorStatusClass(item.status)"
              aria-hidden="true"
            />
            <span class="prompt-connector-panel__kind">{{ connectorKindLabel(item.kind) }}</span>
            <span v-if="item.description" class="prompt-connector-panel__meta">{{ item.description }}</span>
          </span>
        </span>
        <label class="prompt-connector-panel__switch" :title="item.name">
          <input
            type="checkbox"
            class="prompt-connector-panel__switch-input"
            :checked="item.sessionEnabled"
            :disabled="toggling"
            @change="onToggle(item, $event)"
          />
          <span class="prompt-connector-panel__switch-track" aria-hidden="true" />
        </label>
      </div>
      <div v-if="!items.length" class="prompt-connector-panel__empty">
        {{ listEmptyText }}
      </div>
    </div>
  </div>
</template>

<style scoped>
.prompt-connector-panel {
  display: flex;
  flex-direction: column;
  min-width: 300px;
  max-width: 380px;
  max-height: min(420px, 52vh);
  overflow: hidden;
  background: var(--surface-raised-stronger, #fff);
  border: 1px solid var(--border-weak-base, #e5e5e5);
  border-radius: 12px;
  box-shadow: 0 8px 28px rgba(0, 0, 0, 0.12);
}

.prompt-connector-panel__list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 4px;
}

.prompt-connector-panel__row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 8px 10px;
  border-radius: 8px;
}

.prompt-connector-panel__badge {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
}

.prompt-connector-panel__row-body {
  min-width: 0;
  flex: 1;
}

.prompt-connector-panel__row-title {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.prompt-connector-panel__row-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-base);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.prompt-connector-panel__kind {
  flex-shrink: 0;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: var(--text-weaker);
  padding: 1px 5px;
  border-radius: 4px;
  background: color-mix(in srgb, var(--text-weaker, #999) 12%, transparent);
}

.prompt-connector-panel__meta {
  flex-shrink: 1;
  min-width: 0;
  font-size: 12px;
  line-height: 1.35;
  color: var(--text-weaker);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.prompt-connector-panel__empty {
  padding: 16px 12px;
  font-size: 13px;
  color: var(--text-weaker);
  text-align: center;
}

.session-connector-dot {
  width: 8px;
  height: 8px;
  border-radius: 999px;
  flex-shrink: 0;
  background: var(--text-weaker, #999);
}

.session-connector-dot--available {
  background: #22c55e;
}

.session-connector-dot--unavailable {
  background: #ef4444;
}

.session-connector-dot--pending {
  background: #f59e0b;
}

.session-connector-dot--unknown {
  background: #a3a3a3;
}

.prompt-connector-panel__switch {
  position: relative;
  flex-shrink: 0;
  width: 36px;
  height: 20px;
  cursor: pointer;
}

.prompt-connector-panel__switch-input {
  position: absolute;
  opacity: 0;
  width: 0;
  height: 0;
}

.prompt-connector-panel__switch-track {
  display: block;
  width: 100%;
  height: 100%;
  border-radius: 999px;
  background: #d4d4d8;
  transition: background 0.18s ease;
}

.prompt-connector-panel__switch-track::after {
  content: "";
  position: absolute;
  top: 2px;
  left: 2px;
  width: 16px;
  height: 16px;
  border-radius: 999px;
  background: #fff;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.15);
  transition: transform 0.18s ease;
}

.prompt-connector-panel__switch-input:checked + .prompt-connector-panel__switch-track {
  background: var(--w3-color-primary, #7c3aed);
}

.prompt-connector-panel__switch-input:checked + .prompt-connector-panel__switch-track::after {
  transform: translateX(16px);
}

.prompt-connector-panel__switch-input:disabled + .prompt-connector-panel__switch-track {
  opacity: 0.55;
  cursor: wait;
}
</style>
