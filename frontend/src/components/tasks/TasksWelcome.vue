<script setup lang="ts">
import { inject, ref, computed, nextTick, watch, onMounted, onBeforeUnmount } from 'vue'
import { ElMessage } from 'element-plus'
import { ChevronDown, FolderOpen } from 'lucide-vue-next'
import {
  PromptArea,
  resolveQueryFileContent,
  parseComposerForSubmit,
  insertSkillChip,
  applySelectedSkillsToPrompt,
  fetchAgentSkills,
  type AgentSkillItem,
} from 'agentrt-chat'
import { C } from '@/theme/colors'
import { useWorkspaceStore } from '@/stores/workspace'
import {
  BUILD_AGENT,
  peekBootstrapSkillNames,
  peekBootstrapAgentName,
  clearCreateSessionBootstrap,
} from '@/utils/createAgentSessionBootstrap'

const workspace = useWorkspaceStore()

// ===== 注入 SessionPageView provide 的 welcome-context =====
interface WelcomeContext {
  deps: any
  state: any
  handlers: any
  onPromptSubmit: (text: string) => Promise<void>
  sending: { value: boolean }
  showSkillPicker?: boolean
  showConnectorPicker?: boolean
  showDatasourcePicker?: boolean
  bootstrapSkillNames?: () => string[]
  onBootstrapSkillsConsumed?: () => void
}

const ctx = inject('welcome-context') as WelcomeContext

// ===== PromptArea 输入区相关 =====
const promptInputEl = ref<HTMLDivElement | null>(null)

const promptLanguage = computed(() => ctx.deps.language as unknown as { t: (key: string) => string })
const selectedAgent = computed(() => ctx.deps.local.agent.current())
const selectedModel = computed(() => ctx.deps.local.model.current())
const contentColumnCentered = computed(() => ctx.state.centered())
const sendCircleStop = computed(() => ctx.sending.value)

function setPromptInputRef(el: HTMLDivElement) {
  promptInputEl.value = el
  ctx.handlers.setInputRef(el)
  void applyBootstrapSkills()
}

function workspaceDirectory(): string {
  return (
    ctx.deps.params?.dir ??
    ctx.deps.sync.directory ??
    (workspace.activeWorkspace || workspace.defaultWorkspace || '')
  )
}

function pendingBootstrapSkillNames(): string[] {
  const fromProps = ctx.bootstrapSkillNames?.() ?? []
  if (fromProps.length) return fromProps
  return peekBootstrapSkillNames(workspaceDirectory())
}

function resolveBootstrapAgentName(): string {
  const fromStorage = peekBootstrapAgentName(workspaceDirectory())
  if (fromStorage) return fromStorage
  const current = selectedAgent.value?.name?.trim()
  if (current) return current
  const names = pendingBootstrapSkillNames()
  if (names.some((n) => n === 'agent_create' || n === 'avatar_create')) {
    return BUILD_AGENT
  }
  return BUILD_AGENT
}

function getPromptPayload(): { text: string; skills: AgentSkillItem[] } {
  const el = promptInputEl.value
  if (!el) return { text: '', skills: [] }
  return parseComposerForSubmit(el, ctx.deps.serializePromptForSubmit)
}

function clearPromptInput() {
  if (promptInputEl.value) promptInputEl.value.textContent = ''
}

const SKILL_STUBS: Record<string, AgentSkillItem> = {
  agent_create: {
    name: 'agent_create',
    description: '创建新的数字空间智能体（agent）',
  },
  avatar_create: {
    name: 'avatar_create',
    description: '创建新的数字分身（avatar）',
  },
  job_create: {
    name: 'job_create',
    description: '创建定时任务（.agent/jobs/*.job.yaml）',
  },
  skill_create: {
    name: 'skill_create',
    description: '在当前智能体/分身 .agent/skills/ 下创建技能',
  },
}

function resolveSkillItem(name: string, list: AgentSkillItem[]): AgentSkillItem {
  return list.find((s) => s.name === name) ?? SKILL_STUBS[name] ?? { name }
}

let bootstrapSkillsApplied = false

async function applyBootstrapSkills() {
  if (bootstrapSkillsApplied) return
  const names = pendingBootstrapSkillNames()
  if (!names.length) return

  const agent = resolveBootstrapAgentName()
  if (selectedAgent.value?.name !== agent) {
    ctx.deps.local.agent.set(agent)
  }

  await nextTick()
  const el = promptInputEl.value
  if (!el) return
  const dir = workspaceDirectory()
  if (!dir) return

  const list = (await fetchAgentSkills(dir, agent)) ?? []
  let inserted = false
  for (const name of names) {
    insertSkillChip(el, resolveSkillItem(name, list))
    inserted = true
  }
  if (inserted) {
    bootstrapSkillsApplied = true
    clearCreateSessionBootstrap(dir)
    ctx.onBootstrapSkillsConsumed?.()
  }
}

watch(
  () => [workspaceDirectory(), selectedAgent.value?.name, pendingBootstrapSkillNames().join(',')] as const,
  () => {
    if (bootstrapSkillsApplied) return
    void applyBootstrapSkills()
  },
  { immediate: true },
)

let bootstrapRetryTimers: ReturnType<typeof setTimeout>[] = []

onMounted(() => {
  for (const delay of [0, 80, 300, 800]) {
    bootstrapRetryTimers.push(
      setTimeout(() => {
        if (!bootstrapSkillsApplied) void applyBootstrapSkills()
      }, delay),
    )
  }
})

onBeforeUnmount(() => {
  for (const t of bootstrapRetryTimers) clearTimeout(t)
  bootstrapRetryTimers = []
})

function onWelcomePromptSubmit() {
  if (ctx.sending.value) return
  const { text: rawText, skills } = getPromptPayload()
  const text = applySelectedSkillsToPrompt(rawText, skills)
  const hasFiles = ctx.state.store.pendingPromptFiles?.length > 0
  if (!text && !hasFiles) return
  clearPromptInput()
  bootstrapSkillsApplied = true
  clearCreateSessionBootstrap(workspaceDirectory())
  ctx.onBootstrapSkillsConsumed?.()
  void ctx.onPromptSubmit(text)
  ctx.handlers.resumeScroll()
}

const promptPendingFilesForUi = computed(() =>
  (ctx.state.store.pendingPromptFiles ?? []).map(({ id, file }: { id: string; file: File }) => ({
    id,
    name: file.name,
    size: file.size,
    extLabel: file.name.split('.').pop()?.toUpperCase() ?? '',
  })),
)

function onAddPromptFiles(files: FileList | File[]) {
  for (const f of Array.from(files)) ctx.handlers.addPromptAttachment(f)
}

function onRemovePromptFile(id: string) {
  ctx.handlers.removePromptAttachment(id)
}

function getPermissionRequest() {
  const r = ctx.state.request()
  if (!r || typeof (r as any).permission !== 'string') return undefined
  const p = r as { permission: string; patterns?: string[] }
  return { permission: p.permission, patterns: p.patterns ?? [] }
}

function onDatasourceSwitchNotice(notice: string) {
  const sid = ctx.state.persistedSessionId()
  const dir = ctx.deps.params?.dir ?? ctx.deps.sync.directory ?? ''
  if (!sid || !notice.trim()) return
  ctx.handlers.addAssistantMessage(sid, notice.trim(), dir)
  ctx.handlers.resumeScroll()
}

// ===== 工作空间下拉选择器 =====
const isWorkspaceDropdownOpen = ref(false)

interface WorkspaceOption {
  id: string
  label: string
  icon: string
  isAction?: boolean
}

const workspaceOptions = computed<WorkspaceOption[]>(() => [
  { id: workspace.defaultWorkspace, label: '默认工作空间', icon: 'FolderOpen' },
  { id: 'open-local', label: '打开本地工作空间', icon: 'FolderOpen', isAction: true },
  ...workspace.workspaces.map(w => ({
    id: w.directory,
    label: w.name,
    icon: 'FolderOpen',
  })),
])

const activeOptionLabel = computed(() => {
  const active = workspace.activeWorkspace
  if (active === workspace.defaultWorkspace) return '默认工作空间'
  const ws = workspace.workspaces.find(w => w.directory === active)
  return ws ? ws.name : active
})

function selectWorkspace(option: WorkspaceOption) {
  if (option.isAction && option.id === 'open-local') {
    openFilePicker()
  } else {
    workspace.setActiveWorkspace(option.id)
  }
  isWorkspaceDropdownOpen.value = false
}

// ===== 文件选择器：desktop IPC / web 路径输入弹窗 =====

// Web 环境下的路径输入弹窗
const showPathInput = ref(false)
const pathInputValue = ref('')
const pathInputRef = ref<HTMLInputElement | null>(null)

// 弹窗打开时自动聚焦输入框
watch(showPathInput, (val) => {
  if (val) {
    pathInputValue.value = ''
    // 等一帧让 DOM 渲染后聚焦
    nextTick(() => {
      pathInputRef.value?.focus()
    })
  }
})

async function openFilePicker() {
  // Desktop (Electron): 使用 IPC 调用原生目录选择器 → 返回完整绝对路径
  if (typeof window !== 'undefined' && (window as any).api?.invoke) {
    try {
      const selected = await (window as any).api.invoke('config:selectDgspacePath')
      if (selected !== null && selected !== undefined) {
        workspace.openLocalWorkspace(selected)
      }
    } catch (err) {
      console.error('Desktop file picker failed:', err)
    }
    return
  }

  // Web 环境：浏览器无法获取绝对路径，弹出输入框让用户手动填写
  showPathInput.value = true
}

function confirmPathInput() {
  const path = pathInputValue.value.trim()
  if (!path) {
    ElMessage.warning('请输入工作空间路径')
    return
  }
  workspace.openLocalWorkspace(path)
  showPathInput.value = false
  pathInputValue.value = ''
}

function cancelPathInput() {
  showPathInput.value = false
  pathInputValue.value = ''
}
</script>

<template>
  <div class="tasks-welcome">
    <!-- Web 环境：路径输入弹窗 -->
    <Teleport to="body">
      <Transition name="modal">
        <div v-if="showPathInput" class="path-overlay" @click.self="cancelPathInput">
          <div class="path-dialog" :style="{ background: C.panel, borderColor: C.border }">
            <p class="path-dialog-title" :style="{ color: C.text }">打开本地工作空间</p>
            <p class="path-dialog-desc" :style="{ color: C.textMute }">请输入工作空间的完整路径</p>
            <input
              ref="pathInputRef"
              class="path-dialog-input"
              :style="{ background: 'transparent', borderColor: C.border, color: C.text }"
              v-model="pathInputValue"
              placeholder="/path/to/workspace"
              @keyup.enter="confirmPathInput"
              @keyup.escape="cancelPathInput"
            />
            <div class="path-dialog-actions">
              <button class="path-dialog-btn cancel" :style="{ color: C.textMute }" @click="cancelPathInput">取消</button>
              <button class="path-dialog-btn confirm" :style="{ background: C.accent || '#2d6a4f', color: C.onDark }" @click="confirmPathInput">确认</button>
            </div>
          </div>
        </div>
      </Transition>
    </Teleport>

    <div class="welcome-center">
      <!-- 品牌标题 -->
      <div class="welcome-header">
        <div class="welcome-title">
          <span>L</span><span>I</span><span>N</span><span>G</span><span>X</span><span>I</span>
        </div>
        <div class="welcome-subtitle">IHS-灵犀智能体</div>
      </div>

      <!-- 输入区 — 对齐 chatmsg/demo/welcome：session-prompt-bar 包裹 PromptArea -->
      <div class="welcome-composer">
        <div
          class="session-prompt-bar flex min-w-0 shrink-0 flex-col w-full"
        >
          <PromptArea.View
            :centered="contentColumnCentered"
            embedded
            input-class="session-prompt-input"
            placeholder-override="随便问点什么..."
            :request="getPermissionRequest()"
            :responding="ctx.state.ui.responding"
            :on-decide="ctx.handlers.decide"
            :prompt-ready="ctx.deps.prompt.ready()"
            :prompt-fallback="
              ctx.deps.handoff.session.get(ctx.state.sessionKey())?.prompt || ctx.deps.language.t('prompt.loading')
            "
            :input-ref="setPromptInputRef"
            :new-session-worktree="ctx.state.newSessionWorktree()"
            :on-new-session-worktree-reset="() => ctx.state.setStore('newSessionWorktree', 'main')"
            :on-submit="onWelcomePromptSubmit"
            :language="promptLanguage"
            :resolve-query-file-content="resolveQueryFileContent"
            :flush-horizontal="false"
            :picker-workspace-directory="() => ctx.deps.params?.dir ?? ctx.deps.sync.directory ?? ''"
            :picker-selected-agent-name="selectedAgent?.name"
            :picker-selected-provider-id="selectedModel?.provider?.id"
            :picker-selected-model-id="selectedModel?.id"
            :on-picker-select-agent="(name: string) => ctx.deps.local.agent.set(name)"
            :on-picker-select-model="
              (providerId: string, modelId: string) =>
                ctx.deps.local.model.set({ provider: { id: providerId }, id: modelId })
            "
            :picker-agents-empty-text="'暂无可用智能体'"
            :picker-models-empty-text="'暂无可用模型'"
            :sending="sendCircleStop"
            :pending-prompt-files="promptPendingFilesForUi"
            :on-add-prompt-files="onAddPromptFiles"
            :on-remove-prompt-file="onRemovePromptFile"
            :picker-session-id="() => ctx.state.persistedSessionId()"
            :on-datasource-switch-notice="onDatasourceSwitchNotice"
            :show-skill-picker="ctx.showSkillPicker"
            :show-connector-picker="ctx.showConnectorPicker"
            :show-datasource-picker="ctx.showDatasourcePicker"
          />
        </div>
      </div>

      <!-- 工作空间下拉选择器 -->
      <div class="workspace-selector">
        <button
          class="workspace-selector-btn"
          :style="{ background: C.panel, borderColor: C.border, color: C.textDim }"
          @click="isWorkspaceDropdownOpen = !isWorkspaceDropdownOpen"
        >
          <FolderOpen :size="14" />
          <span class="workspace-label">{{ activeOptionLabel }}</span>
          <ChevronDown :size="14" />
        </button>

        <!-- 下拉菜单 -->
        <div v-if="isWorkspaceDropdownOpen" class="workspace-dropdown-overlay" @click="isWorkspaceDropdownOpen = false" />
        <Transition name="dropdown">
          <div v-if="isWorkspaceDropdownOpen" class="workspace-dropdown" :style="{ background: C.panel, borderColor: C.border }">
            <button
              v-for="opt in workspaceOptions"
              :key="opt.id"
              class="workspace-dropdown-item"
              :style="{
                background: workspace.activeWorkspace === opt.id ? 'rgba(24,33,22,0.08)' : '',
                color: workspace.activeWorkspace === opt.id ? C.text : C.textMute,
              }"
              @click="selectWorkspace(opt)"
            >
              <FolderOpen :size="14" />
              <span class="workspace-dropdown-label">{{ opt.label }}</span>
            </button>
          </div>
        </Transition>
      </div>
    </div>
  </div>
</template>

<style scoped>
.tasks-welcome {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--lx-main-bg);
}

.welcome-center {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-bottom: 80px;
}

.welcome-header {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  margin-bottom: 40px;
}

.welcome-title {
  font-size: 28px;
  font-weight: 700;
  background: linear-gradient(to right, var(--lx-accent), var(--lx-olive));
  -webkit-background-clip: text;
  background-clip: text;
  -webkit-text-fill-color: transparent;
  color: transparent;
  white-space: nowrap;
  letter-spacing: 2px;
  font-family: var(--lx-font-heading);
}

.welcome-subtitle {
  font-size: 15px;
  color: var(--lx-text-mute);
  font-family: var(--lx-font-body);
}

.welcome-composer {
  width: 640px;
  max-width: calc(100% - 48px);
}

.welcome-composer :deep(.session-prompt-bar) {
  padding-left: 0;
  padding-right: 0;
  max-width: 100%;
  padding-top: 0;
}

.session-prompt-bar {
  padding-top: 0;
}

.welcome-composer :deep(.session-prompt-input) {
  min-height: 72px;
  border: 0;
  border-radius: 0;
  background: transparent;
  padding: 14px 18px 8px;
  box-sizing: border-box;
  font-size: 15px;
  line-height: 1.5;
  color: var(--lx-text);
}

.welcome-composer :deep(.session-prompt-input:focus) {
  outline: none;
}

.workspace-selector {
  margin-top: 16px;
  width: 640px;
  max-width: calc(100% - 48px);
  position: relative;
}

.workspace-selector-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 36px;
  border-radius: 10px;
  border: 1px solid;
  padding: 0 12px;
  cursor: pointer;
  transition: all 0.15s;
  font-size: 13px;
  font-family: var(--lx-font-body);
  width: 100%;
}

.workspace-selector-btn:hover {
  opacity: 0.9;
}

.workspace-label {
  flex: 1;
  text-align: left;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.workspace-dropdown-overlay {
  position: fixed;
  inset: 0;
  z-index: 40;
}

.workspace-dropdown {
  position: absolute;
  top: 42px;
  left: 0;
  right: 0;
  z-index: 50;
  border-radius: 12px;
  border: 1px solid;
  padding: 6px;
  box-shadow: 0 8px 24px rgba(43, 54, 40, 0.12);
  max-height: 200px;
  overflow-y: auto;
}

.workspace-dropdown-item {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  border-radius: 8px;
  padding: 0 12px;
  border: none;
  background: none;
  cursor: pointer;
  transition: all 0.15s;
  font-size: 13px;
  font-family: var(--lx-font-body);
  width: 100%;
  text-align: left;
}

.workspace-dropdown-item:hover {
  background: rgba(24, 33, 22, 0.06);
}

.workspace-dropdown-label {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 动画 */
.dropdown-enter-active {
  transition: all 0.15s ease-out;
}
.dropdown-leave-active {
  transition: all 0.1s ease-in;
}
.dropdown-enter-from {
  opacity: 0;
  transform: translateY(-4px);
}
.dropdown-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}

/* ---- Path input dialog ---- */
.path-overlay {
  position: fixed;
  inset: 0;
  z-index: 100;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(0, 0, 0, 0.3);
}

.path-dialog {
  width: 380px;
  border-radius: 12px;
  border: 1px solid;
  padding: 20px;
  box-shadow: 0 8px 24px rgba(43, 54, 40, 0.15);
}

.path-dialog-title {
  font-size: 15px;
  font-weight: 600;
  font-family: var(--lx-font-heading);
  margin-bottom: 4px;
}

.path-dialog-desc {
  font-size: 13px;
  font-family: var(--lx-font-body);
  margin-bottom: 12px;
}

.path-dialog-input {
  width: 100%;
  height: 36px;
  border: 1px solid;
  border-radius: 6px;
  padding: 0 12px;
  font-size: 13px;
  font-family: var(--lx-font-body);
  outline: none;
  box-sizing: border-box;
  margin-bottom: 16px;
}

.path-dialog-input:focus {
  border-color: var(--lx-accent);
}

.path-dialog-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.path-dialog-btn {
  height: 32px;
  border-radius: 6px;
  padding: 0 16px;
  font-size: 13px;
  font-weight: 500;
  font-family: var(--lx-font-body);
  border: none;
  cursor: pointer;
  transition: all 0.15s;
}

.path-dialog-btn.cancel {
  background: rgba(24, 33, 22, 0.06);
}

.path-dialog-btn.cancel:hover {
  background: rgba(24, 33, 22, 0.10);
}

.path-dialog-btn.confirm:hover {
  opacity: 0.9;
}

.modal-enter-active { transition: all 0.2s ease-out; }
.modal-leave-active { transition: all 0.15s ease-in; }
.modal-enter-from { opacity: 0; }
.modal-leave-to { opacity: 0; }
</style>
