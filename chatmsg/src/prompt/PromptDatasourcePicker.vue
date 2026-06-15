<script setup lang="ts">
import { computed } from "vue"
import {
  datasourceStatusClass,
  resolveDatasourceLabel,
  useSessionDatasource,
} from "../session/useSessionDatasource"

const props = defineProps<{
  workspaceDirectory: () => string
  sessionId: () => string | undefined
  emptyText: string
  onSwitchNotice?: (notice: string) => void
}>()

const {
  configured,
  loading,
  switching,
  current,
  items,
  dropdownOpen,
  dropdownStyle,
  currentItem,
  toggleDropdown,
  selectDatasource,
  setTriggerRef,
} = useSessionDatasource({
  directory: () => props.workspaceDirectory(),
  sessionId: () => props.sessionId(),
  onSwitchNotice: (notice) => props.onSwitchNotice?.(notice),
})

const displayLabel = computed(() =>
  resolveDatasourceLabel(current.value, currentItem(), props.emptyText),
)

const currentStatusClass = computed(() =>
  datasourceStatusClass(currentItem()?.status),
)
</script>

<template>
  <div v-if="configured" class="prompt-datasource-picker">
    <button
      :ref="setTriggerRef"
      type="button"
      class="session-meta-btn session-meta-btn--dropdown session-meta-btn--datasource"
      :disabled="switching || loading"
      :title="currentItem()?.purpose"
      @click.stop="toggleDropdown()"
    >
      <span class="session-ds-dot" :class="currentStatusClass" aria-hidden="true" />
      <span class="session-ds-label">{{ displayLabel }}</span>
      <span class="session-meta-arrow">▼</span>
    </button>

    <Teleport to="body">
      <div
        v-if="dropdownOpen"
        class="session-dropdown-menu session-ds-dropdown-menu"
        :style="dropdownStyle"
        @click.stop
      >
        <button
          v-for="item in items"
          :key="item.name"
          type="button"
          class="session-dropdown-item session-ds-dropdown-item"
          :class="{ 'session-dropdown-item--active': item.name === current }"
          @click="selectDatasource(item.name)"
        >
          <span class="session-ds-dropdown-row">
            <span
              class="session-ds-dot"
              :class="datasourceStatusClass(item.status)"
              aria-hidden="true"
            />
            <span class="session-dropdown-item-name">{{ item.name }}</span>
          </span>
          <span v-if="item.purpose" class="session-dropdown-item-desc">{{ item.purpose }}</span>
        </button>
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.prompt-datasource-picker {
  flex-shrink: 0;
}

.session-meta-btn--datasource {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 220px;
}

.session-ds-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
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

.session-ds-dot--unknown {
  background: #a3a3a3;
}

.session-ds-dropdown-row {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  min-width: 0;
}

.session-ds-dropdown-item {
  gap: 2px;
}

.session-meta-btn {
  border: 0;
  background: transparent;
  color: var(--text-weak);
  font-size: 14px;
  font-weight: 500;
  line-height: 1;
  padding: 0;
}

.session-meta-btn--dropdown {
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 6px;
  transition: background 0.15s;
}

.session-meta-btn--dropdown:hover:not(:disabled) {
  background: var(--background-weaker-base, rgba(0, 0, 0, 0.04));
}

.session-meta-btn--dropdown:disabled {
  opacity: 0.6;
  cursor: wait;
}

.session-meta-arrow {
  font-size: 10px;
  color: var(--text-weaker);
  margin-left: 2px;
}

.session-dropdown-menu {
  position: fixed;
  z-index: 9999;
  min-width: 220px;
  max-width: 360px;
  max-height: 320px;
  overflow-y: auto;
  background: var(--surface-raised-stronger, #fff);
  border: 1px solid var(--border-weak-base, #e5e5e5);
  border-radius: 10px;
  box-shadow: 0 4px 16px rgba(0, 0, 0, 0.1);
  padding: 4px;
}

.session-dropdown-item {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  width: 100%;
  padding: 7px 10px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--text-base);
  font-size: 14px;
  line-height: 1.4;
  cursor: pointer;
  text-align: left;
  transition: background 0.1s;
}

.session-dropdown-item:hover:not(.session-dropdown-item--active) {
  background: color-mix(
    in srgb,
    var(--w3-font-color-normal, var(--text-base, #0f172a)) 4%,
    transparent
  );
}

.session-dropdown-item--active {
  background: color-mix(
    in srgb,
    var(--w3-color-primary, var(--COLOR-NORMAL, var(--syntax-type, var(--surface-brand-base)))) 8%,
    transparent
  );
  color: var(
    --w3-color-primary,
    var(--COLOR-NORMAL, var(--syntax-type, var(--text-interactive-base)))
  );
  font-weight: 600;
}

.session-dropdown-item-name {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.session-dropdown-item-desc {
  font-size: 11px;
  color: var(--text-weaker);
  margin-top: 1px;
  padding-left: 16px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}
</style>
