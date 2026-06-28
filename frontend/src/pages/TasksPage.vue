<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ArrowLeft, FolderOpen } from 'lucide-vue-next'
import {
  SessionPageView,
  ZhDictionary,
  ensureSessionRestAuth,
} from 'agentrt-chat'
import { useWorkspaceStore } from '@/stores/workspace'
import { useSessionRuntimeStore } from '@/stores/sessionRuntime'
import { useUserStore } from '@/stores/user'
import { useRightWorkspaceStore } from '@/stores/rightWorkspace'
import {
  sessionDetailPath,
  useActiveSessionId,
  useAutomationSessionReturn,
  useSessionViewDirectory,
} from '@/composables/useActiveSessionId'
import { useSessionTitle } from '@/composables/useSessionTitle'
import TasksWelcome from '@/components/tasks/TasksWelcome.vue'
import { C } from '@/theme/colors'

const workspaceStore = useWorkspaceStore()
const runtimeStore = useSessionRuntimeStore()
const userStore = useUserStore()
const rightWorkspaceStore = useRightWorkspaceStore()
const router = useRouter()

const activeSessionId = useActiveSessionId()
const viewDirectory = useSessionViewDirectory()
const { fromAutomation, automationTitle, backToAutomation } = useAutomationSessionReturn()
const sessionPageReady = ref(true)
const setupError = ref<string | null>(null)

const directory = computed(() => viewDirectory.value)
const { title: sessionTitle, refreshTitle: refreshSessionTitle } = useSessionTitle(
  activeSessionId,
  directory,
)
const showSessionTopBar = computed(() => !fromAutomation.value)
const withTopBar = computed(() => fromAutomation.value || showSessionTopBar.value)
const topBarTitle = computed(() => {
  if (fromAutomation.value) return automationTitle.value
  if (activeSessionId.value) return sessionTitle.value
  return '会话'
})

function navigateToSession(path: string) {
  const match = path.match(/\/session\/([^/?#]+)/)
  if (match) {
    const sid = decodeURIComponent(match[1])
    router.push(sessionDetailPath(sid, directory.value))
    return
  }
  router.push(path)
}

async function onSessionCreated(newSessionId: string) {
  const dir = directory.value
  runtimeStore.registerOwner(newSessionId, dir)
  if (dir) {
    await ensureSessionRestAuth(newSessionId, dir)
  }
  if (
    dir
    && dir !== workspaceStore.defaultWorkspace
    && !workspaceStore.workspaces.find((w) => w.directory === dir)
  ) {
    const name = dir.split('/').pop() || dir
    await workspaceStore.addWorkspace(dir, name)
  }
  void refreshSessionTitle()
}

function resolvePromptDirectory(sessionId: string): string {
  return (
    runtimeStore.resolveOwner(sessionId, directory.value)
    ?? directory.value
    ?? workspaceStore.defaultWorkspace
  )
}

function onPromptStart(info: { sessionId: string }) {
  const dir = resolvePromptDirectory(info.sessionId)
  runtimeStore.setStatus(
    dir,
    info.sessionId,
    'busy',
    viewDirectory.value,
    activeSessionId.value,
  )
}

function onPromptStop(info: { sessionId: string }) {
  const dir = resolvePromptDirectory(info.sessionId)
  void runtimeStore.markIdleIfExecutionFinished(
    dir,
    info.sessionId,
    false,
    viewDirectory.value,
    activeSessionId.value,
  )
  void refreshSessionTitle()
}
</script>

<template>
  <div
    class="tasks-page"
    :class="{ 'tasks-page--with-top-bar': withTopBar }"
  >
    <div
      v-if="fromAutomation"
      class="tasks-top-bar automation-return-bar"
    >
      <button type="button" class="return-btn" :style="{ color: C.textDim }" @click="backToAutomation">
        <ArrowLeft :size="16" />
        返回自动化
      </button>
      <span class="top-bar-title" :style="{ color: C.text }">{{ automationTitle }}</span>
    </div>
    <div
      v-else-if="showSessionTopBar"
      class="tasks-top-bar session-top-bar"
    >
      <span class="top-bar-title" :style="{ color: C.text }">{{ topBarTitle }}</span>
      <div class="session-top-bar__tools" aria-label="会话工具区">
        <button
          type="button"
          class="top-bar-tool-btn"
          :style="{
            color: C.textMute,
            borderColor: C.borderStrong,
          }"
          :title="rightWorkspaceStore.hasBrowser ? '关闭工作空间浏览' : '打开工作空间浏览'"
          @click="rightWorkspaceStore.hasBrowser ? rightWorkspaceStore.closeBrowser() : rightWorkspaceStore.openBrowser()"
        >
          <FolderOpen :size="16" />
        </button>
      </div>
    </div>
    <p v-if="setupError" class="tasks-error">{{ setupError }}</p>
    <p v-else-if="!sessionPageReady" class="tasks-error">准备会话数据…</p>
    <SessionPageView
      v-else
      class="tasks-session-main"
      :class="{ 'tasks-session-main--with-top-bar': withTopBar }"
      :directory="directory"
      :session-id="activeSessionId"
      api-base="/agentrt"
      :navigate="navigateToSession"
      :show-title-bar="false"
      :show-content-area="true"
      :show-prompt-bar="true"
      :show-turn-actions="false"
      :content-bg="C.mainBg"
      show-skill-picker
      show-connector-picker
      show-datasource-picker
      :i18n-dict="ZhDictionary"
      placeholder="随便问点什么..."
      :on-session-created="onSessionCreated"
      :new-session-view="TasksWelcome"
      :user-id="userStore.userId"
      :on-prompt-start="onPromptStart"
      :on-prompt-stop="onPromptStop"
    />
  </div>
</template>

<style scoped>
.tasks-page {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: var(--lx-main-bg);
  --background-base: var(--lx-main-bg);
  --background-weak: var(--lx-main-bg);
  --background-strong: var(--lx-panel);
  --background-stronger: var(--lx-panel-alt);
  --thread-paper-fill: var(--lx-main-bg);
}

/* 覆盖 agentrt-chat 默认蓝底，与会话/智能体列表主背景一致 */
.tasks-page :deep(.session-content),
.tasks-page :deep(.session-thread-paper),
.tasks-page :deep(.session-thread-paper--embed-host),
.tasks-page :deep(.session-prompt-bar) {
  background: var(--lx-main-bg);
  --thread-paper-fill: var(--lx-main-bg);
}

.tasks-page :deep([data-session-content-area][data-in-thread-paper="true"]) {
  background-color: var(--lx-main-bg);
}

.tasks-page :deep([data-session-content-area][data-in-thread-paper="true"] [data-slot="session-turn-sticky"]),
.tasks-page :deep([data-session-content-area][data-in-thread-paper="true"] [data-slot="session-turn-sticky"]::before) {
  background-color: var(--lx-main-bg);
}

.tasks-error {
  margin: 0 12px 8px;
  padding: 8px 12px;
  border-radius: 8px;
  font-size: 13px;
  background: var(--lx-danger-soft);
  color: var(--lx-danger);
}

.tasks-session-main {
  flex: 1;
  min-height: 0;
  min-width: 0;
  width: 100%;
  max-width: 960px;
  margin-left: auto;
  margin-right: auto;
  display: flex;
  flex-direction: column;
  /* 整个对话列（正文 + 输入框）统一左右留白 */
  padding-left: 32px;
  padding-right: 32px;
}

.tasks-page--with-top-bar {
  display: grid;
  grid-template-rows: auto minmax(0, 1fr);
}

.tasks-page--with-top-bar > .tasks-top-bar {
  grid-row: 1;
}

.tasks-page--with-top-bar > .tasks-session-main {
  grid-row: 2;
  overflow: hidden;
}

.tasks-session-main :deep(.session-page-view-root) {
  flex: 1;
  min-height: 0;
  height: auto;
}

.tasks-page--with-top-bar .tasks-session-main--with-top-bar :deep(.session-main-column) {
  height: auto;
  flex: 1;
  min-height: 0;
}

.tasks-top-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
  min-height: 44px;
  box-sizing: border-box;
  border-bottom: 1px solid var(--lx-border);
  background: var(--lx-panel-alt);
  padding: 11px 20px;
  flex-shrink: 0;
  position: relative;
  z-index: 1;
}

.automation-return-bar .top-bar-title {
  flex: 1;
}

.session-top-bar {
  justify-content: space-between;
}

.top-bar-title {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 13px;
  font-weight: 600;
  line-height: 1.35;
}

.session-top-bar__tools {
  flex-shrink: 0;
  min-width: 120px;
  min-height: 24px;
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 8px;
}

.top-bar-tool-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: 8px;
  border: 1px solid;
  background: transparent;
  cursor: pointer;
  transition: all 0.15s;
}
.top-bar-tool-btn:hover {
  background: rgba(24, 33, 22, 0.06);
}

.return-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  border: none;
  background: transparent;
  font-size: 13px;
  line-height: 1.4;
  cursor: pointer;
  flex-shrink: 0;
}

/* 外置顶栏 + 一体布局顶缘渐隐 / synthetic turn 负边距会导致首屏被遮住 */
.tasks-page--with-top-bar .tasks-session-main--with-top-bar :deep([data-session-content-area]) {
  padding-top: 16px;
  -webkit-mask-image: linear-gradient(to bottom, black 0, black calc(100% - 20px), transparent 100%);
  mask-image: linear-gradient(to bottom, black 0, black calc(100% - 20px), transparent 100%);
}

.tasks-page--with-top-bar .tasks-session-main--with-top-bar :deep([data-component="session-turn"][data-synthetic-user-turn]) {
  margin-top: 0;
}
</style>
