<script setup lang="ts">
import { computed } from "vue"
import type { AgentSkillItem } from "../session/SkillSessionApi"
import { useSessionSkills } from "../session/useSessionSkills"
import PromptSkillPanel from "./PromptSkillPanel.vue"

const props = defineProps<{
  workspaceDirectory: () => string
  agentName: () => string | undefined
  sessionId: () => string | undefined
  emptyText: string
  emptyHint: string
  listEmptyText: string
  searchPlaceholder: string
  importLabel: string
  importHint: string
}>()

const emit = defineEmits<{
  select: [skill: AgentSkillItem]
}>()

const {
  loading,
  items,
  triggerRef,
  dropdownOpen,
  dropdownStyle,
  toggleDropdown,
  closeDropdown,
  setTriggerRef,
} = useSessionSkills({
  directory: () => props.workspaceDirectory(),
  agentName: () => props.agentName(),
  sessionId: () => props.sessionId(),
})

/** 工具栏只作入口，始终显示「技能」，不反映当前选中项 */
const displayLabel = computed(() => props.emptyText)

function onSelect(skill: AgentSkillItem) {
  emit("select", skill)
  closeDropdown()
}
</script>

<template>
  <div class="prompt-skill-picker">
    <button
      :ref="setTriggerRef"
      type="button"
      class="session-meta-btn session-meta-btn--dropdown session-meta-btn--skill"
      :disabled="loading"
      :title="items.length ? emptyText : emptyHint"
      @click.stop="toggleDropdown()"
    >
      <span class="session-skill-label">{{ displayLabel }}</span>
      <span class="session-meta-arrow">▼</span>
    </button>

    <Teleport to="body">
      <div
        v-if="dropdownOpen"
        class="prompt-skill-picker__panel-anchor"
        :style="dropdownStyle"
        @click.stop
      >
        <PromptSkillPanel
          :items="items"
          :search-placeholder="searchPlaceholder"
          :list-empty-text="listEmptyText"
          :import-label="importLabel"
          :import-hint="importHint"
          @select="onSelect"
        />
      </div>
    </Teleport>
  </div>
</template>

<style scoped>
.prompt-skill-picker {
  flex-shrink: 0;
}

.prompt-skill-picker__panel-anchor {
  position: fixed;
  z-index: 9999;
}

.session-meta-btn--skill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: 120px;
}

.session-skill-label {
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
