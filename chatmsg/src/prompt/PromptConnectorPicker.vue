<script setup lang="ts">
import { computed } from "vue"
import type { ConnectorItem } from "../session/ConnectorSessionApi"
import { useSessionConnectors } from "../session/useSessionConnectors"
import PromptConnectorPanel from "./PromptConnectorPanel.vue"

const props = defineProps<{
  workspaceDirectory: () => string
  agentName: () => string | undefined
  sessionId: () => string | undefined
  label: string
  emptyHint: string
  listEmptyText: string
}>()

const {
  loading,
  toggling,
  items,
  triggerRef,
  dropdownOpen,
  dropdownStyle,
  toggleDropdown,
  setConnectorEnabled,
  setTriggerRef,
} = useSessionConnectors({
  directory: () => props.workspaceDirectory(),
  agentName: () => props.agentName(),
  sessionId: () => props.sessionId(),
})

const displayLabel = computed(() => props.label)

const buttonTitle = computed(() =>
  items.value.length ? props.label : props.emptyHint,
)

function onToggle(item: ConnectorItem, enabled: boolean) {
  void setConnectorEnabled(item.kind, item.id, enabled)
}
</script>

<template>
  <div class="prompt-connector-picker">
    <button
      :ref="setTriggerRef"
      type="button"
      class="session-meta-btn session-meta-btn--dropdown session-meta-btn--connector"
      :disabled="loading || toggling"
      :title="buttonTitle"
      @click.stop="toggleDropdown()"
    >
      <span class="session-connector-label">{{ displayLabel }}</span>
      <span class="session-meta-arrow">▼</span>
    </button>

    <Teleport to="body">
      <div
        v-if="dropdownOpen"
        class="prompt-connector-picker__panel-anchor"
        :style="dropdownStyle"
        @click.stop
      >
        <PromptConnectorPanel
          :items="items"
          :list-empty-text="listEmptyText"
          :toggling="toggling"
          @toggle="onToggle"
        />
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.prompt-connector-picker {
  flex-shrink: 0;
}

.prompt-connector-picker__panel-anchor {
  position: fixed;
  z-index: 9999;
}

.session-meta-btn--connector {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 160px;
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
</style>
