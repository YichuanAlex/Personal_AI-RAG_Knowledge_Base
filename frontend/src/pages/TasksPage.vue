<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  SessionPageView,
  ZhDictionary,
  ensureSessionRestAuth,
} from 'agentrt-chat'
import { useWorkspaceStore } from '@/stores/workspace'
import { useSessionRuntimeStore } from '@/stores/sessionRuntime'
import { useUserStore } from '@/stores/user'
import {
  navigateToSessionPath,
  sessionDetailPath,
  useActiveSessionId,
  useSessionViewDirectory,
} from '@/composables/useActiveSessionId'
import TasksWelcome from '@/components/tasks/TasksWelcome.vue'

const workspaceStore = useWorkspaceStore()
const runtimeStore = useSessionRuntimeStore()
const userStore = useUserStore()

const activeSessionId = useActiveSessionId()
const viewDirectory = useSessionViewDirectory()
const sessionPageReady = ref(true)
const setupError = ref<string | null>(null)

const directory = computed(() => viewDirectory.value)

function navigateToSession(path: string) {
  const match = path.match(/\/session\/([^/?#]+)/)
  if (match) {
    const sid = decodeURIComponent(match[1])
    navigateToSessionPath(sessionDetailPath(sid, directory.value))
    return
  }
  navigateToSessionPath(path)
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
}
</script>

<template>
  <div class="tasks-page">
    <p v-if="setupError" class="tasks-error">{{ setupError }}</p>
    <p v-else-if="!sessionPageReady" class="tasks-error">准备会话数据…</p>
    <SessionPageView
      v-else
      class="tasks-session-main"
      :directory="directory"
      :session-id="activeSessionId"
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
      :on-prompt-start="onPromptStart"
      :on-prompt-stop="onPromptStop"
    />
  </div>
</template>

<style scoped>
.tasks-page {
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
  background: #fff2f0;
  color: #a61b1b;
}

.tasks-session-main {
  flex: 1;
  min-height: 0;
  width: 100%;
  height: 100%;
}
</style>
