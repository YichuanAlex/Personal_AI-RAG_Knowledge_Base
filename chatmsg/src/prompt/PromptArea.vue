<script setup lang="ts">
import { computed, inject, onMounted, reactive, ref, watch } from "vue"
import type { Component } from "vue"
import { Button } from "../widget/button/Button"
import BasicTool from "../msgpart/tools/shared/BasicTool.vue"
import { PromptInput } from "./prompt-input"
import PromptAgentModelPickers from "./PromptAgentModelPickers.vue"
import PromptConnectorPicker from "./PromptConnectorPicker.vue"
import PromptDatasourcePicker from "./PromptDatasourcePicker.vue"
import PromptSkillPicker from "./PromptSkillPicker.vue"
import type { PendingPromptFileItem, PromptAreaProps } from "./PromptArea.types"
import type { AgentSkillItem } from "../session/SkillSessionApi"
import { insertSkillChip } from "./skill-chip"
import Icon from "../widget/icon/Icon.vue"
import { formatBytes } from "../msgpart/message/formatBytes"
import { useLanguage } from "../runtime/i18n/LanguageContext"
import { ZhDictionary } from "../runtime/i18n/ZhDictionary"
import PromptFooterHoverTip from "./PromptFooterHoverTip.vue"
import GroupSessionTools from "./GroupSessionTools.vue"
import GroupMemberMentionPopup from "./GroupMemberMentionPopup.vue"
import type { GroupMemberMentionOption } from "./GroupMemberMentionPopup.vue"
import { createGroupInlineTriggers } from "./groupInlineTriggers"
import {
  applyGroupMemberChipFocus,
  readGroupMemberMentionsFromComposer,
} from "./group-member-chip"
import { getAgentrtSessionDirectory } from "../session/AgentrtSessionDirectory"
import {
  ensureInternalWorkspaceDirectory,
  internalWorkspaceDirectory,
} from "../session/workspaceDirectoryInternal"
import { readAgentrtDefaultWorkspaceDirectory, readAgentrtDefaultsFromEnv } from "../session/AgentrtHttp"
import { fetchGroupDetail, fetchGroupSessionStatus, resolveBoundGroupId } from "../session/SessionApi"
import { CHAT_UPLOAD_ACCEPT } from "./chatUploadConstants"
import { resolveGroupPickerAgent } from "./groupPickerAgent"

const props = withDefaults(defineProps<PromptAreaProps>(), {
  showSkillPicker: false,
  showConnectorPicker: false,
  showDatasourcePicker: false,
})

const builtinLanguage = useLanguage()

/** 宿主 i18n 未覆盖时回退到 chatmsg 内置中文，避免 tooltip 显示英文 key */
function promptT(key: string): string {
  const fromHost = props.language.t(key)
  if (fromHost && fromHost !== key) return fromHost
  const fromBuiltin = builtinLanguage.t(key)
  if (fromBuiltin && fromBuiltin !== key) return fromBuiltin
  return ZhDictionary.dict[key] ?? key
}

const fileInputRef = ref<HTMLInputElement | null>(null)
const fileAccept = computed(() => props.fileUploadAccept ?? CHAT_UPLOAD_ACCEPT)
const pendingFilesUi = computed(() => props.pendingPromptFiles ?? [])

function triggerFilePick() {
  if (props.sending) return
  fileInputRef.value?.click()
}

function onFileInputChange(e: Event) {
  const input = e.target as HTMLInputElement
  const list = input.files
  if (list?.length) props.onAddPromptFiles?.(list)
  input.value = ""
}

function removePending(id: string) {
  props.onRemovePromptFile?.(id)
}

function pillMetaLine(f: PendingPromptFileItem): string {
  const bits: string[] = []
  if (f.extLabel) bits.push(f.extLabel)
  if (f.size != null && Number.isFinite(f.size)) bits.push(formatBytes(f.size))
  return bits.join(" · ")
}

/** 宿主 prop > 会话注册 > 环境变量 > 库内异步拉取的目录（见 workspaceDirectoryInternal） */
const workspaceDirectoryResolved = computed(
  () =>
    props.pickerWorkspaceDirectory?.() ||
    getAgentrtSessionDirectory() ||
    readAgentrtDefaultWorkspaceDirectory() ||
    internalWorkspaceDirectory.value ||
    "",
)

function workspaceDirectoryForPickers(): string {
  return workspaceDirectoryResolved.value
}

onMounted(() => {
  void ensureInternalWorkspaceDirectory()
})

const envDefaults = readAgentrtDefaultsFromEnv()
const internalPickerSelection = reactive({
  agentName: envDefaults.agent,
  providerId: envDefaults.model.providerID,
  modelId: envDefaults.model.modelID,
})

watch(
  () => props.pickerSelectedAgentName,
  (name) => {
    if (name?.trim()) internalPickerSelection.agentName = name.trim()
  },
  { immediate: true },
)

watch(
  () => [props.pickerSelectedProviderId, props.pickerSelectedModelId] as const,
  ([providerId, modelId]) => {
    if (providerId) internalPickerSelection.providerId = providerId
    if (modelId) internalPickerSelection.modelId = modelId
  },
  { immediate: true },
)

const effectiveSelectedAgentName = computed(
  () => props.pickerSelectedAgentName ?? internalPickerSelection.agentName,
)
const effectiveSelectedProviderId = computed(
  () => props.pickerSelectedProviderId ?? internalPickerSelection.providerId,
)
const effectiveSelectedModelId = computed(
  () => props.pickerSelectedModelId ?? internalPickerSelection.modelId,
)

const pickerAgentName = computed(() =>
  resolveGroupPickerAgent(
    focusMemberSeatId.value,
    effectiveSelectedAgentName.value,
    groupCoordinatorId.value,
  ),
)

function agentNameForPickers(): string | undefined {
  return pickerAgentName.value
}

function sessionIdForPickers(): string | undefined {
  return props.pickerSessionId?.() ?? undefined
}

function groupSessionBoundForPickers(): boolean {
  return props.pickerGroupSessionBound?.() ?? groupBound.value
}

function handlePickerSelectAgent(name: string) {
  props.onPickerSelectAgent?.(name)
  internalPickerSelection.agentName = name
}

function handlePickerSelectModel(providerId: string, modelId: string) {
  props.onPickerSelectModel?.(providerId, modelId)
  internalPickerSelection.providerId = providerId
  internalPickerSelection.modelId = modelId
}

const datasourceEmptyText = computed(
  () => props.pickerDatasourceEmptyText ?? props.language.t("prompt.datasource.empty"),
)
const datasourceListEmptyText = computed(
  () => props.pickerDatasourceListEmptyText ?? props.language.t("prompt.datasource.listEmpty"),
)

const skillEmptyText = computed(() => props.language.t("prompt.skill.empty"))

const skillEmptyHint = computed(() => props.language.t("prompt.skill.emptyHint"))

const skillListEmptyText = computed(() => props.language.t("prompt.skill.listEmpty"))

const skillSearchPlaceholder = computed(() => props.language.t("prompt.skill.search"))

const skillImportLabel = computed(() => props.language.t("prompt.skill.import"))

const skillImportHint = computed(() => props.language.t("prompt.skill.importHint"))

const composerInputEl = ref<HTMLDivElement | null>(null)
const groupSessionToolsRef = ref<InstanceType<typeof GroupSessionTools> | null>(null)
const groupBound = ref(false)
const groupCoordinatorId = ref<string | undefined>(undefined)
const groupMembersForMention = ref<GroupMemberMentionOption[]>([])
const focusMemberSeatId = ref<string | null>(null)
let prevMentionChipCount = 0

const resolveAgentInfo = inject<
  (rawName: string) => { displayName: string; avatarUrl?: string } | null
>("agentInfoResolver", () => null)

function memberDisplayName(id: string): string {
  return resolveAgentInfo?.(id)?.displayName ?? id
}

function memberAvatarUrl(id: string): string | undefined {
  return resolveAgentInfo?.(id)?.avatarUrl
}

const groupInlineEnabled = computed(
  () => groupBound.value || groupMembersForMention.value.length > 0 || !!groupCoordinatorId.value,
)

const effectiveInlinePopupSlot = computed<Component | undefined>(() => {
  if (groupInlineEnabled.value) return GroupMemberMentionPopup
  return props.inlinePopupSlot
})

function onGroupMembersChange(members: GroupMemberMentionOption[]) {
  groupMembersForMention.value = members
}

function onGroupCoordinatorChange(coordinator: string | undefined) {
  groupCoordinatorId.value = coordinator
}

function syncFocusFromComposer() {
  const el = composerInputEl.value
  if (!el || !groupBound.value) {
    focusMemberSeatId.value = null
    prevMentionChipCount = 0
    return
  }
  const mentions = readGroupMemberMentionsFromComposer(el)
  if (!mentions.length) {
    focusMemberSeatId.value = null
    prevMentionChipCount = 0
    applyGroupMemberChipFocus(el, null)
    return
  }
  const ids = mentions.map((m) => m.seatId)
  if (mentions.length > prevMentionChipCount) {
    focusMemberSeatId.value = mentions[mentions.length - 1].seatId
  } else if (!focusMemberSeatId.value || !ids.includes(focusMemberSeatId.value)) {
    focusMemberSeatId.value = mentions[mentions.length - 1].seatId
  }
  prevMentionChipCount = mentions.length
  applyGroupMemberChipFocus(el, focusMemberSeatId.value)
}

function onGroupMemberChipClick(seatId: string) {
  focusMemberSeatId.value = seatId
  if (composerInputEl.value) {
    applyGroupMemberChipFocus(composerInputEl.value, seatId)
  }
}

function onComposerChange() {
  syncFocusFromComposer()
}

const mergedInlineTriggers = computed(() => [
  ...createGroupInlineTriggers(groupInlineEnabled.value),
  ...(props.inlineTriggers ?? []),
])

function onGroupBoundChange(v: boolean) {
  groupBound.value = v
  if (!v) {
    groupCoordinatorId.value = undefined
    focusMemberSeatId.value = null
    prevMentionChipCount = 0
  }
}

async function syncGroupContextFromServer() {
  const sid = sessionIdForPickers()
  const dir = workspaceDirectoryForPickers()
  if (!sid || !dir) {
    onGroupBoundChange(false)
    onGroupMembersChange([])
    onGroupCoordinatorChange(undefined)
    return
  }
  try {
    const status = await fetchGroupSessionStatus(sid, dir)
    const boundGroupId = resolveBoundGroupId(status)
    onGroupBoundChange(Boolean(status?.bound && boundGroupId))
    if (!status?.bound || !boundGroupId) {
      onGroupMembersChange([])
      onGroupCoordinatorChange(undefined)
      return
    }
    let coordinator = status.group?.coordinator
    if (boundGroupId) {
      const detail = await fetchGroupDetail(boundGroupId, dir)
      coordinator = detail?.coordinator ?? coordinator
      onGroupMembersChange(
        (detail?.members ?? []).map((m) => ({
          id: m.id,
          displayName: memberDisplayName(m.id),
          avatarUrl: memberAvatarUrl(m.id),
        })),
      )
    } else {
      onGroupMembersChange([])
    }
    onGroupCoordinatorChange(coordinator)
  } catch {
    onGroupBoundChange(false)
    onGroupMembersChange([])
    onGroupCoordinatorChange(undefined)
  }
}

function onGroupBindingChanged() {
  void syncGroupContextFromServer()
  void groupSessionToolsRef.value?.refresh()
}

watch(
  () => [sessionIdForPickers(), workspaceDirectoryForPickers()] as const,
  () => {
    void syncGroupContextFromServer()
  },
  { immediate: true },
)

function bindComposerInputRef(el: HTMLDivElement) {
  composerInputEl.value = el
  props.inputRef(el)
  syncFocusFromComposer()
}

function handleSkillSelect(skill: AgentSkillItem) {
  if (!composerInputEl.value) return
  insertSkillChip(composerInputEl.value, skill)
}

const connectorLabel = computed(() => props.language.t("prompt.connector.empty"))

const connectorEmptyHint = computed(() => props.language.t("prompt.connector.emptyHint"))

const connectorListEmptyText = computed(() => props.language.t("prompt.connector.listEmpty"))

function handleDatasourceSwitchNotice(notice: string) {
  props.onDatasourceSwitchNotice?.(notice)
}

const placeholderText = computed(() => props.placeholderOverride ?? props.language.t("prompt.placeholder"))

const rootClass = computed(() => [
  "w-full pointer-events-auto",
  props.embedded ? "" : props.flushHorizontal ? "px-0" : "px-4 md:px-6",
  !props.embedded && props.centered
    ? "md:max-w-[880px] 3xl:max-w-[1280px] 4xl:max-w-[1680px] 5xl:max-w-[1980px] mx-auto my-auto"
    : "",
])

const showBottomBar = computed(() => props.promptReady)

const promptStackClass = computed(() => ["flex flex-col", "session-prompt-stack-chrome"])

function handleSendOrAbort() {
  if (props.sending && props.onAbort) {
    props.onAbort()
  } else {
    props.onSubmit()
  }
}

const reasoningDisplayIsViewport = computed(() => props.reasoningDisplay === "viewport")

const reasoningDisplayIsInline = computed(() => props.reasoningDisplay === "inline")

const reasoningDisplayModeKey = computed(() =>
  reasoningDisplayIsViewport.value ? "viewport" : "inline",
)

const reasoningDisplayTooltip = computed(() => {
  const mode = reasoningDisplayModeKey.value
  return {
    title: promptT(`prompt.toolbar.reasoningDisplay.${mode}.title`),
    description: promptT(`prompt.toolbar.reasoningDisplay.${mode}.desc`),
    hint: promptT("prompt.toolbar.reasoningDisplay.hint"),
  }
})

const reasoningDisplayAriaLabel = computed(
  () => `${reasoningDisplayTooltip.value.title}：${reasoningDisplayTooltip.value.description}`,
)

function toggleReasoningDisplay() {
  if (!props.onReasoningDisplayChange || props.reasoningDisplay == null) return
  props.onReasoningDisplayChange(reasoningDisplayIsViewport.value ? "inline" : "viewport")
}
</script>

<template>
  <div :class="rootClass">
    <div v-if="request" data-component="tool-part-wrapper" data-permission="true" class="mb-3">
      <BasicTool.View
        icon="checklist"
        :locked="true"
        :defaultOpen="true"
        :trigger="{
          title: language.t('notification.permission.title'),
          subtitle:
            request.permission === 'doom_loop'
              ? language.t('settings.permissions.tool.doom_loop.title')
              : request.permission,
        }"
      >
        <div v-if="request.patterns.length > 0" class="flex flex-col gap-1 py-2 px-3 max-h-40 overflow-y-auto no-scrollbar">
          <code v-for="(pattern, i) in request.patterns" :key="i" class="text-12-regular text-text-base break-all">
            {{ pattern }}
          </code>
        </div>
        <div v-if="request.permission === 'doom_loop'" class="text-12-regular text-text-weak pb-2 px-3">
          {{ language.t("settings.permissions.tool.doom_loop.description") }}
        </div>
      </BasicTool.View>
      <div data-component="permission-prompt">
        <div data-slot="permission-actions" class="flex gap-2 flex-wrap">
          <Button.View variant="ghost" size="small" :disabled="responding" @click="onDecide('reject')">
            {{ language.t("ui.permission.deny") }}
          </Button.View>
          <Button.View variant="secondary" size="small" :disabled="responding" @click="onDecide('always')">
            {{ language.t("ui.permission.allowAlways") }}
          </Button.View>
          <Button.View variant="primary" size="small" :disabled="responding" @click="onDecide('once')">
            {{ language.t("ui.permission.allowOnce") }}
          </Button.View>
        </div>
      </div>
    </div>

    <div
      v-if="!promptReady"
      class="w-full min-h-32 md:min-h-40 rounded-md border border-border-weak-base bg-background-base/50 px-4 py-3 text-text-weak whitespace-pre-wrap pointer-events-none"
    >
      {{ promptFallback }}
    </div>
    <template v-else>
      <input
        ref="fileInputRef"
        type="file"
        class="hidden"
        :accept="fileAccept"
        multiple
        aria-hidden="true"
        tabindex="-1"
        @change="onFileInputChange"
      />
      <div :class="promptStackClass">
      <div
        class="session-prompt-composer flex flex-col overflow-hidden bg-white"
      >
        <div
          v-if="pendingFilesUi.length > 0"
          class="session-prompt-attachments flex flex-nowrap gap-2 overflow-x-auto border-b border-border-weaker-base px-3 pb-1 pt-2"
        >
          <span
            v-for="f in pendingFilesUi"
            :key="f.id"
            class="session-prompt-attachment-chip inline-flex max-w-[min(100%,18rem)] shrink-0 flex-col gap-0 rounded-full border border-border-weak-base bg-background-weaker-base px-3 py-1.5 text-xs text-text-base"
          >
            <span class="flex min-w-0 items-center gap-1.5">
              <span class="min-w-0 truncate font-medium" :title="f.name">{{ f.name }}</span>
              <button
                type="button"
                class="session-prompt-pill-remove inline-flex shrink-0 items-center justify-center rounded-full p-0.5 text-text-weak outline-none ring-offset-2 hover:bg-background-base hover:text-text-strong focus-visible:ring-2 focus-visible:ring-neutral-400/40"
                :aria-label="language.t('prompt.attach.removeAria')"
                @click="removePending(f.id)"
              >
                <Icon name="close-small" size="small" />
              </button>
            </span>
            <span
              v-if="pillMetaLine(f)"
              class="truncate pl-0.5 text-[11px] leading-tight text-text-weak"
              :title="pillMetaLine(f)"
            >
              {{ pillMetaLine(f) }}
            </span>
          </span>
        </div>
        <GroupSessionTools
          ref="groupSessionToolsRef"
          :session-id="sessionIdForPickers"
          :workspace-directory="workspaceDirectoryForPickers"
          @bound-change="onGroupBoundChange"
          @members-change="onGroupMembersChange"
          @coordinator-change="onGroupCoordinatorChange"
        />
        <PromptInput.View
          :input-ref="bindComposerInputRef"
          :new-session-worktree="newSessionWorktree"
          :on-new-session-worktree-reset="onNewSessionWorktreeReset"
          :on-submit="onSubmit"
          :model-selector-hide-search-bar="modelSelectorHideSearchBar"
          :resolve-query-file-content="resolveQueryFileContent"
          :query-list-provider="queryListProvider"
          :placeholder="placeholderText"
          :class="inputClass"
          :sending="sending"
          :on-abort="onAbort"
          composer-embedded
          :inline-triggers="mergedInlineTriggers"
          :inline-popup-slot="effectiveInlinePopupSlot"
          :members="groupMembersForMention"
          :on-inline-submit-prompt="onInlineSubmitPrompt"
          :on-composer-change="onComposerChange"
          :on-group-member-chip-click="onGroupMemberChipClick"
        />
      </div>
      <div v-if="showBottomBar" class="session-prompt-footer">
        <div class="session-prompt-footer-left">
          <PromptAgentModelPickers
            :workspace-directory="workspaceDirectoryForPickers"
            :agents-override="pickerAgentsOverride"
            :providers-override="pickerProvidersOverride"
            :selected-agent-name="effectiveSelectedAgentName"
            :selected-provider-id="effectiveSelectedProviderId"
            :selected-model-id="effectiveSelectedModelId"
            :session-id="sessionIdForPickers"
            :group-session-bound="groupSessionBoundForPickers"
            :on-select-agent="handlePickerSelectAgent"
            :on-select-model="handlePickerSelectModel"
            :on-group-binding-changed="onGroupBindingChanged"
            :agents-empty-text="pickerAgentsEmptyText ?? ''"
            :models-empty-text="pickerModelsEmptyText ?? ''"
          />
          <PromptSkillPicker
            v-if="props.showSkillPicker"
            :workspace-directory="workspaceDirectoryForPickers"
            :agent-name="agentNameForPickers"
            :session-id="sessionIdForPickers"
            :empty-text="skillEmptyText"
            :empty-hint="skillEmptyHint"
            :list-empty-text="skillListEmptyText"
            :search-placeholder="skillSearchPlaceholder"
            :import-label="skillImportLabel"
            :import-hint="skillImportHint"
            @select="handleSkillSelect"
          />
          <PromptConnectorPicker
            v-if="props.showConnectorPicker"
            :workspace-directory="workspaceDirectoryForPickers"
            :agent-name="agentNameForPickers"
            :session-id="sessionIdForPickers"
            :label="connectorLabel"
            :empty-hint="connectorEmptyHint"
            :list-empty-text="connectorListEmptyText"
          />
          <PromptDatasourcePicker
            v-if="props.showDatasourcePicker"
            :workspace-directory="workspaceDirectoryForPickers"
            :session-id="sessionIdForPickers"
            :empty-text="datasourceEmptyText"
            :list-empty-text="datasourceListEmptyText"
            :on-switch-notice="handleDatasourceSwitchNotice"
          />
          <div class="session-prompt-footer-slot">
            <slot name="footer" />
          </div>
        </div>
        <div class="session-prompt-footer-actions">
          <div id="group-session-footer-icons" class="session-prompt-footer-group-icons" />
          <PromptFooterHoverTip
            v-if="props.reasoningDisplay != null && props.onReasoningDisplayChange"
            :title="reasoningDisplayTooltip.title"
            :description="reasoningDisplayTooltip.description"
            :hint="reasoningDisplayTooltip.hint"
          >
            <button
              type="button"
              class="session-footer-icon-btn"
              :class="{ 'session-footer-icon-btn--active': reasoningDisplayIsInline }"
              :aria-label="reasoningDisplayAriaLabel"
              :aria-pressed="reasoningDisplayIsInline"
              @click="toggleReasoningDisplay"
            >
              <Icon :name="reasoningDisplayIsInline ? 'code-lines' : 'collapse'" size="small" />
            </button>
          </PromptFooterHoverTip>
          <button
            type="button"
            class="session-footer-icon-btn"
            :class="{ 'opacity-40 pointer-events-none': sending }"
            :aria-label="language.t('prompt.attach.add')"
            @click.prevent="triggerFilePick"
          >
            <Icon name="paper-clip" size="small" />
          </button>
          <button type="button" class="session-footer-icon-btn" aria-label="语音">
            <Icon name="mic" size="small" />
          </button>
          <button
            type="button"
            class="session-send-circle"
            :class="{ 'session-send-circle--stop': sending }"
            :aria-label="sending ? language.t('prompt.abortAria') : language.t('prompt.sendAria')"
            @click="handleSendOrAbort"
          >
            <template v-if="sending"><Icon name="stop" size="large" /></template>
            <span v-else class="session-send-circle__send-glyph" aria-hidden="true">
              <Icon name="arrow-up-line" size="normal" />
            </span>
          </button>
        </div>
      </div>
      </div>
    </template>
  </div>
</template>

<style scoped>
.session-prompt-stack-chrome {
  border: 1px solid var(--border-weak-base, #e5e5e5);
  border-radius: 12px;
  overflow: hidden;
  background: color-mix(in srgb, var(--surface-strong, #ffffff) 94%, var(--background-base) 6%);
  box-shadow: inset 0 1px 2px color-mix(in srgb, var(--border-base, #d4d4d4) 10%, transparent);
  transition: box-shadow 0.22s ease, border-color 0.22s ease;
}

.session-prompt-stack-chrome:focus-within {
  border-color: var(--border-weak-base, #e8eaef);
  box-shadow:
    inset 0 1px 2px color-mix(in srgb, var(--border-base, #d4d4d4) 8%, transparent),
    0 0 0 1px color-mix(in srgb, var(--border-weak-base, #e8eaef) 38%, transparent),
    0 0 18px color-mix(in srgb, var(--border-weak-base, #e8eaef) 42%, transparent),
    0 6px 28px -4px color-mix(in srgb, var(--border-base, #d4d4d4) 16%, transparent);
}

.session-prompt-footer {
  border-top: 1px solid var(--border-weaker-base, rgba(0, 0, 0, 0.06));
  display: flex;
  align-items: stretch;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 14px;
  background: var(--surface-strong, #fff);
}

.session-prompt-footer-left {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 1;
  min-width: 0;
  align-self: stretch;
}

.session-prompt-footer-left :deep(.prompt-agent-model-pickers),
.session-prompt-footer-left :deep(.prompt-skill-picker),
.session-prompt-footer-left :deep(.prompt-connector-picker),
.session-prompt-footer-left :deep(.prompt-datasource-picker),
.session-prompt-footer-left :deep(.session-prompt-meta) {
  display: flex;
  align-items: center;
}

.session-prompt-footer-left :deep(.session-meta-btn--dropdown) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 24px;
  line-height: 1.2;
  box-sizing: border-box;
}

.session-prompt-footer-slot {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  min-width: 0;
}

.session-prompt-footer-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  align-self: stretch;
}

.session-prompt-footer-group-icons:not(:empty) {
  display: flex;
  align-items: center;
  gap: 4px;
}

.session-footer-icon-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 28px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--text-base, #333);
  --icon-base: var(--text-base, #333);
  cursor: pointer;
  padding: 0;
  transition: background 0.15s, color 0.15s;
}

.session-footer-icon-btn:hover {
  background: var(--background-weaker-base, rgba(0, 0, 0, 0.04));
  color: var(--text-strong, #111);
  --icon-base: var(--text-strong, #111);
}

.session-footer-icon-btn--active {
  background: color-mix(in srgb, var(--w3-color-primary, #2d5afa) 12%, transparent);
  color: var(--w3-color-primary, var(--syntax-type, #2d5afa));
  --icon-base: var(--w3-color-primary, var(--syntax-type, #2d5afa));
}

.session-send-circle {
  width: 32px;
  height: 32px;
  border-radius: 999px;
  border: 0;
  background: var(
    --w3-color-primary,
    var(--COLOR-NORMAL, var(--syntax-type, var(--surface-brand-base)))
  );
  color: var(--w3-font-color-reverse, #fff);
  padding: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  flex-shrink: 0;
  transition: background 0.18s ease, box-shadow 0.22s ease, transform 0.18s ease;
}

/* icon.css 对 [data-component="icon"] 使用 var(--icon-base)，会盖住按钮上的白色 */
.session-send-circle :deep([data-component="icon"]) {
  color: inherit;
}

.session-send-circle:not(.session-send-circle--stop) {
  box-shadow:
    inset 0 1px 0 color-mix(in srgb, var(--w3-font-color-reverse, #fff) 26%, transparent),
    0 1px 2px color-mix(
      in srgb,
      var(--w3-color-primary, var(--COLOR-NORMAL, var(--syntax-type, #2d5afa))) 32%,
      transparent
    );
}

.session-send-circle__send-glyph {
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.session-send-circle--stop:focus-visible {
  outline-color: color-mix(
    in srgb,
    var(--w3-color-danger, var(--w3-color-error, var(--surface-critical-strong))) 55%,
    transparent
  );
}

.session-send-circle:hover:not(:disabled) {
  background: color-mix(
    in srgb,
    var(--w3-color-primary, var(--COLOR-NORMAL, var(--syntax-type, var(--surface-brand-base)))) 88%,
    var(--w3-font-color-normal, var(--text-base, #1c1917)) 12%
  );
}

.session-send-circle--stop {
  background: var(
    --w3-color-danger,
    var(--w3-color-error, var(--surface-critical-strong))
  );
  color: var(--w3-font-color-reverse, var(--text-on-critical-base, #fff));
}

.session-send-circle--stop:hover:not(:disabled) {
  background: color-mix(
    in srgb,
    var(--w3-color-danger, var(--w3-color-error, var(--surface-critical-strong))) 88%,
    var(--w3-font-color-normal, var(--text-base, #1c1917)) 12%
  );
}

.session-send-circle:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
</style>
