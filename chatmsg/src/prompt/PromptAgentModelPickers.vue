<script setup lang="ts">
import { computed, unref } from "vue"
import type { AgentOption, ProviderOption } from "../sespage/SessionMainColumn.types"
import { useAgentModelSelector } from "../session/useAgentModelSelector"
import { useSessionAgentProviderCatalog } from "../session/useSessionAgentProviderCatalog"
import { sessionAgentDropdownLabel } from "../session/sortSessionDropdownAgents"
import PromptDatasourcePicker from "./PromptDatasourcePicker.vue"
import Icon from "../widget/icon/Icon.vue"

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
  sessionId?: string
  pickerSelectedDatasource?: string
  onPickerSelectDatasource?: (name: string) => void
  datasourcesEmptyText?: string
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
        <span class="session-meta-label">{{ agentDisplay }}</span>
        <Icon name="chevron-down" size="small" class="session-meta-chevron" />
      </button>
      <button
        :ref="setModelTriggerRef"
        type="button"
        class="session-meta-btn session-meta-btn--dropdown"
        @click.stop="toggleModel()"
      >
        <span class="session-meta-label">{{ modelDisplay }}</span>
        <Icon name="chevron-down" size="small" class="session-meta-chevron" />
      </button>
      <PromptDatasourcePicker
        :session-id="props.sessionId"
        :directory="props.workspaceDirectory"
        :agent-name="props.selectedAgentName"
        :selected-name="props.pickerSelectedDatasource"
        :empty-text="props.datasourcesEmptyText ?? 'DB'"
        :on-select="(name) => props.onPickerSelectDatasource?.(name)"
      />
    </div>

    <Teleport to="body">
    <div
      v-if="agentDropdownOpen"
      class="session-dropdown-menu"
      :style="agentDropdownStylePlain"
      @click.stop
    >
      <button
        v-for="agent in dropdownAgents"
        :key="agent.name"
        type="button"
        class="session-dropdown-item"
        :class="{ 'session-dropdown-item--active': agent.name === selectedAgentName }"
        @click="selectAgent(agent.name)"
      >
        <span class="session-dropdown-item-name">{{ sessionAgentDropdownLabel(agent) }}</span>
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

</style>
