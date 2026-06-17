<script setup lang="ts">
import { inject, computed, ref } from "vue"
import type { Ref } from "vue"
import { PromptArea } from "../../src/prompt/PromptArea"
import type { PermissionRequest } from "../../src/prompt/PromptArea.types"
import { resolveQueryFileContent } from "../../src/prompt/resolveQueryFileContent"
import { applySelectedSkillsToPrompt } from "../../src/prompt/promptSkillUtils"
import { parseComposerForSubmit } from "../../src/prompt/skill-chip"
import type { AgentSkillItem } from "../../src/session/SkillSessionApi"
import type { SessionPageDeps, SessionPageState, SessionPageHandlers } from "../../src/sespage/SessionPage.types"
import { fileExtDisplayLabel } from "../../src/msgpart/message/formatBytes"
/** 父组件 provide 的欢迎页上下文 */
export interface WelcomeContext {
  deps: SessionPageDeps
  state: SessionPageState
  handlers: SessionPageHandlers
  onPromptSubmit: (text: string) => Promise<void>
  sending: Ref<boolean>
  showSkillPicker?: boolean
  showConnectorPicker?: boolean
  showDatasourcePicker?: boolean
}

const WELCOME_KEY = "welcome-context"

const ctx = inject(WELCOME_KEY) as WelcomeContext

const promptInputEl = ref<HTMLDivElement | null>(null)

const isMainAppShell = computed(() => typeof window !== "undefined" && window.location.pathname.includes("/mainapp"))
const contentColumnCentered = computed(() => ctx.state.centered() && !isMainAppShell.value)
const promptLanguage = computed(() => ctx.deps.language as unknown as { t: (key: string) => string })

const selectedAgent = computed(() => ctx.deps.local.agent.current())
const selectedModel = computed(() => ctx.deps.local.model.current())

const agentsEmptyText = computed(() => {
  const t = ctx.deps.language.t("session.agents.empty")
  return t !== "session.agents.empty" ? t : "暂无可用智能体"
})
const modelsEmptyText = computed(() => {
  const t = ctx.deps.language.t("session.models.empty")
  return t !== "session.models.empty" ? t : "暂无可用模型"
})

const sendCircleStop = computed(() => ctx.sending.value)

const promptPendingFilesForUi = computed(() =>
  ctx.state.store.pendingPromptFiles.map(({ id, file }) => ({
    id,
    name: file.name,
    size: file.size,
    extLabel: fileExtDisplayLabel(file.name),
  })),
)

function onAddPromptFiles(files: FileList | File[]) {
  for (const f of Array.from(files)) ctx.handlers.addPromptAttachment(f)
}

function onRemovePromptFile(id: string) {
  ctx.handlers.removePromptAttachment(id)
}

function getPermissionRequest(): PermissionRequest | undefined {
  const r = ctx.state.request()
  if (!r || typeof (r as { permission?: string }).permission !== "string") return undefined
  const p = r as unknown as { permission: string; patterns?: string[] }
  return { permission: p.permission, patterns: p.patterns ?? [] }
}

function setPromptInputRef(el: HTMLDivElement) {
  promptInputEl.value = el
  ctx.handlers.setInputRef(el)
}

function getPromptPayload() {
  const el = promptInputEl.value
  if (!el) return { text: "", skills: [] as AgentSkillItem[] }
  return parseComposerForSubmit(el, ctx.deps.serializePromptForSubmit)
}

function clearPromptInput() {
  if (promptInputEl.value) promptInputEl.value.textContent = ""
}

function onWelcomePromptSubmit() {
  if (ctx.sending.value) return
  const { text: rawText, skills } = getPromptPayload()
  const text = applySelectedSkillsToPrompt(rawText, skills)
  const hasFiles = ctx.state.store.pendingPromptFiles.length > 0
  if (!text && !hasFiles) return
  clearPromptInput()
  void ctx.onPromptSubmit(text)
  ctx.handlers.resumeScroll()
}

function onDatasourceSwitchNotice(notice: string) {
  const sid = ctx.state.persistedSessionId()
  const dir = ctx.deps.params?.dir ?? ctx.deps.sync.directory ?? ""
  if (!sid || !notice.trim()) return
  ctx.handlers.addAssistantMessage(sid, notice.trim(), dir)
  ctx.handlers.resumeScroll()
}
</script>

<template>
  <div class="demo-welcome">
    <div class="demo-welcome__center">
      <div class="demo-welcome__header">
        <div class="demo-welcome__title"><span>L</span><span>I</span><span>N</span><span>G</span><span>X</span><span>I</span></div>
        <div class="demo-welcome__subtitle">IHS-灵犀智能体</div>
      </div>

      <!-- 与主会话列共用的底部输入区（无标题栏、无中间内容，避免递归渲染 NewSessionView） -->
      <div class="demo-welcome__composer">
        <div
          class="session-prompt-bar flex min-w-0 shrink-0 flex-col"
          :class="[
            isMainAppShell ? 'px-0' : 'px-4 md:px-6',
            contentColumnCentered
              ? 'mx-auto w-full md:max-w-[832px] 3xl:max-w-[1232px] 4xl:max-w-[1632px] 5xl:max-w-[1932px]'
              : 'w-full',
          ]"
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
              :model-selector-hide-search-bar="ctx.deps.agentLayout?.modelSelectorHideSearchBar"
              :language="promptLanguage"
              :resolve-query-file-content="resolveQueryFileContent"
              :flush-horizontal="isMainAppShell"
              :picker-workspace-directory="() => ctx.deps.params?.dir ?? ctx.deps.sync.directory ?? ''"
              :picker-selected-agent-name="selectedAgent?.name"
              :picker-selected-provider-id="selectedModel?.provider?.id"
              :picker-selected-model-id="selectedModel?.id"
              :on-picker-select-agent="(name: string) => ctx.deps.local.agent.set(name)"
              :on-picker-select-model="
                (providerId: string, modelId: string) =>
                  ctx.deps.local.model.set({ provider: { id: providerId }, id: modelId })
              "
              :picker-agents-empty-text="agentsEmptyText"
              :picker-models-empty-text="modelsEmptyText"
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
    </div>
  </div>
</template>

<style scoped>
.demo-welcome {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fafafa;
}

.demo-welcome__center {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding-bottom: 80px;
}

.demo-welcome__header {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  margin-bottom: 40px;
}

.demo-welcome__title {
  font-size: 28px;
  font-weight: 700;
  background: linear-gradient(to right, #3b82f6, #9333ea);
  -webkit-background-clip: text;
  background-clip: text;
  -webkit-text-fill-color: transparent;
  color: transparent;
  white-space: nowrap;
  letter-spacing: 2px;
}

.demo-welcome__subtitle {
  font-size: 15px;
  color: #9ca7b8;
}

.demo-welcome__composer {
  width: 640px;
  max-width: calc(100vw - 48px);
}

.demo-welcome__composer :deep(.session-prompt-bar) {
  padding-left: 0;
  padding-right: 0;
  max-width: 100%;
}

.session-prompt-bar {
  padding-top: 0;
}

.demo-welcome__composer :deep(.session-prompt-input) {
  min-height: 72px;
  border: 0;
  border-radius: 0;
  background: transparent;
  padding: 14px 18px 8px;
  box-sizing: border-box;
  font-size: 15px;
  line-height: 1.5;
  color: var(--text-base);
}

.demo-welcome__composer :deep(.session-prompt-input:focus) {
  outline: none;
}

.session-prompt-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.session-send-circle {
  width: 32px;
  height: 32px;
  border-radius: 999px;
  border: 0;
  background: #f59e0b;
  color: #fff;
  padding: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 14px;
}

.session-send-circle:hover:not(:disabled) {
  background: #d97706;
}

.session-send-circle:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}
</style>
