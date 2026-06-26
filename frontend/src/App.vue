<script setup lang="ts">
import { ref, watch, onMounted } from 'vue'
import {
  SessionPageView,
  ZhDictionary,
  ensureSessionRestAuth,
  provideAgentrtSessionDirectory,
} from 'agentrt-chat'
import { useShellStore } from '@/stores/shell'
import { useWorkspaceStore } from '@/stores/workspace'

import ShellSidebar from './components/shell/ShellSidebar.vue'
import ShellRightSidebar from './components/shell/ShellRightSidebar.vue'
import TasksWelcome from './components/tasks/TasksWelcome.vue'

// Section page imports
import AgentHubPage from './components/agents/AgentHubPage.vue'
import SkillsPage from './components/skills/SkillsPage.vue'
import AutomationPage from './components/automation/AutomationPage.vue'
import MoreSection from './components/more/MoreSection.vue'

const shellStore = useShellStore()
const workspaceStore = useWorkspaceStore()

// Session/chat state — directory 来自 workspace store
const sessionPageReady = ref(false)
const setupError = ref<string | null>(null)

const directory = ref(workspaceStore.activeWorkspace || workspaceStore.defaultWorkspace)

provideAgentrtSessionDirectory(() => directory.value || undefined)

// 监听 workspace 变化同步到 directory
watch(() => workspaceStore.activeWorkspace, (val) => {
  directory.value = val || workspaceStore.defaultWorkspace
})

/** 联调 AgentCC GET /api/client/*，仅 console 输出，不改 UI */
async function logAgentccClientCatalog() {
  const userId = import.meta.env.VITE_AGENTCC_USER_ID?.trim() || '1776648119377593'
  const hospitalSoid = import.meta.env.VITE_AGENTCC_HOSPITAL_SOID?.trim()
  if (!hospitalSoid) {
    console.warn('[agentcc client] 请在 .env 配置 VITE_AGENTCC_HOSPITAL_SOID 后重启 dev')
    return
  }
  const headers = {
    'X-Agentrt-User-Id': userId,
    'X-Hospital-Soid': hospitalSoid,
  }

  try {
    const catalogRes = await fetch('/api/client/catalog', { method: 'GET', headers })
    const catalogBody = await catalogRes.json()
    console.log('[agentcc catalog]', { status: catalogRes.status, ok: catalogRes.ok, body: catalogBody })
  } catch (error) {
    console.error('[agentcc catalog] 请求失败', error)
  }

  try {
    const agentsRes = await fetch('/api/client/agents', { method: 'GET', headers })
    const agentsBody = await agentsRes.json()
    console.log('[agentcc agents]', { status: agentsRes.status, ok: agentsRes.ok, body: agentsBody })
  } catch (error) {
    console.error('[agentcc agents] 请求失败', error)
  }

  try {
    const avatarsRes = await fetch('/api/client/avatars', { method: 'GET', headers })
    const avatarsBody = await avatarsRes.json()
    console.log('[agentcc avatars]', { status: avatarsRes.status, ok: avatarsRes.ok, body: avatarsBody })
  } catch (error) {
    console.error('[agentcc avatars] 请求失败', error)
  }
}

onMounted(() => {
  sessionPageReady.value = true
  void logAgentccClientCatalog()
})

// SPA 导航：SessionPageView 的 defaultWelcomeSubmit 会调用 navigate(`/session/${sid}`)
// 我们不做页面跳转，而是更新 shell store 的 activeSessionId，让 SessionPageView 内部切换
function navigateToSession(path: string) {
  const match = path.match(/\/session\/([^/]+)/)
  if (match) {
    shellStore.setActiveSessionId(match[1])
  }
}

async function onSessionCreated(newSessionId: string) {
  shellStore.setActiveSessionId(newSessionId)
  const dir = directory.value
  if (dir) {
    await ensureSessionRestAuth(newSessionId, dir)
  }
  // 如果当前工作空间不是 default 且尚未持久化到后端，则创建工作空间记录
  if (dir && dir !== workspaceStore.defaultWorkspace && !workspaceStore.workspaces.find(w => w.directory === dir)) {
    const name = dir.split('/').pop() || dir
    await workspaceStore.addWorkspace(dir, name)
  }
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
              <!-- Tasks section — 始终渲染 SessionPageView，TasksWelcome 作为 newSessionView prop -->
              <div v-if="shellStore.section === 'tasks'" key="tasks" class="section-page">
                <p v-if="setupError" class="tasks-error" :style="{ background: '#fff2f0', color: '#a61b1b' }">{{ setupError }}</p>
                <p v-else-if="!sessionPageReady" class="tasks-error" :style="{ background: '#fff2f0', color: '#a61b1b' }">准备会话数据…</p>
                <SessionPageView
                  v-else
                  :directory="directory"
                  :session-id="shellStore.activeSessionId"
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
                  :user-id="'1776648119377593'"
                />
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
  /* 覆盖 agentrt-chat 内部 CSS 变量，使会话区底色与项目一致 */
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

/* Section switch animation */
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
