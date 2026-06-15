<script setup lang="ts">
import { computed, ref, watch } from "vue"
import type { AgentSkillItem } from "../session/SkillSessionApi"
import { filterSkills, skillAccentHue, skillInitial } from "./promptSkillUtils"
import Icon from "../widget/icon/Icon.vue"

const props = defineProps<{
  items: AgentSkillItem[]
  searchPlaceholder: string
  listEmptyText: string
  importLabel: string
  importHint: string
}>()

const emit = defineEmits<{
  select: [skill: AgentSkillItem]
}>()

const searchQuery = ref("")

watch(
  () => props.items,
  () => {
    searchQuery.value = ""
  },
)

const filteredItems = computed(() => filterSkills(props.items, searchQuery.value))

function onPick(skill: AgentSkillItem) {
  emit("select", skill)
}

function badgeStyle(name: string): Record<string, string> {
  const hue = skillAccentHue(name)
  return {
    background: `hsl(${hue} 68% 90%)`,
    color: `hsl(${hue} 45% 32%)`,
  }
}
</script>

<template>
  <div class="prompt-skill-panel" @click.stop>
    <div class="prompt-skill-panel__search">
      <input
        v-model="searchQuery"
        type="search"
        class="prompt-skill-panel__search-input"
        :placeholder="searchPlaceholder"
        autocomplete="off"
        @keydown.stop
      />
      <Icon name="magnifying-glass" size="small" class="prompt-skill-panel__search-icon" />
    </div>

    <div class="prompt-skill-panel__list" role="listbox">
      <button
        v-for="item in filteredItems"
        :key="item.name"
        type="button"
        class="prompt-skill-panel__row"
        role="option"
        @click="onPick(item)"
      >
        <span class="prompt-skill-panel__badge" :style="badgeStyle(item.name)" aria-hidden="true">
          {{ skillInitial(item.name) }}
        </span>
        <span class="prompt-skill-panel__row-body">
          <span class="prompt-skill-panel__row-name">{{ item.name }}</span>
          <span v-if="item.description" class="prompt-skill-panel__row-desc">{{ item.description }}</span>
        </span>
      </button>
      <div v-if="!filteredItems.length" class="prompt-skill-panel__empty">
        {{ listEmptyText }}
      </div>
    </div>

    <div class="prompt-skill-panel__footer">
      <button
        type="button"
        class="prompt-skill-panel__import"
        disabled
        :title="importHint"
      >
        <Icon name="folder" size="small" />
        <span>{{ importLabel }}</span>
      </button>
    </div>
  </div>
</template>

<style scoped>
.prompt-skill-panel {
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

.prompt-skill-panel__search {
  position: relative;
  flex-shrink: 0;
  border-bottom: 1px solid var(--border-weaker-base, rgba(0, 0, 0, 0.06));
  padding: 8px 10px;
}

.prompt-skill-panel__search-input {
  width: 100%;
  border: 0;
  background: transparent;
  font-size: 14px;
  line-height: 1.4;
  color: var(--text-base);
  padding: 4px 28px 4px 4px;
  outline: none;
}

.prompt-skill-panel__search-input::placeholder {
  color: var(--text-weaker);
}

.prompt-skill-panel__search-icon {
  position: absolute;
  right: 14px;
  top: 50%;
  transform: translateY(-50%);
  color: var(--text-weaker);
  pointer-events: none;
}

.prompt-skill-panel__list {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 4px;
}

.prompt-skill-panel__row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  width: 100%;
  padding: 8px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: background 0.12s;
}

.prompt-skill-panel__row:hover {
  background: color-mix(
    in srgb,
    var(--w3-font-color-normal, var(--text-base, #0f172a)) 4%,
    transparent
  );
}

.prompt-skill-panel__row--active {
  background: color-mix(
    in srgb,
    var(--w3-color-primary, var(--COLOR-NORMAL, var(--syntax-type, #2d5afa))) 8%,
    transparent
  );
}

.prompt-skill-panel__badge {
  width: 28px;
  height: 28px;
  border-radius: 999px;
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
}

.prompt-skill-panel__row-body {
  min-width: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.prompt-skill-panel__row-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-base);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.prompt-skill-panel__row-desc {
  font-size: 12px;
  line-height: 1.35;
  color: var(--text-weaker);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.prompt-skill-panel__empty {
  padding: 16px 12px;
  font-size: 13px;
  color: var(--text-weaker);
  text-align: center;
}

.prompt-skill-panel__footer {
  flex-shrink: 0;
  border-top: 1px solid var(--border-weaker-base, rgba(0, 0, 0, 0.06));
  padding: 4px;
}

.prompt-skill-panel__import {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  padding: 8px 10px;
  border: 0;
  border-radius: 8px;
  background: transparent;
  font-size: 14px;
  color: var(--text-weaker);
  cursor: default;
  opacity: 0.55;
}
</style>
