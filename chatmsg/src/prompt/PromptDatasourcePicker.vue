<script setup lang="ts">
import { computed, ref, watch } from "vue"
import type { DatasourceItem, DatasourceAuth } from "../session/DbSessionApi"
import {
  datasourceAuthToForm,
  datasourceStatusClass,
  resolveDatasourceLabel,
  postWorkspaceDbConnect,
  syncWorkspaceDbToSession,
} from "../session/DbSessionApi"
import { useSessionDatasource } from "../session/useSessionDatasource"
import DbConnectDialog from "./DbConnectDialog.vue"
import PromptDatasourcePanel from "./PromptDatasourcePanel.vue"

const props = defineProps<{
  workspaceDirectory: () => string
  sessionId: () => string | undefined
  emptyText: string
  listEmptyText: string
  onSwitchNotice?: (notice: string) => void
}>()

const {
  configured,
  loading,
  toggling,
  activeId,
  items,
  triggerRef,
  dropdownOpen,
  dropdownStyle,
  toggleDropdown,
  setDatasourceEnabled,
  refresh,
  setTriggerRef,
  currentItem,
} = useSessionDatasource({
  directory: () => props.workspaceDirectory(),
  sessionId: () => props.sessionId(),
  onSwitchNotice: (notice) => props.onSwitchNotice?.(notice),
})

const shellVisible = ref(false)
watch(configured, (value) => {
  if (value) shellVisible.value = true
}, { immediate: true })

const displayLabel = computed(() =>
  resolveDatasourceLabel(activeId.value, props.emptyText),
)

const buttonTitle = computed(() => currentItem()?.description ?? displayLabel.value)

const currentStatusClass = computed(() =>
  activeId.value ? datasourceStatusClass(currentItem()?.status) : "session-ds-dot--unknown",
)

const connectVisible = ref(false)
const pendingItem = ref<DatasourceItem | null>(null)
const connectInitialAuth = ref<DatasourceAuth | undefined>(undefined)
const connectDialogRef = ref<InstanceType<typeof DbConnectDialog> | null>(null)

async function onToggle(item: DatasourceItem, enabled: boolean) {
  if (!enabled) {
    await setDatasourceEnabled(item.id, false)
    return
  }

  if (item.status === "available") {
    await setDatasourceEnabled(item.id, true)
    const sid = props.sessionId()
    const dir = props.workspaceDirectory()
    if (sid && dir) {
      await syncWorkspaceDbToSession(dir, sid)
    }
    return
  }

  await setDatasourceEnabled(item.id, true)
  await refresh()
  const updated = items.value.find((i) => i.id === item.id)
  if (updated?.status === "available" && updated.sessionEnabled) {
    const sid = props.sessionId()
    const dir = props.workspaceDirectory()
    if (sid && dir) {
      await syncWorkspaceDbToSession(dir, sid)
    }
    return
  }

  pendingItem.value = item
  connectInitialAuth.value = item.auth ? datasourceAuthToForm(item.auth) : undefined
  connectVisible.value = true
}

function onConnectClose() {
  connectVisible.value = false
  pendingItem.value = null
  void refresh()
}

async function onDbConnect(auth: DatasourceAuth) {
  const dir = props.workspaceDirectory()
  const item = pendingItem.value
  if (!dir || !item) return

  const result = await postWorkspaceDbConnect(dir, item.id, auth)
  connectDialogRef.value?.setResult(result)
  if (!result.ok) return

  await setDatasourceEnabled(item.id, true)
  const sid = props.sessionId()
  if (sid) {
    await syncWorkspaceDbToSession(dir, sid)
  }
  connectVisible.value = false
  pendingItem.value = null
}
</script>

<template>
  <div v-if="shellVisible" class="prompt-datasource-picker">
    <button
      :ref="setTriggerRef"
      type="button"
      class="session-meta-btn session-meta-btn--dropdown session-meta-btn--datasource"
      :disabled="toggling || loading"
      :title="buttonTitle"
      @click.stop="toggleDropdown()"
    >
      <span class="session-ds-dot" :class="currentStatusClass" aria-hidden="true" />
      <span class="session-ds-label">{{ displayLabel }}</span>
      <span class="session-meta-arrow">▼</span>
    </button>

    <Teleport to="body">
      <div
        v-if="dropdownOpen"
        class="prompt-datasource-picker__panel-anchor"
        :style="dropdownStyle"
        @click.stop
      >
        <PromptDatasourcePanel
          :items="items"
          :list-empty-text="listEmptyText"
          :toggling="toggling"
          @toggle="onToggle"
        />
      </div>
    </Teleport>

    <DbConnectDialog
      ref="connectDialogRef"
      :visible="connectVisible"
      :datasource-name="pendingItem?.name"
      :initial-auth="connectInitialAuth"
      @close="onConnectClose"
      @connect="onDbConnect"
    />
  </div>
</template>

<style scoped>
.prompt-datasource-picker {
  flex-shrink: 0;
}

.prompt-datasource-picker__panel-anchor {
  position: fixed;
  z-index: 9999;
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

.session-ds-dot--pending {
  background: #eab308;
}

.session-ds-dot--unknown {
  background: #a3a3a3;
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
