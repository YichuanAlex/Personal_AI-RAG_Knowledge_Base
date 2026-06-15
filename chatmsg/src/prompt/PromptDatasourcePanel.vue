<script setup lang="ts">
import type { DatasourceItem } from "../session/DbSessionApi"
import { datasourceStatusClass } from "../session/DbSessionApi"

const props = defineProps<{
  items: DatasourceItem[]
  listEmptyText: string
  toggling?: boolean
}>()

const emit = defineEmits<{
  toggle: [item: DatasourceItem, enabled: boolean]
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

function onToggle(item: DatasourceItem, e: Event) {
  const input = e.target as HTMLInputElement
  emit("toggle", item, input.checked)
}
</script>

<template>
  <div class="prompt-datasource-panel" @click.stop>
    <div class="prompt-datasource-panel__list" role="listbox">
      <div
        v-for="item in items"
        :key="item.id"
        class="prompt-datasource-panel__row"
        role="option"
      >
        <span class="prompt-datasource-panel__badge" :style="badgeStyle(item.name)" aria-hidden="true">
          {{ initial(item.name) }}
        </span>
        <span class="prompt-datasource-panel__row-body">
          <span class="prompt-datasource-panel__row-title">
            <span class="prompt-datasource-panel__row-name">{{ item.name }}</span>
            <span
              class="session-ds-dot"
              :class="datasourceStatusClass(item.status)"
              aria-hidden="true"
            />
            <span class="prompt-datasource-panel__kind">{{ item.dialect }}</span>
            <span v-if="item.description" class="prompt-datasource-panel__meta">{{ item.description }}</span>
          </span>
        </span>
        <label class="prompt-datasource-panel__switch" :title="item.name">
          <input
            type="checkbox"
            class="prompt-datasource-panel__switch-input"
            :checked="item.sessionEnabled"
            :disabled="toggling"
            @change="onToggle(item, $event)"
          />
          <span class="prompt-datasource-panel__switch-track" aria-hidden="true" />
        </label>
      </div>
      <div v-if="!items.length" class="prompt-datasource-panel__empty">
        {{ listEmptyText }}
      </div>
    </div>
  </div>
</template>

<style scoped>
.prompt-datasource-panel {
  display: flex;
  flex-direction: column;
  min-width: 300px;
  max-width: 420px;
  max-height: min(420px, 52vh);
  overflow: hidden;
  background: var(--surface-raised-stronger, #fff);
  border: 1px solid var(--border-weak-base, #e5e5e5);
  border-radius: 12px;
  box-shadow: 0 8px 28px rgba(0, 0, 0, 0.12);
}

.prompt-datasource-panel__list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 4px;
}

.prompt-datasource-panel__row {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  padding: 8px 10px;
  border-radius: 8px;
}

.prompt-datasource-panel__badge {
  width: 28px;
  height: 28px;
  border-radius: 8px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
}

.prompt-datasource-panel__row-body {
  flex: 1;
  min-width: 0;
}

.prompt-datasource-panel__row-title {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  min-width: 0;
}

.prompt-datasource-panel__row-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-base);
}

.prompt-datasource-panel__kind {
  font-size: 11px;
  padding: 1px 6px;
  border-radius: 4px;
  background: color-mix(in srgb, var(--text-weaker, #666) 12%, transparent);
  color: var(--text-weak);
}

.prompt-datasource-panel__meta {
  font-size: 11px;
  color: var(--text-weaker);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}

.session-ds-dot {
  width: 8px;
  height: 8px;
  border-radius: 999px;
  flex-shrink: 0;
  background: var(--text-weaker, #999);
}

.session-ds-dot--available {
  background: #22c55e;
}

.session-ds-dot--unavailable {
  background: #ef4444;
}

.session-ds-dot--pending {
  background: #eab308;
}

.session-ds-dot--unknown {
  background: #a3a3a3;
}

.prompt-datasource-panel__switch {
  position: relative;
  display: inline-flex;
  flex-shrink: 0;
  cursor: pointer;
}

.prompt-datasource-panel__switch-input {
  position: absolute;
  opacity: 0;
  width: 0;
  height: 0;
}

.prompt-datasource-panel__switch-track {
  width: 36px;
  height: 20px;
  border-radius: 999px;
  background: var(--border-weak-base, #d4d4d4);
  transition: background 0.15s;
  position: relative;
}

.prompt-datasource-panel__switch-track::after {
  content: "";
  position: absolute;
  top: 2px;
  left: 2px;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: #fff;
  transition: transform 0.15s;
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.15);
}

.prompt-datasource-panel__switch-input:checked + .prompt-datasource-panel__switch-track {
  background: var(--w3-color-primary, #7c3aed);
}

.prompt-datasource-panel__switch-input:checked + .prompt-datasource-panel__switch-track::after {
  transform: translateX(16px);
}

.prompt-datasource-panel__switch-input:disabled + .prompt-datasource-panel__switch-track {
  opacity: 0.5;
  cursor: wait;
}

.prompt-datasource-panel__empty {
  padding: 16px 12px;
  text-align: center;
  font-size: 13px;
  color: var(--text-weaker);
}
</style>
