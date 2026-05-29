<script setup lang="ts">
import { computed, unref } from "vue"
import type { AgentOption, ProviderOption } from "../sespage/SessionMainColumn.types"
import { useAgentModelSelector } from "../session/useAgentModelSelector"
import { useSessionAgentProviderCatalog } from "../session/useSessionAgentProviderCatalog"

const props = defineProps<{
  workspaceDirectory: () => string
  agentsOverride?: () => AgentOption[] | undefined
  providersOverride?: () => ProviderOption[] | undefined
  selectedAgentName?: string
  selectedProviderId?: string
  selectedModelId?: string
  onSelectAgent: (name: string) => void
  onSelectModel: (providerId: string, modelId: string) => void
  agentsEmptyText: string
  modelsEmptyText: string
}>()

const { agents: catalogAgents, providers: catalogProviders } = useSessionAgentProviderCatalog(
  () => props.workspaceDirectory(),
  () => props.agentsOverride?.(),
  () => props.providersOverride?.(),
)

const {
  setAgentTriggerRef,
  setModelTriggerRef,
  agentDropdownOpen,
  modelDropdownOpen,
  agentDropdownStyle,
  modelDropdownStyle,
  dropdownAgents,
  dropdownProviders,
  agentDisplay,
  modelDisplay,
  toggleAgent,
  toggleModel,
  selectAgent,
  selectModel,
} = useAgentModelSelector({
  agents: catalogAgents,
  providers: catalogProviders,
  selectedAgentName: computed(() => props.selectedAgentName),
  selectedProviderId: computed(() => props.selectedProviderId),
  selectedModelId: computed(() => props.selectedModelId),
  onSelectAgent: (name) => props.onSelectAgent(name),
  onSelectModel: (providerId, modelId) => props.onSelectModel(providerId, modelId),
  dropdownMenuClass: "session-dropdown-menu",
  triggerBtnClass: "session-meta-btn--dropdown",
})

const agentDropdownStylePlain = computed(() => unref(agentDropdownStyle))
const modelDropdownStylePlain = computed(() => unref(modelDropdownStyle))

const groupedAgents = computed(() => {
  const agents = dropdownAgents.value
  const regular = agents.filter((a) => !a.__avatar)
  const avatars = agents.filter((a) => !!a.__avatar)
  return { regular, avatars }
})
</script>

<template>
  <div class="prompt-agent-model-pickers">
    <div class="session-prompt-meta">
      <button
        :ref="setAgentTriggerRef"
        type="button"
        class="session-meta-btn session-meta-btn--dropdown"
        @click.stop="toggleAgent()"
      >
        {{ agentDisplay }} <span class="session-meta-arrow">▼</span>
      </button>
      <button
        :ref="setModelTriggerRef"
        type="button"
        class="session-meta-btn session-meta-btn--dropdown"
        @click.stop="toggleModel()"
      >
        {{ modelDisplay }} <span class="session-meta-arrow">▼</span>
      </button>
    </div>

    <Teleport to="body">
    <div
      v-if="agentDropdownOpen"
      class="session-dropdown-menu"
      :style="agentDropdownStylePlain"
      @click.stop
    >
      <button
        v-for="agent in groupedAgents.regular"
        :key="agent.name"
        type="button"
        class="session-dropdown-item"
        :class="{ 'session-dropdown-item--active': agent.name === selectedAgentName }"
        @click="selectAgent(agent.name)"
      >
        <span class="session-dropdown-item-name">{{ agent.display_name ?? agent.name }}</span>
        <span v-if="agent.description" class="session-dropdown-item-desc">{{ agent.description }}</span>
      </button>
      <div
        v-if="groupedAgents.avatars.length > 0"
        class="session-dropdown-section-header"
      >
        数字分身
      </div>
      <button
        v-for="agent in groupedAgents.avatars"
        :key="agent.name"
        type="button"
        class="session-dropdown-item"
        :class="{ 'session-dropdown-item--active': agent.name === selectedAgentName }"
        @click="selectAgent(agent.name)"
      >
        <span class="session-dropdown-item-name">{{ agent.display_name ?? agent.name }}</span>
        <span v-if="agent.description" class="session-dropdown-item-desc">{{ agent.description }}</span>
      </button>
      <div v-if="!dropdownAgents.length" class="session-dropdown-empty">
        {{ agentsEmptyText }}
      </div>
    </div>
  </Teleport>

  <Teleport to="body">
    <div
      v-if="modelDropdownOpen"
      class="session-dropdown-menu"
      :style="modelDropdownStylePlain"
      @click.stop
    >
      <template v-for="provider in dropdownProviders" :key="provider.id">
        <button
          v-for="(model, modelKey) in provider.models ?? {}"
          :key="String(modelKey)"
          type="button"
          class="session-dropdown-item"
          :class="{
            'session-dropdown-item--active':
              String(modelKey) === selectedModelId && provider.id === selectedProviderId,
          }"
          @click="selectModel(provider.id, String(modelKey))"
        >
          <span class="session-dropdown-item-name">{{ model.name ?? String(modelKey) }}</span>
        </button>
      </template>
      <div v-if="!dropdownProviders.length" class="session-dropdown-empty">
        {{ modelsEmptyText }}
      </div>
    </div>
  </Teleport>
  </div>
</template>

<style scoped>
.prompt-agent-model-pickers {
  flex-shrink: 0;
}

.session-prompt-meta {
  display: flex;
  gap: 6px;
  align-items: center;
}

.session-meta-btn {
  border: 0;
  background: transparent;
  color: var(--text-weak);
  font-size: 14px;
  font-weight: 500;
  line-height: 1;
  padding: 0;
  cursor: default;
}

.session-meta-btn--dropdown {
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 6px;
  transition: background 0.15s;
}

.session-meta-btn--dropdown:hover {
  background: var(--background-weaker-base, rgba(0, 0, 0, 0.04));
}

.session-meta-arrow {
  font-size: 10px;
  color: var(--text-weaker);
  margin-left: 2px;
}

.session-dropdown-menu {
  position: fixed;
  z-index: 9999;
  min-width: 200px;
  max-width: 320px;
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

/* 与 InlineCommandPalette 一致：优先宿主 WinDesign --w3-*，无则回退 chatmsg theme */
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
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.session-dropdown-empty {
  padding: 12px 10px;
  font-size: 13px;
  color: var(--text-weaker);
  text-align: center;
}

.session-dropdown-section-header {
  padding: 6px 10px 2px;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-weaker);
  text-transform: uppercase;
  letter-spacing: 0.5px;
}
</style>
