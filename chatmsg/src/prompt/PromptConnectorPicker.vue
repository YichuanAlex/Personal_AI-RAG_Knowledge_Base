<script setup lang="ts">
import { computed, ref } from "vue"
import type { ConnectorItem, McpConnectorAuth, RestConnectorAuth } from "../session/ConnectorSessionApi"
import {
  postSessionMcpAuth,
  restConnectorAuthToDefaults,
} from "../session/ConnectorSessionApi"
import { isCookieRestAuthMode } from "../session/AgentrtHttp"
import {
  postWorkspaceRestAuthContext,
  syncWorkspaceRestToSession,
} from "../session/SessionApi"
import {
  persistDemoRestAuth,
  setGlobalRestAuth,
} from "../session/restAuthInject"
import { useSessionConnectors } from "../session/useSessionConnectors"
import LoginInfoDialog from "../sidebar/LoginInfoDialog.vue"
import McpConfigDialog from "./McpConfigDialog.vue"
import PromptFooterDropdownAnchor from "./PromptFooterDropdownAnchor.vue"
import PromptFooterDropdownChevron from "./PromptFooterDropdownChevron.vue"
import PromptConnectorPanel from "./PromptConnectorPanel.vue"
import type { RestAuthDefaults } from "../session/AgentrtHttp"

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
  refresh,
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

const loginVisible = ref(false)
const pendingRest = ref<ConnectorItem | null>(null)
const loginInitialAuth = ref<RestAuthDefaults | undefined>(undefined)
const loginDialogRef = ref<InstanceType<typeof LoginInfoDialog> | null>(null)

const mcpVisible = ref(false)
const pendingMcp = ref<ConnectorItem | null>(null)
const mcpDialogRef = ref<InstanceType<typeof McpConfigDialog> | null>(null)

const mcpInitialAuth = computed(() => {
  const auth = pendingMcp.value?.auth
  if (!auth || typeof auth !== "object") return undefined
  return auth as McpConnectorAuth
})

async function onToggle(item: ConnectorItem, enabled: boolean) {
  if (item.kind === "mcp") {
    if (!enabled) {
      await setConnectorEnabled(item.kind, item.id, false)
      return
    }
    if (item.status === "available") {
      await setConnectorEnabled(item.kind, item.id, true)
      return
    }
    pendingMcp.value = item
    mcpVisible.value = true
    return
  }

  if (!enabled) {
    await setConnectorEnabled(item.kind, item.id, false)
    return
  }

  if (isCookieRestAuthMode()) {
    await setConnectorEnabled(item.kind, item.id, true)
    return
  }

  if (item.status === "available") {
    await setConnectorEnabled(item.kind, item.id, true)
    return
  }

  pendingRest.value = item
  loginInitialAuth.value = item.auth
    ? restConnectorAuthToDefaults(item.auth as RestConnectorAuth)
    : undefined
  loginVisible.value = true
}

function onLoginClose() {
  loginVisible.value = false
  pendingRest.value = null
  void refresh()
}

function onMcpClose() {
  mcpVisible.value = false
  pendingMcp.value = null
  void refresh()
}

async function onMcpSave(env: McpConnectorAuth) {
  const dir = props.workspaceDirectory()
  const sid = props.sessionId()
  const item = pendingMcp.value
  if (!dir || !sid || !item) return

  const result = await postSessionMcpAuth(dir, sid, item.id, env)
  if (!result || result.configured !== "true") {
    mcpDialogRef.value?.setError("保存失败，请检查必填项")
    return
  }

  await setConnectorEnabled(item.kind, item.id, true)
  mcpVisible.value = false
  pendingMcp.value = null
}

async function onRestLogin(auth: RestAuthDefaults) {
  const dir = props.workspaceDirectory()
  const item = pendingRest.value
  if (!dir || !item) return

  const result = await postWorkspaceRestAuthContext(auth, dir, item.id)
  loginDialogRef.value?.setResult(result)
  if (!result.ok) return

  setGlobalRestAuth(auth, result.userCode)
  persistDemoRestAuth(auth)
  await setConnectorEnabled(item.kind, item.id, true)
  const sid = props.sessionId()
  if (sid) {
    await syncWorkspaceRestToSession(dir, sid)
  }
  loginVisible.value = false
  pendingRest.value = null
}
</script>

<template>
  <div class="prompt-connector-picker">
    <button
      :ref="setTriggerRef"
      type="button"
      class="session-meta-btn session-meta-btn--dropdown session-meta-btn--connector"
      :disabled="loading || toggling"
      :aria-expanded="dropdownOpen"
      :title="buttonTitle"
      @click.stop="toggleDropdown()"
    >
      <span class="session-connector-label">{{ displayLabel }}</span>
      <PromptFooterDropdownChevron :expanded="dropdownOpen" />
    </button>

    <PromptFooterDropdownAnchor :open="dropdownOpen" :style="dropdownStyle">
      <PromptConnectorPanel
        :items="items"
        :list-empty-text="listEmptyText"
        :toggling="toggling"
        @toggle="onToggle"
      />
    </PromptFooterDropdownAnchor>

    <LoginInfoDialog
      ref="loginDialogRef"
      :visible="loginVisible"
      :initial-auth="loginInitialAuth"
      @close="onLoginClose"
      @login="onRestLogin"
    />

    <McpConfigDialog
      ref="mcpDialogRef"
      :visible="mcpVisible"
      :server-id="pendingMcp?.id ?? ''"
      :server-name="pendingMcp?.name ?? 'MCP'"
      :form-type="pendingMcp?.mcpFormType ?? ''"
      :initial-auth="mcpInitialAuth"
      @close="onMcpClose"
      @save="onMcpSave"
    />
  </div>
</template>

<style scoped>
.prompt-connector-picker {
  flex-shrink: 0;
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
  display: inline-flex;
  align-items: center;
  gap: 3px;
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
</style>
