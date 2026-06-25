<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount, computed } from 'vue'
import {
  SessionPageView,
  ZhDictionary,
  ensureSessionRestAuth,
  provideAgentrtSessionDirectory,
} from 'agentrt-chat'
import { useShellStore } from '@/stores/shell'
import { useWorkspaceStore } from '@/stores/workspace'
import { useSessionRuntimeStore } from '@/stores/sessionRuntime'
import { useUserStore } from '@/stores/user'

import ShellSidebar from './components/shell/ShellSidebar.vue'
import ShellRightSidebar from './components/shell/ShellRightSidebar.vue'
import TasksWelcome from './components/tasks/TasksWelcome.vue'

import AgentHubPage from './components/agents/AgentHubPage.vue'
import SkillsPage from './components/skills/SkillsPage.vue'
import AutomationPage from './components/automation/AutomationPage.vue'
import MoreSection from './components/more/MoreSection.vue'

const shellStore = useShellStore()
const workspaceStore = useWorkspaceStore()
const runtimeStore = useSessionRuntimeStore()
const userStore = useUserStore()

userStore.init()

const sessionPageReady = ref(false)
const setupError = ref<string | null>(null)

const directory = ref(workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace)

provideAgentrtSessionDirectory(() => directory.value || undefined)

watch(() => workspaceStore.activeWorkspace, (val) => {
  directory.value = val || workspaceStore.defaultWorkspace
})

/** 轮询所有工作空间的会话运行时状态（侧栏 icon + 发现后台 busy 会话） */
const watchedDirectories = computed(() => {
  const dirs = new Set<string>([workspaceStore.defaultWorkspace])
  for (const ws of workspaceStore.workspaces) dirs.add(ws.directory)
  if (workspaceStore.activeWorkspace) dirs.add(workspaceStore.activeWorkspace)
  return [...dirs]
})

let statusPollTimer: ReturnType<typeof setInterval> | undefined

function pollSessionStatuses() {
  void runtimeStore.refreshAllStatuses(
    watchedDirectories.value,
    workspaceStore.activeWorkspace,
    shellStore.activeSessionId,
  )
}

onMounted(() => {
  sessionPageReady.value = true
  pollSessionStatuses()
  statusPollTimer = setInterval(pollSessionStatuses, 5000)
})

onBeforeUnmount(() => {
  if (statusPollTimer) clearInterval(statusPollTimer)
})

// 切换活跃会话时确保挂载；离开空闲会话时释放挂载，避免多层 SessionPageView 抢占连接
watch(
  () => [shellStore.activeSessionId, workspaceStore.activeWorkspace] as const,
  ([sid, dir]) => {
    if (sid && dir) {
      runtimeStore.ensureMounted(dir, sid)
    }
    runtimeStore.releaseInactiveMounts(dir, sid)
  },
  { immediate: true },
)

function navigateToSession(path: string) {
  const match = path.match(/\/session\/([^/]+)/)
  if (match) {
    shellStore.setActiveSessionId(match[1])
  }
}

async function onSessionCreated(newSessionId: string) {
  const dir = directory.value
  shellStore.setActiveSessionId(newSessionId)
  if (dir) {
    runtimeStore.ensureMounted(dir, newSessionId)
    await ensureSessionRestAuth(newSessionId, dir)
  }
  if (dir && dir !== workspaceStore.defaultWorkspace && !workspaceStore.workspaces.find(w => w.directory === dir)) {
    const name = dir.split('/').pop() || dir
    await workspaceStore.addWorkspace(dir, name)
  }
}

function onPromptStart(info: { sessionId: string }, itemDirectory: string) {
  runtimeStore.setStatus(
    itemDirectory,
    info.sessionId,
    'busy',
    workspaceStore.activeWorkspace,
    shellStore.activeSessionId,
  )
}

function onPromptStop(info: { sessionId: string }, itemDirectory: string) {
  runtimeStore.setStatus(
    itemDirectory,
    info.sessionId,
    'idle',
    workspaceStore.activeWorkspace,
    shellStore.activeSessionId,
  )
}

function makePromptStartHandler(itemDirectory: string) {
  return (info: { sessionId: string }) => onPromptStart(info, itemDirectory)
}

function makePromptStopHandler(itemDirectory: string) {
  return (info: { sessionId: string }) => onPromptStop(info, itemDirectory)
}

function isSessionVisible(itemDirectory: string, sessionId: string): boolean {
  return shellStore.section === 'tasks'
    && shellStore.activeSessionId === sessionId
    && workspaceStore.activeWorkspace === itemDirectory
}

function mountKey(item: { directory: string; sessionId: string }) {
  return `${item.directory}::${item.sessionId}`
}
</script>

<template>
  <div class="app-root">
    <div class="shell-container">
      <div class="shell-frame">
        <div class="shell-body">
          <ShellSidebar />
          <div class="shell-content">
            <Transition name="section-switch" mode="out-in">
              <div v-if="shellStore.section === 'tasks'" key="tasks" class="section-page">
                <p v-if="setupError" class="tasks-error" :style="{ background: '#fff2f0', color: '#a61b1b' }">{{ setupError }}</p>
                <p v-else-if="!sessionPageReady" class="tasks-error" :style="{ background: '#fff2f0', color: '#a61b1b' }">准备会话数据…</p>
                <template v-else>
                  <div class="tasks-session-stack">
                    <!-- 欢迎页 / 新建任务（无活跃会话） -->
                    <SessionPageView
                      v-if="!shellStore.activeSessionId"
                      class="tasks-session-layer tasks-session-layer--welcome"
                      :directory="directory"
                      api-base="/agentrt"
                      :navigate="navigateToSession"
                      :show-title-bar="false"
                      :show-content-area="true"
                      :show-prompt-bar="true"
                      :show-turn-actions="false"
                      show-skill-picker
                      show-connector-picker
                      show-datasource-picker
                      :i18n-dict="ZhDictionary"
                      placeholder="随便问点什么..."
                      :on-session-created="onSessionCreated"
                      :new-session-view="TasksWelcome"
                      :user-id="userStore.userId"
                    />
                    <!-- 多会话并行：仅 busy 会话保持后台挂载 -->
                    <SessionPageView
                      v-for="item in runtimeStore.mountedSessions"
                      :key="mountKey(item)"
                      v-show="isSessionVisible(item.directory, item.sessionId)"
                      class="tasks-session-layer"
                      :directory="item.directory"
                      :session-id="item.sessionId"
                      api-base="/agentrt"
                      :navigate="navigateToSession"
                      :show-title-bar="false"
                      :show-content-area="true"
                      :show-prompt-bar="true"
                      :show-turn-actions="false"
                      show-skill-picker
                      show-connector-picker
                      show-datasource-picker
                      :i18n-dict="ZhDictionary"
                      placeholder="随便问点什么..."
                      :on-session-created="onSessionCreated"
                      :new-session-view="TasksWelcome"
                      :user-id="userStore.userId"
                      :on-prompt-start="makePromptStartHandler(item.directory)"
                      :on-prompt-stop="makePromptStopHandler(item.directory)"
                    />
                  </div>
                </template>
              </div>

              <div v-else-if="shellStore.section === 'agents'" key="agents" class="section-page">
                <AgentHubPage />
              </div>

              <div v-else-if="shellStore.section === 'skills'" key="skills" class="section-page">
                <SkillsPage />
              </div>

              <div v-else-if="shellStore.section === 'automation'" key="automation" class="section-page">
                <AutomationPage />
              </div>

              <div v-else-if="shellStore.section === 'more'" key="more" class="section-page">
                <MoreSection />
              </div>
            </Transition>
          </div>
          <ShellRightSidebar />
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.app-root {
  height: 100vh;
  width: 100vw;
  overflow: hidden;
}

.shell-container {
  display: flex;
  height: 100%;
  width: 100%;
}

.shell-frame {
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  overflow: hidden;
}

.shell-body {
  display: flex;
  flex: 1;
  min-height: 0;
}

.shell-content {
  display: flex;
  flex: 1;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
}

.section-page {
  display: flex;
  flex: 1;
  min-height: 0;
  width: 100%;
  height: 100%;
  overflow: hidden;
  background: var(--lx-main-bg);
  --background-base: var(--lx-main-bg);
  --background-weak: var(--lx-main-bg);
  --background-strong: var(--lx-panel);
  --background-stronger: var(--lx-panel);
}

.tasks-error {
  margin: 0 12px 8px;
  padding: 8px 12px;
  border-radius: 8px;
  font-size: 13px;
}

.tasks-session-stack {
  position: relative;
  flex: 1;
  min-height: 0;
  width: 100%;
  height: 100%;
}

.tasks-session-layer {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
}

.tasks-session-layer--welcome {
  z-index: 2;
}

.section-switch-enter-active {
  transition: opacity 0.18s ease-out, transform 0.18s ease-out;
}
.section-switch-leave-active {
  transition: opacity 0.15s ease-in, transform 0.15s ease-in;
}
.section-switch-enter-from {
  opacity: 0;
  transform: translateX(8px);
}
.section-switch-leave-to {
  opacity: 0;
  transform: translateX(-8px);
}
</style>
