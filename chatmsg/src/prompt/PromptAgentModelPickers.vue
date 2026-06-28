<script setup lang="ts">
import { computed, onMounted, ref, unref, watch } from "vue"
import type { AgentOption, ProviderOption } from "../sespage/SessionMainColumn.types"
import { useAgentModelSelector } from "../session/useAgentModelSelector"
import { useSessionAgentProviderCatalog } from "../session/useSessionAgentProviderCatalog"
import { sessionAgentDropdownLabel } from "../session/sortSessionDropdownAgents"
import { fetchGroups, fetchGroupStatus, startGroup, stopGroupSession, type GroupSummary } from "../session/SessionApi"
import PromptFooterDropdownAnchor from "./PromptFooterDropdownAnchor.vue"
import PromptFooterDropdownChevron from "./PromptFooterDropdownChevron.vue"
import {
  readAgentPickerDisplayMode,
  readPendingGroupId,
  writePendingGroupId,
  writeAgentPickerDisplayMode,
  writePickerAgent,
  pickerStorageKey,
  migratePickerStateToSession,
  readSessionPickerGroupId,
  writeSessionPickerGroupId,
  readSessionPickerGroupLabel,
  writeSessionPickerGroupLabel,
  resolveAgentPickerTriggerLabel,
  type AgentPickerDisplayMode,
} from "./agentPickerDisplayMode"

const props = defineProps<{
  workspaceDirectory: () => string
  agentsOverride?: () => AgentOption[] | undefined
  providersOverride?: () => ProviderOption[] | undefined
  selectedAgentName?: string
  selectedProviderId?: string
  selectedModelId?: string
  sessionId?: () => string | undefined
  /** 会话是否已绑定群组（auto-bind / 用户选群组）— 用于固定底部 picker 为群组名 */
  groupSessionBound?: () => boolean
  onSelectAgent: (name: string) => void
  onSelectModel: (providerId: string, modelId: string) => void
  onGroupBindingChanged?: () => void
  agentsEmptyText: string
  modelsEmptyText: string
}>()

const { agents: catalogAgents, allAgents: catalogAgentsAll, providers: catalogProviders } = useSessionAgentProviderCatalog(
  () => props.workspaceDirectory(),
  () => props.agentsOverride?.(),
  () => props.providersOverride?.(),
)

/** 智能体/分身类型徽章：根据 __avatar 推断，分身有 __avatar 元信息，智能体无。 */
function agentTypeBadge(agent: AgentOption): { label: string; cls: string } {
  return agent.__avatar
    ? { label: "分身", cls: "session-dropdown-type-badge--avatar" }
    : { label: "智能体", cls: "session-dropdown-type-badge--agent" }
}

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
  closeAll,
} = useAgentModelSelector({
  agents: catalogAgents,
  agentLabelCatalog: catalogAgentsAll,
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

// ── 群组：智能体下拉框中展示，以「X人」标签区分 ──
const groups = ref<GroupSummary[]>([])
const groupStarting = ref<string | null>(null)
const activeGroupId = ref<string | null>(null)
/** status 接口带回的群组摘要，groups 列表尚未加载时也能显示「短线操盘」 */
const boundGroupSummary = ref<GroupSummary | null>(null)
function readInitialPickerDisplayMode(): AgentPickerDisplayMode {
  return readAgentPickerDisplayMode(pickerStorageKey(props.sessionId?.(), props.workspaceDirectory())) ?? "agent"
}

/** 底部触发器展示模式：首帧即从 storage 读取，避免默认 agent 闪一下 */
const agentPickerDisplayMode = ref<AgentPickerDisplayMode>(readInitialPickerDisplayMode())
let lastGroupDir = ""
let restoreGeneration = 0

function currentPickerStorageKey(): string | undefined {
  return pickerStorageKey(props.sessionId?.(), props.workspaceDirectory())
}

function syncDisplayModeFromStorage() {
  const mode = readAgentPickerDisplayMode(currentPickerStorageKey())
  if (!mode && agentPickerDisplayMode.value === "group" && activeGroupId.value) {
    return
  }
  agentPickerDisplayMode.value = mode ?? "agent"
}

function persistDisplayMode(mode: AgentPickerDisplayMode) {
  agentPickerDisplayMode.value = mode
  writeAgentPickerDisplayMode(currentPickerStorageKey(), mode)
}

const activeGroup = computed(
  () => groups.value.find((g) => g.id === activeGroupId.value) ?? boundGroupSummary.value ?? null,
)

/** 群组模式触发器文案：同步读 storage，避免 async restore 间隙显示 MDT秘书/build */
const groupLabelForTrigger = computed(() => {
  if (agentPickerDisplayMode.value !== "group") return undefined
  const fromActive = activeGroup.value?.displayName?.trim()
  if (fromActive) return fromActive
  const storageKey = currentPickerStorageKey()
  const fromLabel = storageKey ? readSessionPickerGroupLabel(storageKey) : null
  if (fromLabel) return fromLabel
  const dir = props.workspaceDirectory()
  const sid = props.sessionId?.()
  const gid = sid ? readSessionPickerGroupId(sid) : readPendingGroupId(dir)
  if (gid) {
    const fromList = groups.value.find((g) => g.id === gid)?.displayName?.trim()
    if (fromList) return fromList
  }
  return undefined
})

const agentTriggerLabel = computed(() =>
  resolveAgentPickerTriggerLabel({
    displayMode: agentPickerDisplayMode.value,
    groupDisplayName: groupLabelForTrigger.value,
    agentDisplayName: agentDisplay.value,
  }),
)

function hydrateActiveGroupFromStorage(): void {
  syncDisplayModeFromStorage()
  const dir = props.workspaceDirectory()
  if (!dir || agentPickerDisplayMode.value !== "group") return
  const sid = props.sessionId?.()
  if (sid) {
    const storedGroupId = readSessionPickerGroupId(sid)
    if (storedGroupId) {
      activeGroupId.value = storedGroupId
      boundGroupSummary.value =
        groups.value.find((g) => g.id === storedGroupId) ??
        (boundGroupSummary.value?.id === storedGroupId ? boundGroupSummary.value : null) ??
        (readSessionPickerGroupLabel(sid)
          ? { id: storedGroupId, displayName: readSessionPickerGroupLabel(sid)! }
          : null)
    }
    return
  }
  const pendingGroupId = readPendingGroupId(dir)
  if (pendingGroupId) {
    activeGroupId.value = pendingGroupId
    const preKey = pickerStorageKey(undefined, dir)
    const label = preKey ? readSessionPickerGroupLabel(preKey) : null
    boundGroupSummary.value =
      groups.value.find((g) => g.id === pendingGroupId) ??
      (label ? { id: pendingGroupId, displayName: label } : null)
  }
}

async function loadGroups() {
  const dir = props.workspaceDirectory()
  if (!dir) return
  try {
    groups.value = await fetchGroups(dir)
  } catch {
    groups.value = []
  }
}

/** 刷新/切会话后，从后端绑定恢复「群组已选中」态（不改动 selectedAgent / 底部展示名） */
async function restoreActiveGroup() {
  const gen = ++restoreGeneration
  syncDisplayModeFromStorage()
  const dir = props.workspaceDirectory()
  if (!dir) {
    activeGroupId.value = null
    boundGroupSummary.value = null
    return
  }
  const sid = props.sessionId?.()
  if (!groups.value.length) await loadGroups()
  if (gen !== restoreGeneration) return
  if (!sid) {
    const pendingGroupId = readPendingGroupId(dir)
    if (agentPickerDisplayMode.value === "group" && pendingGroupId) {
      activeGroupId.value = pendingGroupId
      boundGroupSummary.value =
        groups.value.find((g) => g.id === pendingGroupId) ?? boundGroupSummary.value
    }
    return
  }
  if (agentPickerDisplayMode.value === "group") {
    const storedGroupId = readSessionPickerGroupId(sid)
    if (storedGroupId) {
      activeGroupId.value = storedGroupId
      boundGroupSummary.value =
        groups.value.find((g) => g.id === storedGroupId) ?? boundGroupSummary.value
    }
  }
  const status = await fetchGroupStatus(sid, dir)
  if (gen !== restoreGeneration) return
  if (status?.bound && status.groupId) {
    writePendingGroupId(dir, null)
    if (agentPickerDisplayMode.value === "group") {
      activeGroupId.value = status.groupId
      boundGroupSummary.value =
        status.group ?? groups.value.find((g) => g.id === status.groupId) ?? null
    }
    return
  }
  if (agentPickerDisplayMode.value === "group" && activeGroupId.value) {
    return
  }
  const pendingGroupId = readPendingGroupId(dir)
  if (agentPickerDisplayMode.value === "group" && pendingGroupId) {
    activeGroupId.value = pendingGroupId
    boundGroupSummary.value = groups.value.find((g) => g.id === pendingGroupId) ?? boundGroupSummary.value
    return
  }
  if (agentPickerDisplayMode.value === "agent") {
    activeGroupId.value = null
    boundGroupSummary.value = null
    return
  }
  activeGroupId.value = null
  boundGroupSummary.value = null
}

onMounted(() => {
  hydrateActiveGroupFromStorage()
  void loadGroups().then(() => hydrateActiveGroupFromStorage())
  void restoreActiveGroup()
})
watch(
  () => props.workspaceDirectory(),
  (dir) => {
    if (dir && dir !== lastGroupDir) {
      lastGroupDir = dir
      void loadGroups()
    }
  },
  { immediate: true },
)
watch(
  () => props.sessionId?.(),
  (sid, prev) => {
    if (sid !== prev) {
      if (sid && prev) {
        activeGroupId.value = null
        boundGroupSummary.value = null
      }
      if (sid && !prev) {
        migratePickerStateToSession(props.workspaceDirectory(), sid)
      }
      hydrateActiveGroupFromStorage()
      void restoreActiveGroup()
    }
  },
)
watch(
  () => [props.sessionId?.(), props.groupSessionBound?.()] as const,
  () => {
    void restoreActiveGroup()
  },
)

/** 选中群组：绑定会商上下文；智能体下拉展示群组名，不改动用户已选的单 agent */
async function selectGroup(g: GroupSummary) {
  persistDisplayMode("group")
  activeGroupId.value = g.id
  boundGroupSummary.value = g
  const dir = props.workspaceDirectory()
  const sid = props.sessionId?.()
  const storageKey = sid ? sid : pickerStorageKey(undefined, dir)
  writePickerAgent(pickerStorageKey(undefined, dir), null)
  if (g.displayName?.trim()) {
    writeSessionPickerGroupLabel(storageKey, g.displayName.trim())
  }
  if (!sid) {
    writePendingGroupId(dir, g.id)
    closeAll()
    props.onGroupBindingChanged?.()
    return
  }
  writeSessionPickerGroupId(sid, g.id)
  writePendingGroupId(dir, null)
  if (groupStarting.value) return
  groupStarting.value = g.id
  try {
    const started = await startGroup(g.id, sid, dir)
    activeGroupId.value = g.id
    boundGroupSummary.value = g
    if (started?.coordinator) {
      boundGroupSummary.value = { ...g, coordinator: started.coordinator }
    }
  } catch (e) {
    console.error("startGroup failed", g.id, e)
    activeGroupId.value = null
    boundGroupSummary.value = null
    persistDisplayMode("agent")
  } finally {
    groupStarting.value = null
  }
  closeAll()
  props.onGroupBindingChanged?.()
}

/** 选中普通 agent：清除群组激活态并解除后端绑定（回到单 agent 模式） */
async function selectAgentItem(name: string) {
  persistDisplayMode("agent")
  activeGroupId.value = null
  boundGroupSummary.value = null
  writePendingGroupId(props.workspaceDirectory(), null)
  const sid = props.sessionId?.()
  if (sid) {
    writeSessionPickerGroupId(sid, null)
    writeSessionPickerGroupLabel(sid, null)
  }
  const preKey = pickerStorageKey(undefined, props.workspaceDirectory())
  if (preKey) writeSessionPickerGroupLabel(preKey, null)
  const dir = props.workspaceDirectory()
  if (sid && dir) {
    try {
      await stopGroupSession(sid, dir)
    } catch (e) {
      console.warn("stopGroupSession failed", e)
    }
  }
  selectAgent(name)
  props.onGroupBindingChanged?.()
}
</script>

<template>
  <div class="prompt-agent-model-pickers">
    <div class="session-prompt-meta">
      <button
        :ref="setAgentTriggerRef"
        type="button"
        class="session-meta-btn session-meta-btn--dropdown"
        :aria-expanded="agentDropdownOpen"
        @click.stop="toggleAgent()"
      >
        <span v-if="agentPickerDisplayMode === 'group' && activeGroup" class="session-meta-group-dot" aria-hidden="true"></span>
        {{ agentTriggerLabel }}
        <PromptFooterDropdownChevron :expanded="agentDropdownOpen" />
      </button>
      <button
        :ref="setModelTriggerRef"
        type="button"
        class="session-meta-btn session-meta-btn--dropdown"
        :aria-expanded="modelDropdownOpen"
        @click.stop="toggleModel()"
      >
        {{ modelDisplay }}
        <PromptFooterDropdownChevron :expanded="modelDropdownOpen" />
      </button>
    </div>

    <PromptFooterDropdownAnchor :open="agentDropdownOpen" :style="agentDropdownStylePlain">
      <div class="session-dropdown-menu">
        <button
          v-for="agent in dropdownAgents"
          :key="agent.name"
          type="button"
          class="session-dropdown-item"
          :class="{ 'session-dropdown-item--active': agentPickerDisplayMode !== 'group' && agent.name === selectedAgentName }"
          @click="selectAgentItem(agent.name)"
        >
          <span class="session-dropdown-item-name">
            <span class="session-dropdown-type-badge" :class="agentTypeBadge(agent).cls">{{ agentTypeBadge(agent).label }}</span>
            {{ sessionAgentDropdownLabel(agent) }}
          </span>
          <span v-if="agent.description" class="session-dropdown-item-desc">{{ agent.description }}</span>
        </button>
        <div v-if="!dropdownAgents.length" class="session-dropdown-empty">
          {{ agentsEmptyText }}
        </div>

        <template v-if="groups.length">
          <div class="session-dropdown-divider" role="separator"></div>
          <button
            v-for="g in groups"
            :key="g.id"
            type="button"
            class="session-dropdown-item session-dropdown-item--group"
            :class="{ 'session-dropdown-item--active': agentPickerDisplayMode === 'group' && g.id === activeGroupId }"
            :disabled="groupStarting === g.id"
            @click="selectGroup(g)"
          >
            <span class="session-dropdown-item-name">
              <span class="session-dropdown-type-badge session-dropdown-type-badge--group">群组</span>
              {{ g.displayName }}
              <span v-if="g.memberCount" class="session-dropdown-group-badge">{{ g.memberCount }}人</span>
              <span v-if="groupStarting === g.id" class="session-dropdown-group-badge">启动中…</span>
              <span v-else-if="g.id === activeGroupId" class="session-dropdown-group-badge">已选中</span>
            </span>
            <span v-if="g.description" class="session-dropdown-item-desc">{{ g.description }}</span>
          </button>
        </template>
      </div>
    </PromptFooterDropdownAnchor>

    <PromptFooterDropdownAnchor :open="modelDropdownOpen" :style="modelDropdownStylePlain">
      <div class="session-dropdown-menu">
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
    </PromptFooterDropdownAnchor>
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
  display: inline-flex;
  align-items: center;
  gap: 3px;
  cursor: pointer;
  padding: 4px 8px;
  border-radius: 6px;
  transition: background 0.15s;
}

.session-meta-btn--dropdown:hover {
  background: var(--background-weaker-base, rgba(0, 0, 0, 0.04));
}

.session-dropdown-menu {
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

.session-dropdown-divider {
  height: 1px;
  margin: 4px 6px;
  background: var(--border-weak-base, #e5e5e5);
}

.session-dropdown-item--group:disabled {
  opacity: 0.6;
  cursor: default;
}

.session-meta-group-dot {
  display: inline-block;
  width: 6px;
  height: 6px;
  margin-right: 5px;
  border-radius: 50%;
  background: var(--w3-color-primary, var(--surface-brand-base, #2f6bff));
  vertical-align: middle;
}

.session-dropdown-group-badge {
  display: inline-block;
  margin-left: 6px;
  padding: 0 6px;
  font-size: 10px;
  line-height: 16px;
  border-radius: 8px;
  color: var(--text-weak);
  background: var(--background-weaker-base, rgba(0, 0, 0, 0.06));
  vertical-align: middle;
}

.session-dropdown-type-badge {
  display: inline-block;
  margin-right: 6px;
  padding: 0 6px;
  font-size: 10px;
  line-height: 16px;
  border-radius: 8px;
  color: #fff;
  vertical-align: middle;
  font-weight: 500;
  flex-shrink: 0;
}
.session-dropdown-type-badge--agent {
  background: #2f6fed;
}
.session-dropdown-type-badge--avatar {
  background: #7c4dff;
}
.session-dropdown-type-badge--group {
  background: #1aa260;
}
</style>
