<script setup lang="ts">
import type { AgentSkillItem } from "../session/SkillSessionApi"
import Icon from "../widget/icon/Icon.vue"

defineProps<{
  skill: AgentSkillItem
  removeAria: string
}>()

const emit = defineEmits<{
  remove: []
}>()
</script>

<template>
  <span class="prompt-skill-chip">
    <Icon name="task" size="small" class="prompt-skill-chip__icon" />
    <span class="prompt-skill-chip__name" :title="skill.description">{{ skill.name }}</span>
    <button
      type="button"
      class="prompt-skill-chip__remove"
      :aria-label="removeAria"
      @click.stop="emit('remove')"
    >
      <Icon name="close-small" size="small" />
    </button>
  </span>
</template>

<style scoped>
.prompt-skill-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  max-width: min(100%, 18rem);
  padding: 4px 8px 4px 10px;
  border-radius: 999px;
  background: color-mix(in srgb, #7c3aed 10%, var(--surface-strong, #fff));
  color: color-mix(in srgb, #5b21b6 88%, var(--text-base));
  font-size: 13px;
  font-weight: 500;
  line-height: 1.2;
}

.prompt-skill-chip__icon {
  flex-shrink: 0;
  --icon-base: color-mix(in srgb, #6d28d9 85%, var(--text-base));
}

.prompt-skill-chip__name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.prompt-skill-chip__remove {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  border: 0;
  border-radius: 999px;
  background: transparent;
  color: inherit;
  opacity: 0.72;
  padding: 2px;
  cursor: pointer;
}

.prompt-skill-chip__remove:hover {
  opacity: 1;
  background: color-mix(in srgb, #7c3aed 14%, transparent);
}
</style>
